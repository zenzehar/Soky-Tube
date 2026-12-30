package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.support.v4.media.MediaBrowserCompat;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaControllerCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.media.MediaBrowserServiceCompat;
import androidx.media.session.MediaButtonReceiver;

import com.liskovsoft.smartyoutubetv2.tv.R;

import java.util.Collections;
import java.util.List;

/** One phone/audio media session shared with Android Auto.
 * The service-owned audio-only fallback is released before the phone player
 * attaches. No video is rendered on the car display.
 */
public final class MobilePlaybackService extends MediaBrowserServiceCompat {
    public static final String ACTION_START = "com.sokytube.mobile.MEDIA_START";
    public static final String ACTION_PAUSE = "com.sokytube.mobile.MEDIA_PAUSE";
    public static final String ACTION_PLAY = "com.sokytube.mobile.MEDIA_PLAY";
    public static final String ACTION_NEXT = "com.sokytube.mobile.MEDIA_NEXT";
    public static final String ACTION_PREVIOUS = "com.sokytube.mobile.MEDIA_PREVIOUS";
    public static final String ACTION_STOP = "com.sokytube.mobile.MEDIA_STOP";
    static final String ACTION_OPEN_PLAYER = "com.sokytube.mobile.OPEN_PLAYER";
    public static final String ACTION_SEEK_BACK_10 = "com.sokytube.mobile.SEEK_BACK_10";
    public static final String ACTION_SEEK_FORWARD_10 = "com.sokytube.mobile.SEEK_FORWARD_10";
    private static final String CHANNEL_ID = "sokytube_mobile_media_controls_v2";
    private static final int NOTIFICATION_ID = 2037;

    private static MediaSessionCompat sharedSession;
    private static MobilePlaybackService activeService;
    // Service lifecycle and callers are serialized on Android's main thread.
    private static boolean startPending;
    private static boolean stopAfterStart;
    // Only one session owner at a time. A background car engine takes over
    // after the phone fragment detaches and yields on its return.
    private static volatile boolean fragmentSessionOwner;
    private MobileCarAudioEngine carAudioEngine;
    private static volatile boolean explicitAudioOnly;
    private static volatile boolean carMediaBrowserConnected;
    // Set by Activity while Android animates into PiP or PiP is visible.
    private static volatile boolean floatingPlaybackExpected;

    /**
     * A media browser from Android Auto may remain connected while the car
     * pauses playback and the phone is locked. Keep the *existing* decoder
     * and MediaSessionConnector attached across Activity.onStop even if
     * ExoPlayer.playWhenReady is false.
     */
    static boolean hasCarMediaBrowserClient() {
        return carMediaBrowserConnected && activeService != null;
    }

    static void rememberPlayback(Context context,
            com.liskovsoft.smartyoutubetv2.common.app.models.data.Video video,
            long positionMs) {
        if (video == null) return;
        MobileCarResumeState.save(context, video.videoId, video.getTitle(),
                video.getAuthor(), positionMs, video.incognito);
    }

    static void rememberSelection(Context context,
            com.liskovsoft.smartyoutubetv2.common.app.models.data.Video video) {
        if (video != null) MobileCarResumeState.select(context, video.videoId,
                video.getTitle(), video.getAuthor(), video.incognito);
    }

    /** Called only when the user opens the phone from the media notification. */
    static MobileCarHandoff carHandoffForPhone() {
        if (activeService == null || fragmentSessionOwner || activeService.carAudioEngine == null)
            return null;
        MobileCarHandoff handoff = activeService.carAudioEngine.snapshotForPhone();
        if (handoff != null) activeService.recordMobileServiceEvent("car-to-phone-handoff");
        return handoff;
    }

    static synchronized void fragmentSessionAttached() {
        fragmentSessionOwner = true;
        if (activeService != null) activeService.releaseCarAudio();
    }

    private void releaseCarAudio() {
        if (carAudioEngine != null) {
            carAudioEngine.release();
            carAudioEngine = null;
        }
    }

    private static boolean isCarMediaBrowserClient(String packageName) {
        if (packageName == null) return false;
        String normalized = packageName.toLowerCase(java.util.Locale.ROOT);
        return normalized.equals("com.google.android.projection.gearhead") ||
                normalized.contains("carassistant") ||
                normalized.startsWith("com.android.car.") ||
                normalized.contains("automotive");
    }
    private static final String AUTO_ROOT = "soky_audio_root";
    private static final String AUTO_HELP = "soky_audio_phone_help";
    private static final String AUTO_NOW = "now_playing_audio";

    static void setExplicitAudioOnly(boolean allowed) {
        explicitAudioOnly = allowed;
    }

    static void setFloatingPlaybackExpected(boolean expected) {
        floatingPlaybackExpected = expected;
    }

    static void carEvent(String event) {
        if (activeService != null) activeService.recordMobileServiceEvent(event);
    }

    private void recordMobileServiceEvent(String event) {
        android.content.SharedPreferences log = getSharedPreferences("soky_video_diagnostics", MODE_PRIVATE);
        String trace = android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis()) +
                "  " + event + "\n" + log.getString("audio_trace", "");
        String[] lines = trace.split("\n");
        log.edit().putString("audio_trace", android.text.TextUtils.join("\n",
                java.util.Arrays.copyOf(lines, Math.min(20, lines.length)))).apply();
        getSharedPreferences("soky_video_diagnostics", MODE_PRIVATE).edit()
                .putString("last_service_event",
                        android.os.SystemClock.elapsedRealtime() + "ms: " + event +
                        " / floatingExpected=" + floatingPlaybackExpected +
                        " / audioOnly=" + explicitAudioOnly +
                        " / foreground=" + foreground).apply();
    }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int lastLoggedState = -1;
    private boolean foreground;
    private Boolean requestedPlaying;
    private MediaControllerCompat observedController;
    private boolean noisyReceiverRegistered;
    private final Runnable reconcileRequestedPlaying = () -> {
        requestedPlaying = null;
        refreshNotification();
    };
    private final MediaControllerCompat.Callback controllerCallback =
            new MediaControllerCompat.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackStateCompat state) {
            if (state != null && state.getState() != lastLoggedState) {
                lastLoggedState = state.getState();
                String name = lastLoggedState == PlaybackStateCompat.STATE_PLAYING ? "playing" :
                        lastLoggedState == PlaybackStateCompat.STATE_PAUSED ? "paused" :
                        lastLoggedState == PlaybackStateCompat.STATE_BUFFERING ? "buffering" :
                        lastLoggedState == PlaybackStateCompat.STATE_STOPPED ? "stopped" :
                        lastLoggedState == PlaybackStateCompat.STATE_ERROR ? "error" : "state-" + lastLoggedState;
                if (carMediaBrowserConnected) notifyChildrenChanged(AUTO_ROOT);
                recordMobileServiceEvent((fragmentSessionOwner ? "phone-" : "car-") + name);
            }
            if (state != null && (state.getState() == PlaybackStateCompat.STATE_ERROR
                    || state.getState() == PlaybackStateCompat.STATE_STOPPED)) {
                requestedPlaying = null;
                handler.removeCallbacks(reconcileRequestedPlaying);
            }
            refreshNotification();
        }
        @Override public void onMetadataChanged(MediaMetadataCompat metadata) {
            refreshNotification();
            notifyChildrenChanged(AUTO_ROOT);
        }
    };
    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent != null && AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())
                    && (foreground || carAudioEngine != null) && sharedSession != null) {
                // USB/Bluetooth/headphone disconnection must never unexpectedly
                // move car audio to the phone speaker. Reconnect alone never plays.
                requestedPlaying = false;
                sharedSession.getController().getTransportControls().pause();
                handler.removeCallbacks(reconcileRequestedPlaying);
                handler.postDelayed(reconcileRequestedPlaying, 450);
                recordMobileServiceEvent("audio-route-noisy-pause");
            }
        }
    };

    /** The session is created before the service and attached to the SAME
     * MediaSessionConnector instance owned by the existing player. */
    public static synchronized MediaSessionCompat session(Context context) {
        if (sharedSession == null) {
            // Android 12+ rejects the implicit, flag-less PendingIntent created
            // by legacy MediaSessionCompat(Context, String). Supply an explicit,
            // immutable media-button broadcast instead. Keep media buttons
            // routed to the existing AndroidX MediaButtonReceiver and ONE player.
            Context appContext = context.getApplicationContext();
            ComponentName receiver = new ComponentName(appContext, MediaButtonReceiver.class);
            Intent mediaButton = new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(receiver);
            PendingIntent mediaButtonPendingIntent = PendingIntent.getBroadcast(
                    appContext, 0, mediaButton,
                    MobileMediaButtonIntentPolicy.flags(Build.VERSION.SDK_INT));
            sharedSession = new MediaSessionCompat(appContext, "SokyTubeMobile",
                    receiver, mediaButtonPendingIntent);
            sharedSession.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS |
                    MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
        }
        // Querying the browser token or refreshing a notification must
        // never promote an idle session above the user's music app.
        return sharedSession;
    }

    static synchronized void detachMediaSession(MediaSessionCompat original) {
        if (original == null || sharedSession != original) return;
        fragmentSessionOwner = false;
        // The phone UI has gone away, but the car can still ask to resume.
        // Replace the fragment callback with the service's cold-resume
        // callback rather than dropping the session/token and requiring an
        // Activity/phone unlock.
        if (activeService != null) {
            activeService.installCarResumeCallback();
        } else {
            sharedSession.setActive(false);
            sharedSession.release();
            sharedSession = null;
        }
    }

    public static void start(Context context) {
        if (!com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi.isHandheld(context)) return;
        stopAfterStart = false;
        if (startPending || (activeService != null && activeService.foreground)) return;
        Intent intent = new Intent(context, MobilePlaybackService.class).setAction(ACTION_START);
        startPending = true;
        try {
            ContextCompat.startForegroundService(context, intent);
        } catch (RuntimeException e) {
            // Android 12+ disallows FGS launches from arbitrary background states.
            // Playback is still controlled by the existing media session.
            startPending = false;
            android.util.Log.w("MobileMedia", "Foreground service rejected", e);
        }
    }

    /** Sleep timer talks to the existing owner, including Android Auto audio.
     * Do not create a new session or bring a phone Activity to the foreground. */
    static void pauseForSleepTimer() {
        if (sharedSession != null) sharedSession.getController().getTransportControls().pause();
    }

    public static void refresh() {
        if (activeService != null) {
            activeService.refreshNotification();
            // A new video may have been selected after Android Auto opened
            // its browse hierarchy. Refresh the driver-safe audio item.
            activeService.notifyChildrenChanged(AUTO_ROOT);
        }
    }

    /** Explicitly end the floating player's notification and media service
     * after Android removes its PiP window. This is NOT used for background audio.
     */
    public static void stop(Context context) {
        MobileSleepTimer.cancel();
        explicitAudioOnly = false;
        floatingPlaybackExpected = false;
        if (startPending) {
            // Let the pending FGS request be acknowledged before stopping it.
            stopAfterStart = true;
            return;
        }
        if (activeService != null) {
            if (!fragmentSessionOwner) activeService.stopCarAudio();
            else activeService.stopForegroundAndSelf();
        } else context.stopService(new Intent(context, MobilePlaybackService.class));
    }

    /** Car MediaBrowserService can be bound long after PlaybackActivity dies.
     * Never wake or unlock the phone in order to satisfy the user's Play tap. */
    private void installCarResumeCallback() {
        if (fragmentSessionOwner || sharedSession == null) return;
        MobileCarResumeState last = MobileCarResumeState.get(this);
        if (last != null) {
            sharedSession.setMetadata(new MediaMetadataCompat.Builder()
                    .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, last.videoId)
                    .putString(MediaMetadataCompat.METADATA_KEY_TITLE,
                            last.title.isEmpty() ? "Resume last video" : last.title)
                    .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, last.artist)
                    .build());
        } else {
            sharedSession.setMetadata(new MediaMetadataCompat.Builder().build());
        }
        sharedSession.setPlaybackState(new PlaybackStateCompat.Builder()
                .setState(PlaybackStateCompat.STATE_PAUSED,
                        last != null ? last.positionMs : 0, 0)
                .setActions(PlaybackStateCompat.ACTION_PLAY |
                        PlaybackStateCompat.ACTION_PLAY_PAUSE |
                        PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID |
                        PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_STOP)
                .build());
        sharedSession.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() {
                resumeCarAudio();
            }
            @Override public void onPlayFromMediaId(String mediaId, Bundle extras) {
                MobileCarResumeState last = MobileCarResumeState.get(MobilePlaybackService.this);
                if (last != null && MobileCarResumePolicy.matchesCurrentMedia(mediaId, last.videoId))
                    resumeCarAudio();
            }
            @Override public void onPause() {
                if (carAudioEngine != null) carAudioEngine.pause();
                else {
                    MobileCarResumeState state = MobileCarResumeState.get(
                            MobilePlaybackService.this);
                    if (sharedSession != null)
                        sharedSession.setPlaybackState(new PlaybackStateCompat.Builder()
                                .setState(PlaybackStateCompat.STATE_PAUSED,
                                        state != null ? state.positionMs : 0, 0)
                                .setActions(PlaybackStateCompat.ACTION_PLAY |
                                        PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID)
                                .build());
                }
                refreshNotification();
            }
            @Override public void onStop() {
                stopCarAudio();
            }
        }, handler);
        sharedSession.setActive(false);
        notifyChildrenChanged(AUTO_ROOT);
    }

    private void stopCarAudio() {
        releaseCarAudio();
        if (!fragmentSessionOwner && sharedSession != null) {
            installCarResumeCallback();
            MobileCarResumeState last = MobileCarResumeState.get(this);
            sharedSession.setPlaybackState(new PlaybackStateCompat.Builder()
                    .setState(PlaybackStateCompat.STATE_STOPPED,
                            last != null ? last.positionMs : 0, 0)
                    .setActions(PlaybackStateCompat.ACTION_PLAY |
                            PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID)
                    .build());
        }
        stopForegroundAndSelf();
    }

    private void resumeCarAudio() {
        if (sharedSession == null) return;
        MobileCarResumeState resume = MobileCarResumeState.get(this);
        if (!MobileCarResumePolicy.mayColdResume(
                true, fragmentSessionOwner, resume != null)) {
            if (fragmentSessionOwner) return;
            sharedSession.setPlaybackState(new PlaybackStateCompat.Builder()
                    .setState(PlaybackStateCompat.STATE_ERROR, 0, 0)
                    .setErrorMessage("Start a video on your phone once to enable car resume")
                    .setActions(PlaybackStateCompat.ACTION_PLAY)
                    .build());
            return;
        }
        // The car user explicitly tapped Play; binding or connecting alone
        // never starts playback. Foreground promotion occurs during this tap.
        try {
            if (!foreground) {
                startForeground(NOTIFICATION_ID, notification());
                foreground = true;
            }
            sharedSession.setActive(true);
            if (carAudioEngine == null)
                carAudioEngine = new MobileCarAudioEngine(this, sharedSession,
                        this::installCarResumeCallback, this::stopCarAudio);
            if (carAudioEngine.resume(resume)) {
                recordMobileServiceEvent("car-play-cold-resume");
                refreshNotification();
            }
        } catch (RuntimeException failure) {
            android.util.Log.e("MobileMedia", "Car Play could not start service", failure);
            recordMobileServiceEvent("car-play-foreground-rejected");
        }
    }

    private static PendingIntent actionIntent(Context context, String action, int request) {
        return PendingIntent.getService(context, request,
                new Intent(context, MobilePlaybackService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onCreate() {
        super.onCreate();
        activeService = this;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Soky Tube playback",
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Audio and background player controls");
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
        if (startPending) promoteForeground();
        setSessionToken(session(this).getSessionToken());
        observedController = sharedSession.getController();
        observedController.registerCallback(controllerCallback, handler);
        try {
            // This is a system-only broadcast, safe on Android 13+ without
            // granting permission to app-defined exported broadcasts.
            registerReceiver(noisyReceiver, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            noisyReceiverRegistered = true;
        } catch (RuntimeException failure) {
            android.util.Log.w("MobileMedia", "Audio-route listener unavailable", failure);
        }
        if (!fragmentSessionOwner) installCarResumeCallback();
        // Binding from Android Auto alone does not imply playback. Playback
        // begins only from Play/PlayFromMediaId by the car or phone.
    }

    @Nullable @Override public BrowserRoot onGetRoot(@NonNull String clientPackageName,
            int clientUid, @Nullable Bundle rootHints) {
        // A driver-safe audio-only media root, with no browsing video thumbnails.
        // Detect the connected car client; it must be able to resume a
        // previously paused ExoPlayer without first waking/unlocking phone UI.
        if (isCarMediaBrowserClient(clientPackageName)) {
            carMediaBrowserConnected = true;
            recordMobileServiceEvent("car-browser-connected");
        }
        return new BrowserRoot(AUTO_ROOT, null);
    }

    @Override public boolean onUnbind(Intent intent) {
        // Service.onUnbind means all clients for this binding are gone. Do
        // not leave a stale Android Auto connection latched forever.
        if (intent != null && "android.media.browse.MediaBrowserService".equals(intent.getAction())) {
            carMediaBrowserConnected = false;
            recordMobileServiceEvent("media-browser-unbound");
        }
        return super.onUnbind(intent);
    }

    @Override public void onLoadChildren(@NonNull String parentId,
            @NonNull Result<List<MediaBrowserCompat.MediaItem>> result) {
        if (!AUTO_ROOT.equals(parentId)) {
            result.sendResult(Collections.emptyList());
            return;
        }
        MediaMetadataCompat metadata = sharedSession != null
                ? sharedSession.getController().getMetadata() : null;
        String title = metadata != null
                ? metadata.getString(MediaMetadataCompat.METADATA_KEY_TITLE) : null;
        MobileCarResumeState last = MobileCarResumeState.get(this);
        if ((title == null || title.length() == 0) && last != null) {
            title = last.title.isEmpty() ? "Resume last video" : last.title;
        }
        if (title == null || title.length() == 0) {
            // The old service exposed an EMPTY root unless a phone video was
            // already active. Some Android Auto hosts reject that outright.
            // Inform the driver how to initiate playback, without inventing
            // a playable title that cannot be played.
            android.support.v4.media.MediaDescriptionCompat info =
                    new android.support.v4.media.MediaDescriptionCompat.Builder()
                            .setMediaId(AUTO_HELP)
                            .setTitle("Start audio from your phone")
                            .setSubtitle("Open Soky Tube on your phone, then control audio here")
                            .build();
            result.sendResult(Collections.singletonList(new MediaBrowserCompat.MediaItem(
                    info, MediaBrowserCompat.MediaItem.FLAG_BROWSABLE)));
            return;
        }
        PlaybackStateCompat state = sharedSession != null ? sharedSession.getController().getPlaybackState() : null;
        long position = state != null ? state.getPosition() : last == null ? 0 : last.positionMs;
        String author = metadata != null ? metadata.getString(MediaMetadataCompat.METADATA_KEY_ARTIST) :
                last != null ? last.artist : "";
        String status = state != null && state.getState() == PlaybackStateCompat.STATE_PLAYING ?
                "Now playing" : position > 0 ? "Resume at " + android.text.format.DateUtils.formatElapsedTime(position/1000) :
                "Play audio";
        android.support.v4.media.MediaDescriptionCompat item =
                new android.support.v4.media.MediaDescriptionCompat.Builder()
                    .setMediaId(AUTO_NOW)
                    .setTitle(title)
                    .setSubtitle(status + (android.text.TextUtils.isEmpty(author) ? "" : " · " + author))
                    .build();
        result.sendResult(Collections.singletonList(new MediaBrowserCompat.MediaItem(item,
                MediaBrowserCompat.MediaItem.FLAG_PLAYABLE)));
    }

    private boolean promoteForeground() {
        try {
            // Do not query media metadata or controllers before acknowledging
            // Android's foreground-service deadline.
            Notification initial = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.icon_notification)
                    .setContentTitle("Soky Tube")
                    .setContentText("Preparing playback")
                    .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                    .setOnlyAlertOnce(true)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
                    .build();
            startForeground(NOTIFICATION_ID, initial);
            foreground = true;
            return true;
        } catch (RuntimeException failure) {
            android.util.Log.e("MobileMedia", "Foreground playback unavailable", failure);
            return false;
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // Bluetooth and steering-wheel media keys may arrive here from the
        // AndroidX MediaButtonReceiver rather than as notification actions.
        // Let the ONE ExoPlayer-backed session consume them directly.
        // Always acknowledge the start, even if a cached foreground flag is
        // stale after a rapid stop/start or OEM background transition.
        boolean acknowledged = promoteForeground();
        if (intent != null && ACTION_START.equals(intent.getAction())) {
            startPending = false;
            if (stopAfterStart) {
                stopAfterStart = false;
                stopForegroundAndSelf();
                return START_NOT_STICKY;
            }
        }
        if (!acknowledged) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (intent != null && Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) {
            AudioManager audio = (AudioManager)getSystemService(AUDIO_SERVICE);
            if (sharedSession != null && !sharedSession.isActive() &&
                    audio != null && audio.isMusicActive()) {
                recordMobileServiceEvent("ignored-idle-key-during-other-media");
                stopForegroundAndSelf();
                return START_NOT_STICKY;
            }
            if (sharedSession != null) MediaButtonReceiver.handleIntent(sharedSession, intent);
            refreshNotification();
            return START_NOT_STICKY;
        }
        if (intent != null && sharedSession != null) {
            MediaControllerCompat.TransportControls controls =
                    sharedSession.getController().getTransportControls();
            String action = intent.getAction();
            if (ACTION_NEXT.equals(action)) controls.skipToNext();
            else if (ACTION_PREVIOUS.equals(action)) controls.skipToPrevious();
            else if (ACTION_SEEK_BACK_10.equals(action)) controls.rewind();
            else if (ACTION_SEEK_FORWARD_10.equals(action)) controls.fastForward();
            else if (ACTION_PAUSE.equals(action)) {
                requestedPlaying = false;
                controls.pause();
            } else if (ACTION_PLAY.equals(action)) {
                requestedPlaying = true;
                controls.play();
            } else if (ACTION_STOP.equals(action)) {
                if (fragmentSessionOwner) {
                    controls.pause();
                    stopForegroundAndSelf();
                } else stopCarAudio();
                return START_NOT_STICKY;
            }
        }
        refreshNotification();
        if (requestedPlaying != null) {
            // MediaSessionConnector publishes its new state asynchronously.
            // Update the icon on the SAME tap, then reconcile with the engine.
            handler.removeCallbacks(reconcileRequestedPlaying);
            handler.postDelayed(reconcileRequestedPlaying, 450);
        }
        return START_NOT_STICKY;
    }

    private Notification notification() {
        MediaSessionCompat mediaSession = session(this);
        MediaControllerCompat controller = mediaSession.getController();
        MediaMetadataCompat metadata = controller.getMetadata();
        PlaybackStateCompat state = controller.getPlaybackState();
        boolean playing = requestedPlaying != null ? requestedPlaying :
                state != null && (state.getState() == PlaybackStateCompat.STATE_PLAYING
                || state.getState() == PlaybackStateCompat.STATE_BUFFERING);
        String title = metadata != null ? metadata.getString(MediaMetadataCompat.METADATA_KEY_TITLE) : null;
        String artist = metadata != null ? metadata.getString(MediaMetadataCompat.METADATA_KEY_ARTIST) : null;
        Intent launch = new Intent(this, PlaybackActivity.class)
                .setAction(ACTION_OPEN_PLAYER)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPlayer = PendingIntent.getActivity(this, 14, launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.icon_notification)
                .setContentTitle(title == null ? "Soky Tube" : title)
                .setContentText(artist == null ? "Playing audio" : artist)
                .setContentIntent(openPlayer)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
                .setOngoing(playing)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        // A car-only single item has no phone playlist. Expose working seek
        // controls, not enabled-looking Previous/Next buttons that do nothing.
        long actions = state != null ? state.getActions() : 0;
        int index = 0;
        boolean previous = fragmentSessionOwner;
        boolean back = !previous && (actions & PlaybackStateCompat.ACTION_REWIND) != 0;
        if (previous || back) {
            builder.addAction(previous ? android.R.drawable.ic_media_previous
                            : R.drawable.mobile_ic_back_10,
                    previous ? "Previous" : "Back 10 seconds", actionIntent(this,
                            previous ? ACTION_PREVIOUS : ACTION_SEEK_BACK_10, 1));
            index++;
        }
        builder.addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play", actionIntent(this,
                        playing ? ACTION_PAUSE : ACTION_PLAY, 2));
        index++;
        boolean forward = !previous && (actions & PlaybackStateCompat.ACTION_FAST_FORWARD) != 0;
        if (previous || forward) {
            builder.addAction(previous ? android.R.drawable.ic_media_next
                            : R.drawable.mobile_ic_forward_10,
                    previous ? "Next" : "Forward 10 seconds", actionIntent(this,
                            previous ? ACTION_NEXT : ACTION_SEEK_FORWARD_10, 3));
            index++;
        }
        int[] compact = new int[index];
        for (int i = 0; i < index; i++) compact[i] = i;
        builder.setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                .setMediaSession(mediaSession.getSessionToken())
                .setShowActionsInCompactView(compact));
        return builder.build();
    }

    private void refreshNotification() {
        if (!foreground || sharedSession == null) return;
        NotificationManager manager = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        try {
            if (manager != null) manager.notify(NOTIFICATION_ID, notification());
        } catch (RuntimeException failure) {
            android.util.Log.w("MobileMedia", "Media notification unavailable", failure);
        }
    }

    private void stopForegroundAndSelf() {
        if (startPending) {
            stopAfterStart = true;
            return;
        }
        requestedPlaying = null;
        handler.removeCallbacks(reconcileRequestedPlaying);
        foreground = false;
        stopForeground(true);
        stopSelf();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        // Android/OEM may report task removal while automatic PiP is entering
        // or while the floating video remains visible. That callback is NOT
        // equivalent to a user pressing Pause or dismissing PiP.
        recordMobileServiceEvent("onTaskRemoved");
        if (MobilePipServicePolicy.shouldPauseOnTaskRemoved(
                explicitAudioOnly, floatingPlaybackExpected,
                carAudioEngine != null || carMediaBrowserConnected)) {
            if (sharedSession != null)
                sharedSession.getController().getTransportControls().pause();
            stopForegroundAndSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        recordMobileServiceEvent("service-destroyed");
        if (observedController != null) {
            observedController.unregisterCallback(controllerCallback);
            observedController = null;
        }
        if (noisyReceiverRegistered) {
            try { unregisterReceiver(noisyReceiver); }
            catch (IllegalArgumentException ignored) {}
            noisyReceiverRegistered = false;
        }
        handler.removeCallbacksAndMessages(null);
        releaseCarAudio();
        foreground = false;
        carMediaBrowserConnected = false;
        activeService = null;
        if (!fragmentSessionOwner && sharedSession != null) {
            sharedSession.setCallback(null);
            sharedSession.setActive(false);
            sharedSession.release();
            sharedSession = null;
        }
        // Do not release the media session here: Android may stop a service
        // while the fragment's player is still alive. Session ownership and
        // cleanup belong to detachMediaSession().
        super.onDestroy();
    }
}
