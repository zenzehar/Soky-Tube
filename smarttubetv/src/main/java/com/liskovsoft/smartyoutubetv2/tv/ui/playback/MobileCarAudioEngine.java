package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.content.Context;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.MobileEnd;
import android.os.Handler;
import android.os.Looper;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.net.Uri;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import com.google.android.exoplayer2.ControlDispatcher;
import com.google.android.exoplayer2.DefaultControlDispatcher;
import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.ExoMediaSourceFactory;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.ExoPlayerInitializer;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.selector.RestoreTrackSelector;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;

import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;
import java.util.concurrent.TimeUnit;

/**
 * A service-owned, AUDIO-ONLY fallback used when Android Auto sends Play after
 * the phone Activity/fragment has already been destroyed. Never constructs a
 * playback Activity, never displays video, and starts ONLY on explicit Play.
 *
 * When the phone player attaches, this engine is released before the Activity
 * connects its own MediaSessionConnector. At most one decoder owns the session.
 */
final class MobileCarAudioEngine {
    private static final String TAG = "MobileCarAudioEngine";
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MediaSessionCompat session;
    private final Runnable onFailed;
    private final Runnable onStopped;
    private final MobileCarRequestGate requests = new MobileCarRequestGate();
    private final Runnable checkpoint = new Runnable() {
        @Override public void run() {
            if (!isCheckpointPlaying()) return;
            saveCheckpoint();
            main.postDelayed(this, 8_000);
        }
    };
    private MediaSessionConnector connector;
    private ExoPlayerInitializer initializer;
    private SimpleExoPlayer player;
    private Disposable formatLookup;
    private MobileCarResumeState current;
    private boolean released;
    private boolean positionReady;
    private int retries;
    private Runnable pendingRetry;
    private long lastErrorAt;

    private void cancelRetry() {
        if (pendingRetry != null) main.removeCallbacks(pendingRetry);
        pendingRetry = null;
    }

    private void recoverSource(long request, SimpleExoPlayer attached) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastErrorAt > 120_000L) retries = 0;
        lastErrorAt = now;
        if (pendingRetry != null) return;
        if (!MobileCarRecovery.allowed(retries, attached.getPlayWhenReady(),
                requests.isCurrent(request), released)) {
            fail(request, "source");
            return;
        }
        saveCheckpoint();
        int attempt = ++retries;
        MobilePlaybackService.carEvent("source-retry-" + attempt);
        pendingRetry = () -> {
            pendingRetry = null;
            if (released || player != attached || !requests.isCurrent(request)
                    || !attached.getPlayWhenReady()) return;
            try {
                attached.retry();
            } catch (RuntimeException failure) {
                fail(request, "retry");
            }
        };
        main.postDelayed(pendingRetry, attempt == 1 ? 1500L : 4500L);
    }

    MobileCarAudioEngine(Context context, MediaSessionCompat session, Runnable onFailed,
            Runnable onStopped) {
        this.context = context.getApplicationContext();
        this.session = session;
        this.onFailed = onFailed;
        this.onStopped = onStopped;
    }

    boolean hasPreparedPlayer() { return player != null; }

    /** Called on main thread following a real Play action from the car. */
    boolean resume(MobileCarResumeState resume) {
        if (released || resume == null) return false;
        if (player != null) {
            playCurrent();
            return true;
        }
        if (requests.isLoading()) return true;
        current = resume;
        final long request = requests.begin();
        if (request < 0) return false;
        publishPending(PlaybackStateCompat.STATE_BUFFERING);
        // Resolve a NEW authorized stream URL. YouTube stream URLs expire;
        // persisting one would break after the phone has been idle for hours.
        try {
            formatLookup = YouTubeServiceManager.instance().getMediaItemService()
                    .getFormatInfoObserve(resume.videoId)
                    .firstOrError()
                    .timeout(20, TimeUnit.SECONDS)
                    .subscribeOn(Schedulers.io())
                    .subscribe(info -> main.post(() -> {
                        if (requests.mayPrepare(request)) prepare(info, request);
                    }), error -> main.post(() -> fail(request, error.getMessage())));
            return true;
        } catch (RuntimeException failure) {
            fail(request, failure.getMessage());
            return false;
        }
    }

    private void prepare(MediaItemFormatInfo info, long request) {
        if (!requests.mayPrepare(request) || current == null) return;
        if (info == null || info.isUnplayable()) {
            fail(request, "The selected video is unavailable");
            return;
        }
        try {
            ExoMediaSourceFactory factory = new ExoMediaSourceFactory(context);
            MediaSource source;
            if (info.containsDashFormats()) source = factory.fromDashFormatInfo(info);
            else if (info.containsSabrFormats()) source = factory.fromSabrFormatInfo(info);
            else if (info.isLive() && info.containsDashUrl())
                source = factory.fromDashManifestUrl(info.getDashManifestUrl());
            else if (info.containsHlsUrl())
                source = factory.fromHlsPlaylist(info.getHlsManifestUrl());
            else if (info.containsUrlFormats() && !info.createUrlList().isEmpty())
                source = factory.fromUrlList(info.createUrlList());
            else {
                fail(request, "No supported audio stream was returned");
                return;
            }
            DefaultTrackSelector tracks = new RestoreTrackSelector(
                    new AdaptiveTrackSelection.Factory());
            // Video renderer 0 must never decode or display pictures in the car.
            tracks.setParameters(tracks.buildUponParameters().setRendererDisabled(0, true));
            initializer = new ExoPlayerInitializer(context);
            player = initializer.createPlayer(context, new DefaultRenderersFactory(context), tracks);
            positionReady = false;
            player.setPlayWhenReady(false);
            // Car audio must respect navigation prompts, calls and competing
            // media even when the legacy TV audio-focus preference is disabled.
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA).setContentType(C.CONTENT_TYPE_MUSIC)
                    .build(), true);
            final SimpleExoPlayer attached = player;
            player.addListener(new Player.EventListener() {
                @Override public void onPlayerError(ExoPlaybackException exception) {
                    if (released || player != attached) return;
                    if (exception.type == ExoPlaybackException.TYPE_SOURCE)
                        recoverSource(request, attached);
                    else fail(request, "decoder");
                }
                @Override public void onPlayerStateChanged(boolean ready, int state) {
                    if (released || player != attached) return;
                    if (state == Player.STATE_READY || state == Player.STATE_ENDED)
                        positionReady = !attached.getCurrentTimeline().isEmpty();
                    main.removeCallbacks(checkpoint);
                    if (isCheckpointPlaying()) main.postDelayed(checkpoint, 8_000);
                    else saveCheckpoint();
                    if (ready && state == Player.STATE_ENDED) main.post(() -> endAudio(attached, request));
                    if (!ready && state == Player.STATE_BUFFERING) {
                        // Legacy connector reports BUFFERING regardless of
                        // playWhenReady; re-publish a genuinely paused state
                        // after its listener runs, unless Play was tapped again.
                        main.post(() -> {
                            if (released || player != attached || attached.getPlayWhenReady()
                                    || attached.getPlaybackState() != Player.STATE_BUFFERING) return;
                            PlaybackStateCompat last = session.getController().getPlaybackState();
                            if (last != null) session.setPlaybackState(new PlaybackStateCompat.Builder(last)
                                    .setState(PlaybackStateCompat.STATE_PAUSED, current.positionMs, 0)
                                    .build());
                        });
                    }
                }
                @Override public void onPositionDiscontinuity(int reason) {
                    if (!released && player == attached) saveCheckpoint();
                }
            });
            connector = new MediaSessionConnector(session);
            connector.setMediaMetadataProvider(p -> metadata(current, p.getDuration()));
            connector.setPlayer(player);
            connector.setRewindIncrementMs((int) MobileCarSeekPolicy.JUMP_MS);
            connector.setFastForwardIncrementMs((int) MobileCarSeekPolicy.JUMP_MS);
            // Stop must release the service-owned player (not leave an idle
            // decoder whose next Play has no source to prepare).
            connector.setControlDispatcher(new DefaultControlDispatcher() {
                @Override public boolean dispatchSetPlayWhenReady(Player p, boolean play) {
                    cancelRetry();
                    if (play && p == player && player.getPlaybackError() != null) {
                        retries = 0;
                        ((SimpleExoPlayer) p).retry();
                    }
                    return super.dispatchSetPlayWhenReady(p, play);
                }
                @Override public boolean dispatchStop(Player p, boolean reset) {
                    if (onStopped != null) onStopped.run();
                    return true;
                }
            });
            // Android Auto may select the Now Playing row again AFTER the
            // service-owned player has started. Without a PlaybackPreparer,
            // legacy ExoPlayer ignores PLAY_FROM_MEDIA_ID even though Play
            // works, recreating the same "tap but no resume" symptom.
            connector.setPlaybackPreparer(new MediaSessionConnector.PlaybackPreparer() {
                @Override public long getSupportedPrepareActions() {
                    return PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID |
                            PlaybackStateCompat.ACTION_PREPARE_FROM_MEDIA_ID;
                }
                @Override public void onPrepare(boolean playWhenReady) {}
                @Override public void onPrepareFromMediaId(String mediaId,
                        boolean playWhenReady, Bundle extras) {
                    if (current != null && MobileCarResumePolicy.matchesCurrentMedia(mediaId, current.videoId)
                            && player != null && playWhenReady) playCurrent();
                }
                @Override public void onPrepareFromSearch(String query,
                        boolean playWhenReady, Bundle extras) {}
                @Override public void onPrepareFromUri(Uri uri,
                        boolean playWhenReady, Bundle extras) {}
                @Override public boolean onCommand(Player current,
                        ControlDispatcher dispatcher, String command, Bundle extras,
                        ResultReceiver result) { return false; }
            });
            connector.setCustomActionProviders(
                    customSeek(MobilePlaybackService.ACTION_SEEK_BACK_10,
                            "Back 10 seconds", R.drawable.mobile_ic_back_10, false),
                    customSeek(MobilePlaybackService.ACTION_SEEK_FORWARD_10,
                            "Forward 10 seconds", R.drawable.mobile_ic_forward_10, true),
                    customSeek(MobileCarSeekPolicy.RECAP,"Replay last minute",R.drawable.soky_recap,false),
                    customSeek(MobileCarSeekPolicy.RESTART,"Start over",R.drawable.soky_restart,false));
            // prepare(source) resets position in this ExoPlayer version.
            // Apply the saved seek afterwards, while it resolves the timeline.
            // Live streams resume at their default live position.
            long savedPosition = MobileCarPositionPolicy.resumePosition(
                    current.positionMs, -1, true, info.isLive());
            player.prepare(source);
            if (savedPosition > 0) player.seekTo(savedPosition);
            requests.prepared(request);
            player.setPlayWhenReady(true);
        } catch (RuntimeException e) {
            fail(request, e.getMessage());
        }
    }

    private MediaSessionConnector.CustomActionProvider customSeek(
            String actionName, String title, int icon, boolean forward) {
        return new MediaSessionConnector.CustomActionProvider() {
            @Override public PlaybackStateCompat.CustomAction getCustomAction(Player exo) {
                if (exo == null || !exo.isCurrentWindowSeekable() ||
                        (MobileCarSeekPolicy.extra(actionName) && exo.isCurrentWindowDynamic())) return null;
                return new PlaybackStateCompat.CustomAction.Builder(
                        actionName, title, icon).build();
            }
            @Override public void onCustomAction(Player exo, ControlDispatcher dispatcher,
                    String action, Bundle extras) {
                if (!actionName.equals(action) || exo == null) return;
                long target = MobileCarSeekPolicy.forAction(actionName,
                        exo.getCurrentPosition(), exo.getDuration(),
                        exo.isCurrentWindowSeekable(), forward);
                if (target >= 0) dispatcher.dispatchSeekTo(
                        exo, exo.getCurrentWindowIndex(), target);
            }
        };
    }

    private MediaMetadataCompat metadata(MobileCarResumeState state, long durationMs) {
        MediaMetadataCompat.Builder data = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, state.videoId)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE,
                        state.title.isEmpty() ? "Resume last video" : state.title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, state.artist)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE,state.title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,state.artist);
        if (durationMs > 0) data.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs);
        return data.build();
    }

    private void fail(long request, String why) {
        if (!requests.isCurrent(request)) return;
        // Resolver/HTTP errors may include ephemeral URLs; never log them.
        MobilePlaybackService.carEvent("car-playback-error");
        Log.e(TAG, "Audio-only car resume failed");
        requests.cancel();
        disposeLookup();
        releasePlayer();
        // The media connector owns the session callback while attached.
        // Restore the service callback so another Play tap can retry after
        // a transient failed/expired YouTube stream lookup.
        if (onFailed != null) onFailed.run();
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setState(PlaybackStateCompat.STATE_ERROR, current != null ? current.positionMs : 0, 0)
                .setErrorMessage("Unable to resume audio. Tap Play to retry.")
                .setActions(PlaybackStateCompat.ACTION_PLAY |
                        PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID)
                .build());
    }

    private void endAudio(SimpleExoPlayer attached, long request) {
        if (released || player != attached || !requests.isCurrent(request) ||
                !attached.getPlayWhenReady() || attached.getPlaybackState() != Player.STATE_ENDED) return;
        int action = MobileEnd.read(context);
        if (action == MobileEnd.LOOP) { playCurrent(); return; }
        if (action == MobileEnd.STOP) { pause(); return; }
        String id = current.videoId;
        disposeLookup();
        formatLookup = YouTubeServiceManager.instance().getMediaItemService()
                .getMetadataObserve(id).firstOrError().timeout(12,TimeUnit.SECONDS)
                .subscribeOn(Schedulers.io()).subscribe(metadata -> main.post(() -> {
                    if (released || player != attached || !requests.isCurrent(request)
                            || !attached.getPlayWhenReady() || attached.getPlaybackState() != Player.STATE_ENDED) return;
                    com.liskovsoft.mediaserviceinterfaces.data.MediaItem next = metadata.getNextVideo();
                    if (next == null || !MobileCarResumeState.validVideoId(next.getVideoId())
                            || !MobileEnd.different(id,next.getVideoId())) { pause(); return; }
                    releasePlayer();
                    MobileCarResumeState.save(context,next.getVideoId(),next.getTitle(),next.getAuthor(),0,false);
                    resume(MobileCarResumeState.get(context));
                }), error -> main.post(() -> {
                    if (!released && player == attached && requests.isCurrent(request)
                            && attached.getPlaybackState() == Player.STATE_ENDED) pause();
                }));
    }

    private void playCurrent() {
        if (player == null) return;
        if (player.getPlaybackError() != null) { cancelRetry(); retries = 0; player.retry(); }
        if (player.getPlaybackState() == Player.STATE_ENDED)
            player.seekTo(player.getCurrentWindowIndex(), C.TIME_UNSET);
        player.setPlayWhenReady(true);
    }

    private boolean isCheckpointPlaying() {
        return player != null && player.getPlayWhenReady()
                && player.getPlaybackState() == Player.STATE_READY;
    }

    private void saveCheckpoint() {
        if (player == null || current == null || !positionReady
                || player.getCurrentTimeline().isEmpty()) return;
        long position = MobileCarPositionPolicy.checkpointPosition(current.positionMs,
                player.getCurrentPosition(), true,
                player.getPlaybackState() == Player.STATE_ENDED);
        if (position == current.positionMs) return;
        current = current.withPosition(position);
        MobileCarResumeState.updatePosition(context, current.videoId, position);
    }

    private void disposeLookup() {
        if (formatLookup != null) {
            formatLookup.dispose();
            formatLookup = null;
        }
    }

    private void publishPending(int state) {
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setState(state, current != null ? current.positionMs : 0, 0)
                .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE
                        | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_STOP
                        | PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID)
                .build());
    }

    void pause() {
        cancelRetry();
        if (player != null) {
            player.setPlayWhenReady(false);
            saveCheckpoint();
        } else {
            // A result may already be queued on the main Looper after dispose.
            // The request generation also invalidates that queued callback.
            requests.cancel();
            disposeLookup();
            publishPending(PlaybackStateCompat.STATE_PAUSED);
        }
        main.removeCallbacks(checkpoint);
    }

    MobileCarHandoff snapshotForPhone() {
        if (released || current == null) return null;
        saveCheckpoint();
        boolean playing = player != null ? player.getPlayWhenReady()
                : requests.isLoading();
        return new MobileCarHandoff(current, playing);
    }

    /** Release on foreground phone-player takeover or service destruction. */
    void release() {
        released = true;
        requests.release();
        disposeLookup();
        releasePlayer();
    }

    private void releasePlayer() {
        cancelRetry();
        main.removeCallbacks(checkpoint);
        saveCheckpoint();
        if (connector != null) {
            connector.setPlayer(null);
            connector = null;
        }
        SimpleExoPlayer oldPlayer = player;
        player = null; // suppress callbacks emitted while releasing
        if (initializer != null) {
            initializer.release();
            initializer = null;
        }
        if (oldPlayer != null) oldPlayer.release();
        positionReady = false;
    }
}
