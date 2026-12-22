package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.media.session.PlaybackState;
import android.os.Build.VERSION;
import android.os.Bundle;
import android.os.ResultReceiver;
import android.net.Uri;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;
import com.liskovsoft.smartyoutubetv2.tv.util.ViewUtil;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.view.SurfaceView;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.leanback.app.RowsSupportFragment;
import androidx.leanback.media.PlayerAdapter;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ClassPresenterSelector;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.OnItemViewSelectedListener;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;
import androidx.leanback.widget.RowPresenter.ViewHolder;

import com.github.vkay94.dtpv.DoubleTapPlayerAdapter;
import com.github.vkay94.dtpv.DoubleTapPlayerView;
import com.github.vkay94.dtpv.youtube.YouTubeOverlay;
import com.github.vkay94.dtpv.youtube.YouTubeOverlay.PerformListener;
import com.google.android.exoplayer2.ControlDispatcher;
import com.google.android.exoplayer2.DefaultControlDispatcher;
import com.google.android.exoplayer2.DefaultRenderersFactory;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.ext.leanback.LeanbackPlayerAdapter;
import com.google.android.exoplayer2.ext.mediasession.MediaSessionConnector;
import com.google.android.exoplayer2.trackselection.AdaptiveTrackSelection;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.util.Util;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.liskovsoft.sharedutils.helpers.Helpers;
import com.liskovsoft.sharedutils.mylogger.Log;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.manager.PlayerUI;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.ChatReceiver;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.SeekBarSegment;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.PlaybackPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.views.PlaybackView;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.controller.ExoPlayerController;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.DebugInfoManager;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.ExoPlayerInitializer;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.other.SubtitleManager;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.renderer.CustomOverridesRenderersFactory;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.versions.selector.RestoreTrackSelector;
import com.liskovsoft.smartyoutubetv2.common.prefs.MainUIData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerData;
import com.liskovsoft.smartyoutubetv2.common.prefs.PlayerTweaksData;
import com.liskovsoft.smartyoutubetv2.common.utils.Utils;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.adapter.VideoGroupObjectAdapter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.CustomListRowPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.ShortsCardPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.VideoCardPresenter;
import com.liskovsoft.smartyoutubetv2.tv.presenter.base.OnItemLongPressedListener;
import com.liskovsoft.smartyoutubetv2.tv.ui.browse.video.GridFragmentHelper;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.LeanbackActivity;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.UriBackgroundManager;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.misc.ProgressBarManager;
import com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks.PlaybackTransportRowPresenter;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.mod.SeekModePlaybackFragment;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.mod.surface.SurfacePlaybackFragmentGlueHost;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.other.BackboneQueueNavigator;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.other.VideoPlayerGlue;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.other.VideoPlayerGlue.OnActionClickedListener;
import com.liskovsoft.smartyoutubetv2.tv.ui.playback.previewtimebar.StoryboardSeekDataProvider;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.chat.LiveChatView;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.time.DateTimeView;
import com.liskovsoft.smartyoutubetv2.tv.ui.widgets.time.EndingTimeView;
import com.liskovsoft.googlecommon.common.helpers.YouTubeHelper;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays selected video, loads playlist and related videos, and delegates playback to
 * {@link VideoPlayerGlue}.
 */
public class PlaybackFragment extends SeekModePlaybackFragment implements PlaybackView {
    private static final String TAG = PlaybackFragment.class.getSimpleName();
    private static final String SELECTED_VIDEO_ID = "SelectedVideoId";
    private static final int UPDATE_DELAY_MS = 100;
    private static final int SUGGESTIONS_START_INDEX = 1;
    private VideoPlayerGlue mPlayerGlue;
    private SimpleExoPlayer mPlayer;
    private PlaybackPresenter mPlaybackPresenter;
    private ArrayObjectAdapter mRowsAdapter;
    private ListRowPresenter mRowPresenter;
    private VideoCardPresenter mCardPresenter;
    private ShortsCardPresenter mShortsPresenter;
    private Map<Integer, VideoGroupObjectAdapter> mVideoGroupAdapters;
    private ExoPlayerController mExoPlayerController;
    private ExoPlayerInitializer mPlayerInitializer;
    private SubtitleManager mSubtitleManager;
    private DebugInfoManager mDebugInfoManager;
    private UriBackgroundManager mBackgroundManager;
    private RowsSupportFragment mRowsSupportFragment;
    private boolean mIsUIAnimationsEnabled = false;
    private boolean mIsEngineBlocked;
    private MediaSessionCompat mMediaSession;
    private MediaSessionConnector mMediaSessionConnector;
    private List<SeekBarSegment> mMobileSponsorSegments;
    private List<Video> mMobileChapters = java.util.Collections.emptyList();

    List<Video> getMobileChapters() { return mMobileChapters; }


    List<SeekBarSegment> getMobileSponsorSegments() {
        return mMobileSponsorSegments;
    }

    /**
     * Recalculate SponsorBlock track fractions after playback duration is
     * available. The controller checks the current video ID and preferences.
     */
    List<SeekBarSegment> getMobileSponsorSegmentsForDuration(long duration) {
        if (duration <= 0 || mPlaybackPresenter == null) {
            return java.util.Collections.emptyList();
        }
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SponsorBlockController sponsor =
                mPlaybackPresenter.getController(
                  com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SponsorBlockController.class);
        return sponsor != null ? sponsor.getMobileSeekBarSegments(duration)
                : java.util.Collections.emptyList();
    }

    private boolean mKeepMobilePlaybackInBackground;
    // ExoPlayerController stores Video via WeakReference. A long pause while
    // the phone is locked can collect the metadata even though the decoder
    // still has a prepared media source, leaving Android Auto with no title
    // and the Activity lifecycle unable to recognize the retained session.
    private Video mMobileCurrentVideo;

    void checkpointMobilePosition() {
        if (mPlaybackPresenter == null || !hasMobilePreparedMedia()) return;
        Video item = getVideo();
        if (item == null || !MobileDockPolicy.mayCheckpoint(item.isLive,item.incognito,
                getPositionMs(),getDurationMs())) return;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController state =
                mPlaybackPresenter.getController(com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.VideoStateController.class);
        if (state != null) state.checkpointMobilePosition(item.videoId);
    }

    boolean hasMobilePreparedMedia() {
        return mExoPlayerController != null &&
                mExoPlayerController.containsMedia();
    }

    void keepMobilePlaybackInBackground(boolean enabled) {
        if (MobileUi.isHandheld(getContext())) {
            mKeepMobilePlaybackInBackground = enabled;
            if (enabled) blockEngine(true);
        }
    }
    private DoubleTapPlayerAdapter mDoubleTapPlayerAdapter;
    private YouTubeOverlay mYouTubeOverlay;
    private Boolean mIsControlsShownPreviously;
    private Video mPendingFocus;
    private String mSelectedVideoId;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(null); // trying to fix bug with presets

        if (getContext() == null) {
            throw new IllegalStateException("Can't create PlaybackFragment: the context is null");
        }

        mSelectedVideoId = savedInstanceState != null ? savedInstanceState.getString(SELECTED_VIDEO_ID, null) : null;
        mVideoGroupAdapters = new HashMap<>();
        mBackgroundManager = getLeanbackActivity().getBackgroundManager();
        mBackgroundManager.setBackgroundColor(ContextCompat.getColor(getContext(), R.color.player_background));
        mPlayerInitializer = new ExoPlayerInitializer(getContext());

        mPlaybackPresenter = PlaybackPresenter.instance(getContext());
        mPlaybackPresenter.setView(this);
        mExoPlayerController = new ExoPlayerController(getContext(), mPlaybackPresenter);

        // Fix open previous video
        if (mPlaybackPresenter.getVideo() != null) {
            mSelectedVideoId = null;
        }

        initPresenters();
        setupEventListeners();
    }

    @Override
    public void onActivityCreated(@Nullable Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        mPlaybackPresenter.onViewInitialized();
        if (MobileUi.isHandheld(getContext()) && getView() != null) {
            getView().post(() -> {
                if (!isAdded() || getView() == null) return;
                // One phone control surface only. Hide the TV Leanback dock
                // entirely, while keeping its playback action adapter alive.
                View tvDock = getView().findViewById(R.id.playback_controls_dock);
                if (tvDock != null) tvDock.setVisibility(View.GONE);
                super.hideControlsOverlay(false);
            });
        }

        if (mSelectedVideoId != null) {
            mPlaybackPresenter.openVideo(mSelectedVideoId);
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = super.onCreateView(inflater, container, savedInstanceState);

        // We should use internal progress manager because it's used in many places like Exo engine etc.
        // ProgressBar.setRootView already called at this moment.
        ProgressBarManager.setup(getProgressBarManager(), (ViewGroup) root);

        return root;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);

        // Store position in case activity is crashed
        outState.putString(SELECTED_VIDEO_ID, getVideo() != null ? getVideo().videoId : null);
    }

    /**
     * Update background depending what's shown: controls or suggestions
     */
    private void updatePlayerBackground() {
        if (isOverlayShown()) {
            setBackgroundResource(isSuggestionsShown() ? R.drawable.player_background_suggestions : R.drawable.player_background_controls);
        }
    }

    // NOTE: depending of SDK version Start/Stop may be called with delay (SDK_INT > 23) or not called at all (PIP/Dialogs)!

    /**
     * Not called when using PIP or Dialogs on API >= 24
     */
    @Override
    public void onStart() {
        super.onStart();

        // Fix controls pop-up on Activity start/resume.
        // Should be called on earlier stage.
        hideControlsOverlay(true);

        if (Util.SDK_INT > 23) {
            initializePlayer();
        }
    }

    /**
     * Not called when using PIP or Dialogs on API >= 24
     */
    @Override
    public void onStop() {
        super.onStop();

        if (Util.SDK_INT > 23 &&
                !(MobileUi.isHandheld(getContext()) && mKeepMobilePlaybackInBackground
                    && mExoPlayerController != null && mExoPlayerController.containsMedia())) {
            maybeReleasePlayer();
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        if ((Util.SDK_INT <= 23 || mPlayer == null)) {
            initializePlayer();
        }

        // NOTE: don't move this into another place! Multiple components rely on it.
        mPlaybackPresenter.onViewResumed();

        showHideWidgets(true); // PIP mode fix
        mKeepMobilePlaybackInBackground = false;
        blockEngine(false); // reset bg mode
        //ExoPlayerInitializer.enableAudioFocus(mPlayer, true); // Restore focus after PIP
    }

    @Override
    public void onPause() {
        super.onPause();

        // NOTE: don't move this into another place! Multiple components rely on it.
        mPlaybackPresenter.onViewPaused();

        if (Util.SDK_INT <= 23 &&
                !(MobileUi.isHandheld(getContext()) && mKeepMobilePlaybackInBackground)) {
            maybeReleasePlayer();
        }

        showHideWidgets(false); // PIP mode fix
        //ExoPlayerInitializer.enableAudioFocus(mPlayer, false); // Disable focus in PIP
    }

    public void onDispatchKeyEvent(KeyEvent event) {
        // NOP
    }

    public void onDispatchTouchEvent(MotionEvent event) {
        // The sole mobile touch surface now owns taps, precise seek drags and
        // double-tap skip. Do not issue a second TV overlay/tickle event.
        if (MobileUi.isHandheld(getContext())) return;
        if (mDoubleTapPlayerAdapter != null && !isOverlayShown()) {
            boolean handled = mDoubleTapPlayerAdapter.onTouchEvent(event);

            if (handled)
                return;
        }

        applyTickle(event);
    }

    public void onDispatchGenericMotionEvent(MotionEvent event) {
        applyTickle(event);
    }

    private void applyTickle(MotionEvent event) {
        if (getView() != null && !isOverlayShown()) {
            getView().requestFocus(); // fix mouse DPAD emulation on API 28+
        }

        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            tickle(); // show Player UI
        }

        mPlaybackPresenter.onKeyDown(-1); // reset ui timer
    }

    public void onFinish() {
        if (Util.SDK_INT > 23) {
            maybeReleasePlayer();
        }

        mPlaybackPresenter.onFinish();
    }

    /** Refresh only the existing controls after a phone rotation or window resize. */
    void openMobileComments() {
        if (!(getActivity() instanceof PlaybackActivity) || mPlaybackPresenter == null) return;
        PlaybackActivity activity = (PlaybackActivity) getActivity();
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.CommentsController controller =
                mPlaybackPresenter.getController(com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.CommentsController.class);
        if (controller == null) return;
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.CommentsReceiver receiver =
                controller.createMobileReceiver((replies, title) ->
                        MobileCommentsSheet.show(activity, replies, title));
        if (receiver != null) {
            MobileCommentsSheet.show(activity, receiver, "Comments");
        } else {
            android.widget.Toast.makeText(activity, "Comments unavailable for this video",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    public void mobileAction(int actionId) {
        if (mPlaybackPresenter == null) return;
        int state = 0;
        try {
            if (mPlayerGlue != null) state = mPlayerGlue.getButtonState(actionId);
        } catch (RuntimeException ignored) {}
        mPlaybackPresenter.onButtonClicked(actionId, state);
    }

    private final java.util.Set<String> mMobilePagedRecommendations = new java.util.HashSet<>();

    public void onMobileSuggestionVisible(Video video) {
        if (video == null || mVideoGroupAdapters == null || mPlaybackPresenter == null) return;
        for (VideoGroupObjectAdapter group : mVideoGroupAdapters.values()) {
            int index = group.indexOf(video);
            if (index < 0 || index < group.size() - ViewUtil.ROW_SCROLL_CONTINUE_NUM) continue;
            Video last = (Video) group.get(group.size() - 1);
            String key = last.videoId != null ? last.videoId : last.toString();
            if (mMobilePagedRecommendations.add(key)) mPlaybackPresenter.onScrollEnd(last);
            break;
        }
    }

    public void openMobileSuggestion(Video video) {
        if (video != null && mPlaybackPresenter != null) {
            mPlaybackPresenter.onSuggestionItemClicked(video);
        }
    }

    void refreshMobileSuggestions() {
        if (!MobileUi.isHandheld(getContext()) || mPlaybackPresenter == null ||
                getVideo() == null) return;
        // Request the same related-video sources as the original player.
        // Do not reload or seek the currently playing video.
        com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController
                controller = mPlaybackPresenter.getController(
                  com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers.SuggestionsController.class);
        if (controller != null) controller.loadSuggestions(getVideo());
    }

    private void reportMobileSuggestions() {
        if (!MobileUi.isHandheld(getContext()) || getView() == null) return;
        // Post AFTER the existing adapters handle the video group mutation.
        getView().post(() -> {
            if (getActivity() instanceof PlaybackActivity && mRowsAdapter != null) {
                ((PlaybackActivity) getActivity()).onMobileSuggestionsChanged(mRowsAdapter);
            }
        });
    }

    public void onMobileWindowResized() {
        if (getView() != null && mPlayerGlue != null) {
            notifyPlaybackRowChanged();
        }
    }

    /**
     * Restore VIDEO rendering after rotation or unlock via the single
     * SurfaceHolderGlueHost lifecycle owner. The previous implementation
     * called setVideoTextureView() directly, replacing the TextureView
     * wrapper's SurfaceTextureListener; it could also stop retrying before
     * the fullscreen container had even finished measuring.
     *
     * @return true only once a measured, attached surface was handed back to
     * the existing LeanbackPlayerAdapter.
     */
    /** Frame-composited signal from the original TextureView listener. */
    long lastMobileVideoFrameUptimeMs() {
        return lastCompositedVideoFrameUptimeMs();
    }

    boolean restoreMobileVideoSurfaceAfterUnlock() {
        if (!MobileUi.isHandheld(getContext()) || !isAdded() ||
                mPlayer == null || getView() == null) return false;
        View renderer = getSurfaceView();
        if (renderer == null || !MobileRotationSurfacePolicy.hasUsableFrame(
                renderer.getWidth(), renderer.getHeight(),
                renderer.isAttachedToWindow())) return false;
        try {
            if (!refreshExistingVideoSurface()) return false;
            renderer.invalidate();
            onMobileWindowResized();
            return true;
        } catch (RuntimeException exception) {
            Log.e(TAG, "Managed mobile surface recovery failed: " +
                    exception.getMessage());
            return false;
        }
    }

    public void onPIPChanged(boolean isInPIP) {
        if (!isInPIP) {
            // Fix partially disappeared buttons after exit from PIP???
            notifyPlaybackRowChanged();
        }
    }

    @Override
    protected void onSeekPositionChanged(long positionMs) {
        mPlaybackPresenter.onSeekPositionChanged(positionMs);
    }

    public void skipToNext() {
        if (mPlayerGlue != null) {
            mPlayerGlue.next();
        }
    }

    public void skipToPrevious() {
        if (mPlayerGlue != null) {
            mPlayerGlue.previous();
        }
    }

    public void rewind() {
        if (mPlayerGlue != null) {
            mPlayerGlue.rewind();
        }
    }

    public void fastForward() {
        if (mPlayerGlue != null) {
            mPlayerGlue.fastForward();
        }
    }

    private int getPlayerRowIndex() {
        int selectedPosition = 0;

        if (mRowsSupportFragment != null && mRowsSupportFragment.getVerticalGridView() != null) {
            selectedPosition = mRowsSupportFragment.getVerticalGridView().getSelectedPosition();
        }

        return selectedPosition;
    }

    private void setPlayerRowIndex(int index) {
        if (mRowsSupportFragment != null && mRowsSupportFragment.getVerticalGridView() != null) {
            mRowsSupportFragment.getVerticalGridView().setSelectedPosition(index);
        }
    }

    @Override
    public void restartEngine() {
        if (isDetached() || getContext() == null) {
            Log.e(TAG, "Can't restart engine. Seems that player activity is being destroyed.");
            return;
        }

        releasePlayer();
        // Improve memory usage??? Player may hangs on a second after close
        //Runtime.getRuntime().gc();
        initializePlayer();
    }

    @Override
    public void reloadPlayback() {
        if (mPlayer != null) {
            mPlaybackPresenter.onEngineReleased();
            mPlaybackPresenter.onEngineInitialized();
        }
    }

    /**
     * Internal method. Intended for enclosed Activity.
     */
    public void maybeReleasePlayer() {
        if (isEngineBlocked()) {
            Log.d(TAG, "releasePlayer: Playback activity is blocked. Exiting...");
            return;
        }

        releasePlayer();
    }

    private void releasePlayer() {
        if (mPlayer != null) {
            Log.d(TAG, "releasePlayer: Start releasing player engine...");
            mPlaybackPresenter.onEngineReleased();
            destroyPlayerObjects();
        }
    }

    private void initializePlayer() {
        if (mPlayer != null) {
            Log.d(TAG, "Skip player initialization.");
            return;
        }

        createPlayerObjects();

        mPlaybackPresenter.setView(this); // replaced by the embed player?
        mPlaybackPresenter.onEngineInitialized();
    }

    private void destroyPlayerObjects() {
        setAdapter(null); // PlayerGlue->LeanbackPlayerAdapter->Context memory leak fix
        if (mRowsAdapter != null) {
            mRowsAdapter.clear();
            mRowsAdapter = null;
        }
        // pollution exo SegmentBase.SegmentTimelineElement 3 million allocation and grown after the player reinstantiation
        setPlaybackRow(null);
        setOnPlaybackItemViewClickedListener(null);
        setHostCallback(null);
        setPlaybackSeekUiClient(null);
        setPlaybackRowPresenter(null);
        setOnKeyInterceptListener(null);
        if (mRowsSupportFragment != null && mRowsSupportFragment.getVerticalGridView() != null) {
            mRowsSupportFragment.getVerticalGridView().setAdapter(null);
            mRowsSupportFragment.getBridgeAdapter().clear();
            mRowsSupportFragment.getBridgeAdapter().getPresenterMapper().clear();
            mRowsSupportFragment = null;
        }
        if (mMediaSessionConnector != null) {
            mMediaSessionConnector.setPlayer(null);
            mMediaSessionConnector.setControlDispatcher(null);
            mMediaSessionConnector.setMediaMetadataProvider(null);
            mMediaSessionConnector.setQueueNavigator(null);
            mMediaSessionConnector = null;
        }
        if (mMediaSession != null) {
            if (MobileUi.isHandheld(getContext())) {
                MobilePlaybackService.detachMediaSession(mMediaSession);
            } else {
                mMediaSession.setActive(false);
                mMediaSession.release();
            }
            mMediaSession = null;
        }
        if (mPlayerGlue != null) {
            ((PlaybackTransportRowPresenter) mPlayerGlue.getPlaybackRowPresenter()).setOnActionLongClickedListener(null);
            ((PlaybackTransportRowPresenter) mPlayerGlue.getPlaybackRowPresenter()).setOnActionClickedListener(null);
            mPlayerGlue.getPlayerAdapter().onDetachedFromHost();
            mPlayerGlue.setHost(null);
            mPlayerGlue = null;
        }
        if (mDebugInfoManager != null) {
            mDebugInfoManager.show(false);
            mDebugInfoManager = null;
        }
        mPlayerInitializer.release();
        // Fix access calls when player isn't initialized
        mExoPlayerController.release();
        mPlayer = null;
        mSubtitleManager = null;
        if (mYouTubeOverlay != null) {
            mYouTubeOverlay
                    .player(null)
                    .playerView(null)
                    .performListener(null);
        }
        mDoubleTapPlayerAdapter = null;
    }

    private void createPlayerObjects() {
        // NOTE: position matters!

        createPlayer();

        createPlayerGlue();

        //createSubtitleManager();

        //createDebugManager();

        createMediaSession();

        initializePlayerRows();

        initializeGlobalClock();

        initializeGlobalEndingTime();

        initializePixelRatio();

        initializeDoubleTapHandler();
    }

    private void createPlayer() {
        // Use default or pass your bandwidthMeter here: bandwidthMeter = new DefaultBandwidthMeter.Builder(getContext()).build()
        DefaultTrackSelector trackSelector = new RestoreTrackSelector(new AdaptiveTrackSelection.Factory());
        mExoPlayerController.setTrackSelector(trackSelector);

        DefaultRenderersFactory renderersFactory = new CustomOverridesRenderersFactory(getContext());
        mPlayer = mPlayerInitializer.createPlayer(getContext(), renderersFactory, trackSelector);

        mExoPlayerController.setPlayer(mPlayer);
        if (MobileUi.isHandheld(getContext())) {
            // Apply the media focus contract to phone, PiP and car handoff
            // even if the legacy television preference was turned off.
            mPlayer.setAudioAttributes(new com.google.android.exoplayer2.audio.AudioAttributes.Builder()
                    .setUsage(com.google.android.exoplayer2.C.USAGE_MEDIA)
                    .setContentType(com.google.android.exoplayer2.C.CONTENT_TYPE_MUSIC).build(),true);
            // API 31 auto-PiP must be configured when playback REALLY begins,
            // not only at metadata selection before the decoder is ready.
            mPlayer.addListener(new Player.EventListener() {
                @Override public void onPlayerStateChanged(boolean playWhenReady, int state) {
                    if (getActivity() instanceof PlaybackActivity) {
                        ((PlaybackActivity) getActivity())
                                .onMobilePlaybackReadinessChanged(playWhenReady);
                    }
                }
            });
        }
    }

    private void createPlayerGlue() {
        PlayerAdapter playerAdapter = new LeanbackPlayerAdapter(getContext(), mPlayer, UPDATE_DELAY_MS); // NOTE: possible context memory leak

        OnActionClickedListener playerActionListener = new PlayerActionListener();
        mPlayerGlue = new VideoPlayerGlue(getContext(), playerAdapter, playerActionListener); // NOTE: possible context memory leak
        mPlayerGlue.setHost(new SurfacePlaybackFragmentGlueHost(this));
        mPlayerGlue.setSeekEnabled(true);
        // Static sabr timeline doesn't know the live stream state. Ask the controller when needed (like dash does)
        mPlayerGlue.setLiveStateProvider(mExoPlayerController);
        mPlayerGlue.setControlsOverlayAutoHideEnabled(false); // don't show controls on some player events like play/pause/end
        StoryboardSeekDataProvider.setSeekProvider(mPlayerGlue);
        hideControlsOverlay(true); // fix player ui not synced correctly

        mIsUIAnimationsEnabled = getPlayerTweaksData().isUIAnimationsEnabled();

        mExoPlayerController.setPlayerView(mPlayerGlue);
    }

    private void createSubtitleManager() {
        if (getView() == null || mPlayer == null) {
            return;
        }

        if (mSubtitleManager == null) {
            mSubtitleManager = new SubtitleManager(getView().findViewById(R.id.leanback_subtitles));

            // subs renderer
            if (mPlayer.getTextComponent() != null) {
                mPlayer.getTextComponent().addTextOutput(mSubtitleManager);
            }
        }
    }

    private void createDebugManager() {
        if (getView() == null) {
            return;
        }

        if (mDebugInfoManager == null) {
            mDebugInfoManager = new DebugInfoManager(getView().findViewById(R.id.debug_view_group), mPlayer, mPlayerInitializer);
        }
    }

    private void initializeGlobalClock() {
        if (getView() == null) {
            return;
        }

        DateTimeView clock = getView().findViewById(R.id.global_time);
        clock.showDate(false);
        clock.setVisibility(getPlayerData().isGlobalClockEnabled() ? View.VISIBLE : View.GONE);
    }

    private void initializeGlobalEndingTime() {
        if (getView() == null) {
            return;
        }

        EndingTimeView endingTime = getView().findViewById(R.id.global_ending_time);
        endingTime.setVisibility(getPlayerData().isGlobalEndingTimeEnabled() ? View.VISIBLE : View.GONE);
    }

    private void initializePixelRatio() {
        setPixelRatio(getPlayerTweaksData().getPixelRatio());
    }

    private void initializeDoubleTapHandler() {
        if (getContext() == null || getView() == null || !Helpers.isTouchSupported(getContext())) {
            return;
        }

        if (mYouTubeOverlay == null) {
            ViewStub youTubeOverlayStub = getView().findViewById(R.id.youtube_overlay_stub);
            if (youTubeOverlayStub != null) {
                mYouTubeOverlay = (YouTubeOverlay) youTubeOverlayStub.inflate();
            } else {
                mYouTubeOverlay = getView().findViewById(R.id.youtube_overlay);
            }
        }

        mDoubleTapPlayerAdapter = new DoubleTapPlayerAdapter(getView());
        mDoubleTapPlayerAdapter.onSingleTap(this::applyTickle);
        mDoubleTapPlayerAdapter.controller(mYouTubeOverlay);
        mYouTubeOverlay
                .player(mPlayer)
                .playerView(mDoubleTapPlayerAdapter)
                .seekSeconds(getPlayerData().getSeekIncrementMs() / 1_000)
                .performListener(new PerformListener() {
            @Override
            public void onAnimationStart() {
                mYouTubeOverlay.setVisibility(View.VISIBLE);
            }

            @Override
            public void onAnimationEnd() {
                mYouTubeOverlay.setVisibility(View.GONE);
            }

            @Override
            public Boolean shouldForward(@NonNull Player player, @NonNull DoubleTapPlayerView playerView, float posX) {
                if (player.getPlaybackState() == PlaybackState.STATE_ERROR ||
                        player.getPlaybackState() == PlaybackState.STATE_NONE ||
                        player.getPlaybackState() == PlaybackState.STATE_STOPPED) {

                    playerView.cancelInDoubleTapMode();
                    return false;
                }

                if (player.getCurrentPosition() > 500 && posX < playerView.getPlayerWidth() * 0.35)
                    return false;

                if (player.getCurrentPosition() < player.getDuration() && posX > playerView.getPlayerWidth() * 0.65)
                    return true;

                return false;
            }
        });
    }

    private void createMediaSession() {
        if (VERSION.SDK_INT <= 19 || getContext() == null) {
            // Fix Android 4.4 bug: java.lang.IllegalArgumentException: MediaButtonReceiver component may not be null
            return;
        }

        // NOTE: No way to disable only a notifications. We need to disable the media session instead.
        boolean mobile = MobileUi.isHandheld(getContext());
        boolean disableNotifications = !mobile && getPlayerTweaksData().isPlaybackNotificationsDisabled();
        // Atomically transfer the ONE MediaSession from service-owned Android
        // Auto audio back to the foreground phone player, without two decoders.
        if (mobile) MobilePlaybackService.fragmentSessionAttached();
        mMediaSession = mobile ? MobilePlaybackService.session(getContext())
                : new MediaSessionCompat(getContext().getApplicationContext(),
                        getContext().getPackageName());
        mMediaSession.setActive(!disableNotifications);
        mMediaSessionConnector = new MediaSessionConnector(mMediaSession);

        try {
            mMediaSessionConnector.setPlayer(mPlayer);
        } catch (NoSuchMethodError e) {
            // Android 9, Sony
            // No virtual method setState(IJFJ)Landroid/media/session/PlaybackState$Builder;
            // in class Landroid/media/session/PlaybackState$Builder;
            return;
        }

        // NOTE: Don't set to null. This won't disable a notifications but makes them empty.
        mMediaSessionConnector.setMediaMetadataProvider(player -> {
            if (getVideo() == null) {
                return null;
            }

            MediaMetadataCompat.Builder metadataBuilder = new MediaMetadataCompat.Builder();

            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, getVideo().videoId);
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_TITLE, getVideo().getTitleFull());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, getVideo().getTitleFull());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, getVideo().getAuthor());
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, Helpers.toString(getVideo().getSecondTitleFull()));
            metadataBuilder.putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, getVideo().getCardImageUrl());
            metadataBuilder.putLong(MediaMetadataCompat.METADATA_KEY_DURATION, getDurationMs());

            return metadataBuilder.build();
        });

        mMediaSessionConnector.setQueueNavigator(new BackboneQueueNavigator() {
            @Override
            public long getSupportedQueueNavigatorActions(Player player) {
                return PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SKIP_TO_NEXT;
            }

            @Override
            public void onSkipToPrevious(Player player, ControlDispatcher controlDispatcher) {
                mPlaybackPresenter.onPreviousClicked();
            }

            @Override
            public void onSkipToNext(Player player, ControlDispatcher controlDispatcher) {
                mPlaybackPresenter.onNextClicked();
            }
        });

        if (mobile) {
            // Standard transport actions as well as the visible custom actions.
            // Host-provided rewind/fast-forward and steering media keys use
            // the same ten-second increments.
            mMediaSessionConnector.setRewindIncrementMs((int) MobileCarSeekPolicy.JUMP_MS);
            mMediaSessionConnector.setFastForwardIncrementMs((int) MobileCarSeekPolicy.JUMP_MS);
            // Exact +/-10 s Android Auto actions, exposed via the SAME existing
            // media session. They do not create a second player or seek live
            // streams that the decoder marks non-seekable.
            mMediaSessionConnector.setCustomActionProviders(
                    mobileCarSeekAction(MobilePlaybackService.ACTION_SEEK_BACK_10,
                            "Back 10 seconds", R.drawable.mobile_ic_back_10, false),
                    mobileCarSeekAction(MobilePlaybackService.ACTION_SEEK_FORWARD_10,
                            "Forward 10 seconds", R.drawable.mobile_ic_forward_10, true),
                    mobileCarSeekAction(MobileCarSeekPolicy.RECAP,"Replay last minute",R.drawable.soky_recap,false),
                    mobileCarSeekAction(MobileCarSeekPolicy.RESTART,"Start over",R.drawable.soky_restart,false));
        }

        if (mobile) {
            // Android Auto marks the Now Playing node as PLAYABLE and sends
            // PLAY_FROM_MEDIA_ID when tapped. Without a PlaybackPreparer the
            // legacy MediaSessionConnector ignores that request, giving a
            // blank/error car screen even while the phone decoder exists.
            // Resume only the ALREADY selected phone video audio; never start
            // new video browsing/visual playback in the car.
            mMediaSessionConnector.setPlaybackPreparer(
                    new MediaSessionConnector.PlaybackPreparer() {
                @Override public long getSupportedPrepareActions() {
                    return PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID |
                            PlaybackStateCompat.ACTION_PREPARE_FROM_MEDIA_ID;
                }
                @Override public void onPrepare(boolean playWhenReady) {
                    // Not advertised; preserve the existing phone player.
                }
                @Override public void onPrepareFromMediaId(String mediaId,
                        boolean playWhenReady, Bundle extras) {
                    if (getVideo() != null && playWhenReady &&
                            MobileCarResumePolicy.matchesCurrentMedia(mediaId, getVideo().videoId)) {
                        setPlayWhenReady(true);
                    }
                }
                @Override public void onPrepareFromSearch(String query,
                        boolean playWhenReady, Bundle extras) {}
                @Override public void onPrepareFromUri(Uri uri,
                        boolean playWhenReady, Bundle extras) {}
                @Override public boolean onCommand(Player player,
                        ControlDispatcher dispatcher, String command, Bundle extras,
                        ResultReceiver callback) { return false; }
            });
        }

        // Fix exoplayer pause when switching AFR. The code seems buggy.
        mMediaSessionConnector.setControlDispatcher(new DefaultControlDispatcher() {
            @Override
            public boolean dispatchSetPlayWhenReady(Player player, boolean playWhenReady) {
                // Fix exoplayer pause after activity is resumed (AFR switching).
                // It's tied to activity state transitioning because window has different mode.
                // NOTE: may be a problems with background playback or bluetooth button events
                // Mobile media-session commands are explicit user commands;
                // the legacy TV auto-frame-rate workaround must not swallow
                // Pause/Play from Android Auto or Bluetooth.
                if (!mobile && System.currentTimeMillis() - getPlayerData().getAfrSwitchTimeMs() < 5_000) {
                    return false;
                }

                return super.dispatchSetPlayWhenReady(player, playWhenReady);
            }

            @Override public boolean dispatchSeekTo(Player player, int windowIndex, long positionMs) {
                if (mobile && (mExoPlayerController == null
                        || !mExoPlayerController.containsMedia()
                        || mExoPlayerController.isSeekBlocked()
                        || !player.isCurrentWindowSeekable())) return false;
                return super.dispatchSeekTo(player, windowIndex, positionMs);
            }
        });
    }

    private MediaSessionConnector.CustomActionProvider mobileCarSeekAction(
            String actionName, String label, int icon, boolean forward) {
        return new MediaSessionConnector.CustomActionProvider() {
            @Override public PlaybackStateCompat.CustomAction getCustomAction(Player player) {
                // A paused prepared item remains seekable from Android Auto,
                // including while the phone screen is locked.
                if (player == null || mExoPlayerController == null ||
                        !mExoPlayerController.containsMedia() ||
                        !player.isCurrentWindowSeekable() ||
                        (MobileCarSeekPolicy.extra(actionName) && player.isCurrentWindowDynamic()) ||
                        mExoPlayerController.isSeekBlocked())
                    return null;
                return new PlaybackStateCompat.CustomAction.Builder(
                        actionName, label, icon).build();
            }

            @Override public void onCustomAction(Player player,
                    ControlDispatcher controlDispatcher, String action, Bundle extras) {
                if (!actionName.equals(action) || player == null ||
                        mExoPlayerController == null ||
                        !mExoPlayerController.containsMedia()) return;
                long destination = MobileCarSeekPolicy.forAction(actionName,
                        player.getCurrentPosition(), player.getDuration(),
                        player.isCurrentWindowSeekable() &&
                                !mExoPlayerController.isSeekBlocked(), forward);
                if (destination >= 0)
                    controlDispatcher.dispatchSeekTo(
                            player, player.getCurrentWindowIndex(), destination);
            }
        };
    }

    private void initializePlayerRows() {
        mRowsSupportFragment = (RowsSupportFragment) getChildFragmentManager().findFragmentById(
                R.id.playback_controls_dock);

        /*
         * To add a new row to the mPlayerAdapter and not lose the controls row that is provided by the
         * glue, we need to compose a new row with the controls row and our related videos row.
         *
         * We start by creating a new {@link ClassPresenterSelector}. Then add the controls row from
         * the media player glue, then add the related videos row.
         */
        ClassPresenterSelector presenterSelector = new ClassPresenterSelector();
        presenterSelector.addClassPresenter(
                mPlayerGlue.getControlsRow().getClass(), mPlayerGlue.getPlaybackRowPresenter());
        presenterSelector.addClassPresenter(ListRow.class, mRowPresenter);

        mRowsAdapter = new ArrayObjectAdapter(presenterSelector);

        // player controls row
        mRowsAdapter.add(mPlayerGlue.getControlsRow());

        setAdapter(mRowsAdapter);
    }

    private void initPresenters() {
        mRowPresenter = new CustomListRowPresenter() {
            @Override
            protected void onBindRowViewHolder(RowPresenter.ViewHolder holder, Object item) {
                super.onBindRowViewHolder(holder, item);

                focusPendingSuggestedItem(holder);
            }

            @Override
            protected void onRowViewSelected(RowPresenter.ViewHolder holder, boolean selected) {
                super.onRowViewSelected(holder, selected);

                updatePlayerBackground();

                // Don't select the pending item here because multiple items will be focused.
                //if (selected) {
                //    focusPendingSuggestedItem();
                //}
            }
        };
        mRowPresenter.enableChildRoundedCorners(getMainUIData().isUiTweakEnabled(MainUIData.UI_TWEAK_ROUNDED_CORNERS));

        mCardPresenter = new VideoCardPresenter();
        mShortsPresenter = new ShortsCardPresenter();
    }

    private void setupEventListeners() {
        setOnItemViewClickedListener(new ItemViewClickedListener());
        setOnItemViewSelectedListener(new ItemViewSelectedListener());
        mCardPresenter.setOnItemViewLongPressedListener(new ItemViewLongPressedListener());
        mShortsPresenter.setOnItemViewLongPressedListener(new ItemViewLongPressedListener());
    }

    private final class ItemViewLongPressedListener implements OnItemLongPressedListener {
        @Override
        public void onItemLongPressed(
                Presenter.ViewHolder itemViewHolder,
                Object item) {

            if (item instanceof Video) {
                mPlaybackPresenter.onSuggestionItemLongClicked((Video) item);
            }
        }
    }

    private final class ItemViewClickedListener implements androidx.leanback.widget.OnItemViewClickedListener {
        @Override
        public void onItemClicked(
                Presenter.ViewHolder itemViewHolder,
                Object item,
                RowPresenter.ViewHolder rowViewHolder,
                Row row) {

            if (item instanceof Video) {
                mPlaybackPresenter.onSuggestionItemClicked((Video) item);
            }
        }
    }

    private final class ItemViewSelectedListener implements OnItemViewSelectedListener {
        @Override
        public void onItemSelected(Presenter.ViewHolder itemViewHolder, Object item,
                                   RowPresenter.ViewHolder rowViewHolder, Row row) {
            if (item instanceof Video) {
                mBackgroundManager.setBackgroundFrom((Video) item);

                checkScrollEnd((Video)item);
            }
        }

        private void checkScrollEnd(Video item) {
            for (VideoGroupObjectAdapter adapter : mVideoGroupAdapters.values()) {
                int index = adapter.indexOf(item);

                if (index != -1) {
                    int size = adapter.size();
                    if (index > (size - 4)) {
                        mPlaybackPresenter.onScrollEnd(item);
                    }
                    break;
                }
            }
        }
    }

    private class PlayerActionListener implements VideoPlayerGlue.OnActionClickedListener {
        @Override
        public void onPrevious() {
            mPlaybackPresenter.onPreviousClicked();
        }

        @Override
        public void onNext() {
            mPlaybackPresenter.onNextClicked();
        }

        @Override
        public void onPlay() {
            mPlaybackPresenter.onPlayClicked();
        }

        @Override
        public void onPause() {
            mPlaybackPresenter.onPauseClicked();
        }

        @Override
        public void onAction(int actionId, int actionIndex) {
            mPlaybackPresenter.onButtonClicked(actionId, actionIndex);
        }

        @Override
        public void onLongAction(int actionId, int actionIndex) {
            mPlaybackPresenter.onButtonLongClicked(actionId, actionIndex);
        }

        @Override
        public void onTopEdgeFocused() {
            showOverlay(false);
        }

        @Override
        public boolean onKeyDown(int keyCode) {
            return mPlaybackPresenter.onKeyDown(keyCode);
        }
    }

    /** Notification-only handoff: load the same media and retain the
     * service player's latest position and explicit Play/Pause intent. */
    void openMobileCarHandoff(MobileCarHandoff handoff) {
        if (handoff == null || handoff.media == null || mPlaybackPresenter == null) return;
        Video video = Video.from(handoff.media.videoId);
        video.title = handoff.media.title;
        video.author = handoff.media.artist;
        video.mobileCarHandoffPositionMs = handoff.media.positionMs;
        video.mobileCarHandoffPlayWhenReady = handoff.playWhenReady;
        // The Activity already exists; avoid a second navigation/startView.
        mPlaybackPresenter.onNewVideo(video);
    }

    // Begin Ui events

    @Override
    public void setVideo(Video video) {
        if (MobileUi.isHandheld(getContext())) {
            mMobileCurrentVideo = video;
            mMobileChapters = java.util.Collections.emptyList();
            if (getActivity() instanceof PlaybackActivity)
                ((PlaybackActivity) getActivity()).onMobileChaptersChanged(mMobileChapters);
        }
        mExoPlayerController.setVideo(video);
        if (MobileUi.isHandheld(getContext()) && getActivity() instanceof PlaybackActivity) {
            ((PlaybackActivity) getActivity()).onMobileVideoChanged(video);
        }

        if (mPlayerGlue != null && video != null) {
            // Preserve player formatting
            mPlayerGlue.setTitle(video.getTitleFull() != null ? video.getTitleFull() : "...");
            mPlayerGlue.setSubtitle(video.getSecondTitleFull() != null ? createSubtitle(video) : "...");
            mPlayerGlue.setVideo(video);
        }
    }

    @Override
    public void showBackground(String url) {
        mBackgroundManager.showBackground(url);
    }

    @Override
    public void showBackgroundColor(int colorResId) {
        mBackgroundManager.showBackgroundColor(colorResId);
    }

    private CharSequence createSubtitle(Video video) {
        CharSequence result = video.getSecondTitleFull();

        if (getContext() != null && video.isLive) {
            result = TextUtils.concat( result, " ", Video.TERTIARY_TEXT_DELIM, " ", Utils.color(getContext().getString(R.string.badge_live), ContextCompat.getColor(getContext(), R.color.red)));
        }

        if (getContext() != null && video.likeCount != null) {
            result = TextUtils.concat(result, " ", Video.TERTIARY_TEXT_DELIM, " ", video.likeCount, Helpers.NON_BREAKING_SPACE, Helpers.THUMB_UP); // color of thumb cannot be changed
        }

        if (getContext() != null && video.dislikeCount != null) {
            result = TextUtils.concat(result, " ", Video.TERTIARY_TEXT_DELIM, " ", video.dislikeCount, Helpers.NON_BREAKING_SPACE, Helpers.THUMB_DOWN); // color of thumb cannot be changed
        }

        if (getContext() != null && video.subscriberCount != null) {
            result = TextUtils.concat(result, " ", Video.TERTIARY_TEXT_DELIM, " ", video.subscriberCount.replace(" ", Helpers.NON_BREAKING_SPACE));
        }

        return result;
    }

    private CharSequence createNextTitle(Video video) {
        CharSequence result = null;

        if (video != null) {
            result = YouTubeHelper.createInfo(video.getTitle(), video.getAuthor());
        }

        return result;
    }

    @Override
    public void loadStoryboard() {
        if (mPlayerGlue.getSeekProvider() instanceof StoryboardSeekDataProvider) {
            ((StoryboardSeekDataProvider) mPlayerGlue.getSeekProvider()).init(getVideo(), mExoPlayerController.getDurationMs());
        }
    }

    @Override
    public void setTitle(String title) {
        mPlayerGlue.setTitle(title);
    }

    @Override
    public void showProgressBar(boolean show) {
        if (getProgressBarManager() == null) {
            return;
        }

        // Fix interrupted progress (by suggestions, etc). The video player can handle these states correctly.
        if (mExoPlayerController.isLoading() || mExoPlayerController.isBuffering()) {
            return;
        }

        if (show) {
            getProgressBarManager().show();
        } else {
            getProgressBarManager().hide();
        }
    }

    @Override
    public void setSeekBarSegments(List<SeekBarSegment> segments) {
        if (mPlayerGlue != null) mPlayerGlue.setSeekBarSegments(segments);
        if (MobileUi.isHandheld(getContext())) {
            // SponsorBlock runs asynchronous fetches; marshal Android view
            // updates to the main thread and discard stale lists on new video.
            mMobileSponsorSegments = segments == null ? null : new java.util.ArrayList<>(segments);
            if (getActivity() instanceof PlaybackActivity) {
                PlaybackActivity activity = (PlaybackActivity) getActivity();
                activity.runOnUiThread(() ->
                    activity.onMobileSponsorSegmentsChanged(mMobileSponsorSegments));
            }
        }
    }

    @Override
    public void updateEndingTime() {
        if (getView() != null) {
            EndingTimeView endingTime = getView().findViewById(R.id.global_ending_time);
            endingTime.update();
        }
    }

    @Override
    public void setChatReceiver(ChatReceiver chatReceiver) {
        if (getView() != null) {
            LiveChatView liveChat = getView().findViewById(R.id.live_chat);
            liveChat.setChatReceiver(chatReceiver);
        }
    }

    // End Ui events

    // Begin Engine Events

    @Override
    public void openSabr(MediaItemFormatInfo formatInfo) {
        mExoPlayerController.openSabr(formatInfo);
    }

    @Override
    public void openDash(MediaItemFormatInfo formatInfo) {
        mExoPlayerController.openDash(formatInfo);
    }

    @Override
    public void openDash(InputStream dashManifest) {
        mExoPlayerController.openDash(dashManifest);
    }

    @Override
    public void openDashUrl(String dashManifestUrl) {
        mExoPlayerController.openDashUrl(dashManifestUrl);
    }

    @Override
    public void openHlsUrl(String hlsPlaylistUrl) {
        mExoPlayerController.openHlsUrl(hlsPlaylistUrl);
    }

    @Override
    public void openUrlList(List<String> urlList) {
        mExoPlayerController.openUrlList(urlList);
    }

    @Override
    public void openMerged(MediaItemFormatInfo formatInfo, String hlsPlaylistUrl) {
        mExoPlayerController.openMerged(formatInfo, hlsPlaylistUrl);
    }

    @Override
    public void openMerged(InputStream dashManifest, String hlsPlaylistUrl) {
        mExoPlayerController.openMerged(dashManifest, hlsPlaylistUrl);
    }

    @Override
    public long getPositionMs() {
        return mExoPlayerController.getPositionMs();
    }

    @Override
    public void setPositionMs(long positionMs) {
        mExoPlayerController.setPositionMs(positionMs);
    }

    @Override
    public long getDurationMs() {
        return mExoPlayerController.getDurationMs();
    }

    @Override
    public void setPlayWhenReady(boolean play) {
        mExoPlayerController.setPlayWhenReady(play);
        if (getActivity() instanceof PlaybackActivity)
            ((PlaybackActivity) getActivity()).onMobilePlaybackReadinessChanged(play);
    }

    @Override
    public boolean getPlayWhenReady() {
        return mExoPlayerController.getPlayWhenReady();
    }

    @Override
    public boolean isPlaying() {
        return mExoPlayerController.isPlaying();
    }

    @Override
    public boolean isLoading() {
        return mExoPlayerController.isLoading();
    }

    @Override
    public List<FormatItem> getVideoFormats() {
        return mExoPlayerController.getVideoFormats();
    }

    @Override
    public List<FormatItem> getAudioFormats() {
        return mExoPlayerController.getAudioFormats();
    }

    @Override
    public List<FormatItem> getSubtitleFormats() {
        return mExoPlayerController.getSubtitleFormats();
    }

    @Override
    public void setFormat(FormatItem formatItem) {
        // Android 4.4 fix for format selection dialog (player destroyed when dialog is focused)
        mExoPlayerController.selectFormat(formatItem);
    }

    @Override
    public FormatItem getVideoFormat() {
        return mExoPlayerController.getVideoFormat();
    }

    @Override
    public FormatItem getAudioFormat() {
        return mExoPlayerController.getAudioFormat();
    }

    @Override
    public FormatItem getSubtitleFormat() {
        return mExoPlayerController.getSubtitleFormat();
    }

    @Override
    public boolean isEngineInitialized() {
        return mPlayer != null;
    }

    @Override
    public void blockEngine(boolean block) {
        mIsEngineBlocked = block;
    }

    @Override
    public boolean isEngineBlocked() {
        return mIsEngineBlocked;
    }

    @Override
    public boolean isInPIPMode() {
        PlaybackActivity playbackActivity = (PlaybackActivity) getActivity();

        if (playbackActivity == null) {
            return false;
        }

        // Old api fix
        return playbackActivity.isInPipMode();
    }

    @Override
    public boolean containsMedia() {
        return mExoPlayerController.containsMedia();
    }

    @Override
    public float getSpeed() {
        return mExoPlayerController.getSpeed();
    }

    @Override
    public void setSpeed(float speed) {
        mExoPlayerController.setSpeed(speed);
        // NOTE: Real speed isn't changed immediately, so use supplied speed data
        setButtonState(R.id.action_video_speed, speed != 1.0f ? PlayerUI.BUTTON_ON : PlayerUI.BUTTON_OFF);
    }

    @Override
    public float getPitch() {
        return mExoPlayerController.getPitch();
    }

    @Override
    public void setPitch(float pitch) {
        mExoPlayerController.setPitch(pitch);
    }

    @Override
    public float getVolume() {
        return mExoPlayerController.getVolume();
    }

    @Override
    public void setVolume(float volume) {
        mExoPlayerController.setVolume(volume);
    }

    @Override
    public int getResizeMode() {
        return getResize();
    }

    @Override
    protected void onVideoSizeChanged(int width, int height) {
        if (width <= 0 || height <= 0 || getView() == null) return;
        super.onVideoSizeChanged(width,height);
        if (getActivity() instanceof PlaybackActivity && MobileUi.isHandheld(getContext())) {
            float ratio = (float) width / height;
            com.google.android.exoplayer2.Format format = mPlayer == null ? null : mPlayer.getVideoFormat();
            if (format != null && format.width > 0 && format.height > 0) {
                ratio = (float) format.width / format.height;
                if (format.pixelWidthHeightRatio > 0) ratio *= format.pixelWidthHeightRatio;
                if (format.rotationDegrees == 90 || format.rotationDegrees == 270) ratio = 1f / ratio;
            }
            ((PlaybackActivity)getActivity()).mobileRatio(ratio);
        }
    }

    @Override
    public void setResizeMode(int mode) {
        setResize(mode);
    }

    @Override
    public void setZoomPercents(int percents) {
        setZoom(percents);
    }

    @Override
    public void setAspectRatio(float ratio) {
        setAspect(ratio);
    }

    @Override
    public void setRotationAngle(int angle) {
        setRotation(angle);
    }

    @Override
    public void setVideoFlipEnabled(boolean enabled) {
        setFlipEnabled(enabled);
    }

    @Override
    public void setVideoGravity(int gravity) {
        setGravity(gravity);
    }

    // End Engine Events

    @Override
    public void onDestroy() {
        mMobileCurrentVideo = null;
        super.onDestroy();

        Log.d(TAG, "Destroying PlaybackFragment...");

        // Fix situations when engine didn't properly destroyed.
        // E.g. after closing dialogs.
        releasePlayer();

        if (mPlaybackPresenter.getView() == this) {
            mPlaybackPresenter.onViewDestroyed();
        }
    }

    @Override
    public Video getVideo() {
        if (mExoPlayerController == null) {
            return null;
        }

        Video selected = mExoPlayerController.getVideo();
        // The mobile player owns the current video's metadata while an
        // Android Auto/notification controller may still request it after
        // a long background pause. Never depend on a cleared weak reference.
        return selected != null ? selected : mMobileCurrentVideo;
    }

    @Override
    public void finish() {
        LeanbackActivity activity = getLeanbackActivity();

        if (activity != null) {
            activity.finish();
        }
    }

    /**
     * Force finish (PIP etc)
     */
    @Override
    public void finishReally() {
        LeanbackActivity activity = getLeanbackActivity();

        if (activity != null) {
            activity.finishReally();
        }
    }

    @Override
    public boolean isOverlayShown() {
        return isControlsOverlayVisible();
    }

    @Override
    public boolean isSuggestionsShown() {
        return isControlsOverlayVisible() && getPlayerRowIndex() != 0;
    }

    @Override
    public boolean isControlsShown() {
        return isControlsOverlayVisible() && getPlayerRowIndex() == 0;
    }

    @Override
    public void showControlsOverlay(boolean runAnimation) {
        super.showControlsOverlay(mIsUIAnimationsEnabled);

        // Do throttle. Called so many times. Rely on boxing because initial state is unknown.
        if (mIsControlsShownPreviously != null && mIsControlsShownPreviously) {
            return;
        }

        updatePlayerBackground();

        if (mPlayerGlue != null) {
            mPlayerGlue.setControlsVisibility(true);
        }

        if (mPlaybackPresenter != null) {
            mPlaybackPresenter.onControlsShown(true);
        }

        mIsControlsShownPreviously = true;
    }

    @Override
    public void hideControlsOverlay(boolean runAnimation) {
        super.hideControlsOverlay(mIsUIAnimationsEnabled);

        // Do throttle. Called so many times. Rely on boxing because initial state is unknown.
        if (mIsControlsShownPreviously != null && !mIsControlsShownPreviously) {
            return;
        }

        if (mPlayerGlue != null) {
            mPlayerGlue.setControlsVisibility(false);
        }

        if (mPlaybackPresenter != null) {
            mPlaybackPresenter.onControlsShown(false);
        }

        mIsControlsShownPreviously = false;
    }

    /**
     * Show controls or suggestions: depending what has been shown last.
     */
    @Override
    public void showOverlay(boolean show) {
        if (forbidShowOverlay(show)) return;
        if (MobileUi.isHandheld(getContext())) {
            if (getActivity() instanceof PlaybackActivity) {
                ((PlaybackActivity) getActivity()).onMobileControlsRequested(show);
            }
            if (getView() != null) {
                View tvDock = getView().findViewById(R.id.playback_controls_dock);
                if (tvDock != null) tvDock.setVisibility(View.GONE);
            }
            return;
        }
        if (show) showControlsOverlay(true);
        else hideControlsOverlay(true);
    }

    @Override
    public void showSuggestions(boolean show) {
        if (forbidShowOverlay(show)) {
            return;
        }

        showOverlay(show);

        if (show && !isSuggestionsShown() && !isSuggestionsEmpty()) {
            setPlayerRowIndex(1);
        }
    }

    /**
     * The same as {@link #showOverlay(boolean)} but scrolls from suggestions to controls if needed.
     */
    @Override
    public void showControls(boolean show) {
        if (forbidShowOverlay(show)) {
            return;
        }

        showOverlay(show);

        setPlayerRowIndex(0);
    }

    @Override
    public int getButtonState(int buttonId) {
        if (mPlayerGlue == null) {
            return -1;
        }

        return mPlayerGlue.getButtonState(buttonId);
    }

    @Override
    public void setButtonState(int buttonId, int buttonState) {
        if (mPlayerGlue != null) {
            mPlayerGlue.setButtonState(buttonId, buttonState);
        }
    }

    @Override
    public void setChannelIcon(String iconUrl) {
        if (mPlayerGlue != null) {
            mPlayerGlue.setChannelIcon(iconUrl);
        }
    }

    @Override
    public void setSeekPreviewTitle(String title) {
        if (mPlayerGlue != null) {
            mPlayerGlue.setSeekPreviewTitle(title); // seeking ui
            // NOTE: setBody re-renders ui on change
            //mPlayerGlue.setBody(title); // full ui
        }
    }

    @Override
    public void setNextTitle(Video nextVideo) {
        if (mPlayerGlue != null) {
            mPlayerGlue.setNextTitle(createNextTitle(nextVideo));
        }
    }

    @Override
    public void showDebugInfo(boolean show) {
        createDebugManager();
        if (mDebugInfoManager != null) {
            mDebugInfoManager.show(show);
        }
    }

    @Override
    public void showSubtitles(boolean show) {
        createSubtitleManager();
        if (mSubtitleManager != null) {
            mSubtitleManager.show(show);
        }
    }

    public boolean isDebugInfoShown() {
        createDebugManager();
        return mDebugInfoManager != null && mDebugInfoManager.isShown();
    }

    @Override
    public void updateSuggestions(VideoGroup group) {
        if (MobileUi.isHandheld(getContext()) && group != null && group.isChapters()) {
            mMobileChapters = new java.util.ArrayList<>(group.getVideos());
            if (getActivity() instanceof PlaybackActivity) {
                ((PlaybackActivity) getActivity()).onMobileChaptersChanged(mMobileChapters);
            }
        }
        reportMobileSuggestions();
        if (mRowsAdapter == null) {
            Log.e(TAG, "Related videos row not initialized yet.");
            return;
        }

        if (group == null || group.isEmpty()) {
            Log.e(TAG, "Suggestions row is empty!");
            return;
        }

        if (group.getAction() == VideoGroup.ACTION_SYNC) {
            VideoGroupObjectAdapter adapter = mVideoGroupAdapters.get(group.getId());
            if (adapter != null) {
                adapter.sync(group);
            }
            return;
        } else if (group.getAction() == VideoGroup.ACTION_REPLACE) {
            VideoGroupObjectAdapter adapter = mVideoGroupAdapters.get(group.getId());
            if (adapter != null) {
                adapter.clear();
                adapter.add(group);
                return;
            }
        }

        VideoGroupObjectAdapter existingAdapter = GridFragmentHelper.findRelatedAdapter(mVideoGroupAdapters, group, this::freeze);

        if (existingAdapter == null) {
            HeaderItem rowHeader = new HeaderItem(group.getTitle());
            int videoGroupId = group.getId(); // Create unique int from category.

            VideoGroupObjectAdapter videoGroupAdapter = new VideoGroupObjectAdapter(group, group.isShorts() ? mShortsPresenter : mCardPresenter);

            mVideoGroupAdapters.put(videoGroupId, videoGroupAdapter);

            ListRow row = new ListRow(rowHeader, videoGroupAdapter);

            int newPosition = group.getPosition() + SUGGESTIONS_START_INDEX;
            if (group.getPosition() == -1 || newPosition > mRowsAdapter.size()) {
                mRowsAdapter.add(row);
            } else {
                mRowsAdapter.add(newPosition, row);
            }
        } else {
            Log.d(TAG, "Continue row %s %s", group.getTitle(), System.currentTimeMillis());

            freeze(true);

            existingAdapter.add(group); // continue

            freeze(false);
        }
    }

    @Override
    public void removeSuggestions(VideoGroup group) {
        reportMobileSuggestions();
        if (group == null) {
            return;
        }

        VideoGroupObjectAdapter adapter = mVideoGroupAdapters.get(group.getId());

        if (adapter != null) {
            adapter.remove(group);

            if (adapter.isEmpty()) {
                int position = getSuggestionsIndex(group);
                if (position != -1) {
                    mVideoGroupAdapters.remove(group.getId());
                    mRowsAdapter.removeItems(position + SUGGESTIONS_START_INDEX, 1);
                }
            }
        }
    }

    @Override
    public int getSuggestionsIndex(VideoGroup group) {
        if (mRowsAdapter == null) {
            Log.e(TAG, "Related videos row not initialized yet.");
            return -1;
        }

        VideoGroupObjectAdapter existingAdapter = mVideoGroupAdapters.get(group.getId());

        int index = getRowAdapterIndex(existingAdapter);

        return index != -1 ? index - SUGGESTIONS_START_INDEX : -1;
    }

    private int getRowAdapterIndex(VideoGroupObjectAdapter adapter) {
        int index = -1;

        for (int i = 0; i < mRowsAdapter.size(); i++) {
            Object row = mRowsAdapter.get(i);

            if (row instanceof ListRow) {
                ObjectAdapter current = ((ListRow) row).getAdapter();

                if (current == adapter) {
                    index = mRowsAdapter.indexOf(row);
                    break;
                }
            }
        }

        return index;
    }

    @Override
    public VideoGroup getSuggestionsByIndex(int rowIndex) {
        if (getVideo() == null || !getVideo().hasVideo()) {
            return null;
        }

        // NOTE: skip first row. It's PlaybackControlsRow
        int realIndex = rowIndex + SUGGESTIONS_START_INDEX;
        Object row = mRowsAdapter != null && mRowsAdapter.size() > realIndex ? mRowsAdapter.get(realIndex) : null;

        VideoGroup result = null;

        if (row instanceof ListRow) {
            VideoGroupObjectAdapter adapter = (VideoGroupObjectAdapter) ((ListRow) row).getAdapter();
            result = VideoGroup.from(adapter.getAll());
        }

        return result;
    }

    @Override
    public void focusSuggestedItem(int index) {
        if (mRowsSupportFragment != null) {
            ViewHolder vh = mRowsSupportFragment.getRowViewHolder(SUGGESTIONS_START_INDEX);
            // Skip PlaybackRowPresenter.ViewHolder
            if (vh instanceof ListRowPresenter.ViewHolder) {
                ((ListRowPresenter.ViewHolder) vh).getGridView().setSelectedPosition(index);
            }
        }
    }

    @Override
    public void focusSuggestedItem(Video video) {
        if (mPendingFocus != null || video == null || video.getGroup() == null) {
            return;
        }

        mPendingFocus = video;

        focusPendingSuggestedItem(null);
    }

    private void focusPendingSuggestedItem(ViewHolder holder) {
        if (mPendingFocus == null || mPendingFocus.getGroup() == null || mRowsSupportFragment == null) {
            return;
        }

        VideoGroupObjectAdapter existingAdapter = mVideoGroupAdapters.get(mPendingFocus.getGroup().getId());

        if (existingAdapter == null) {
            mPendingFocus = null; // probably a leftover from the previous player instance
            return;
        }

        ViewHolder rowViewHolder;

        if (holder != null && holder.getRow() instanceof ListRow && ((ListRow) holder.getRow()).getAdapter() == existingAdapter) {
            rowViewHolder = holder;
        } else {
            int rowIndex = getRowAdapterIndex(existingAdapter);
            rowViewHolder = mRowsSupportFragment.getRowViewHolder(rowIndex);
        }

        // Skip PlaybackRowPresenter.ViewHolder
        if (rowViewHolder instanceof ListRowPresenter.ViewHolder) {
            int index = existingAdapter.indexOf(mPendingFocus);
            ((ListRowPresenter.ViewHolder) rowViewHolder).getGridView().setSelectedPosition(index);
            mPendingFocus = null;
        }
    }

    @Override
    public void resetSuggestedPosition() {
        setPlayerRowIndex(0);
    }

    @Override
    public void clearSuggestions() {
        if (mRowsAdapter != null && mRowsAdapter.size() > 1) {
            mRowsAdapter.removeItems(SUGGESTIONS_START_INDEX, mRowsAdapter.size() - 1);
        }

        mVideoGroupAdapters.clear();
        mPendingFocus = null;
    }

    @Override
    public boolean isSuggestionsEmpty() {
        // Ignore first row. It's player controls row.
        return mRowsAdapter == null || mRowsAdapter.size() <= SUGGESTIONS_START_INDEX;
    }

    /**
     * Disable scrolling on partially updated rows. This prevent controls from misbehaving.
     */
    private void freeze(boolean freeze) {
        // Disable scrolling on partially updated rows. This prevent controls from misbehaving.
        if (mRowPresenter != null && mRowsSupportFragment != null) {
            ViewHolder vh = mRowsSupportFragment.getRowViewHolder(mRowsSupportFragment.getSelectedPosition());
            // Skip PlaybackRowPresenter.ViewHolder
            if (vh instanceof ListRowPresenter.ViewHolder) {
                mRowPresenter.freeze(vh, freeze);
            }
        }
    }

    /* End PlayerController */

    private LeanbackActivity getLeanbackActivity() {
        return (LeanbackActivity) getActivity();
    }

    /**
     * Simply recreates exoplayer objects (silently) if prev track (current from this perspective) isn't empty<br/>
     * Fixes video artifacts when switching to the next video.<br/>
     * Also could help with memory leaks(??)<br/>
     * Without this also you'll have problems with track quality switching(??).
     */
    @Override
    public void resetPlayerState() {
        mExoPlayerController.resetPlayerState();
        // Hide last frame of the previous video
        showBackgroundColor(R.color.player_background);
        setChatReceiver(null);
        setSeekBarSegments(null);
        setSeekPreviewTitle(null);
    }

    @Override
    public boolean isEmbed() {
        return false;
    }

    /**
     * PIP mode fix
     */
    private void showHideWidgets(boolean show) {
        View root = getView();

        if (root != null) {
            View overlay = root.findViewById(R.id.player_overlay_wrapper);

            if (overlay != null) {
                overlay.setVisibility(show ? View.VISIBLE : View.GONE);
            }

            View liveChat = root.findViewById(R.id.live_chat_wrapper);

            if (liveChat != null) {
                liveChat.setVisibility(show ? View.VISIBLE : View.GONE);
            }
        }
    }

    /**
     * UI couldn't be properly displayed in PIP mode<br/>
     * Also UI may auto hide if user holds seek (< or > buttons).
     */
    private boolean forbidShowOverlay(boolean show) {
        boolean showUiInPip = show && isInPIPMode();
        boolean hideUiSeeking = !show && mPlayerGlue != null && mPlayerGlue.isSeeking();
        return showUiInPip || hideUiSeeking;
    }

    private MainUIData getMainUIData() {
        return MainUIData.instance(getContext());
    }

    private PlayerData getPlayerData() {
        return PlayerData.instance(getContext());
    }

    private PlayerTweaksData getPlayerTweaksData() {
        return PlayerTweaksData.instance(getContext());
    }
}
