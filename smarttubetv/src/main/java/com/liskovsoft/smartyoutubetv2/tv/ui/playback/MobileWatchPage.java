package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileProfile;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.leanback.widget.ObjectAdapter;

import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileAppearance;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileSystemBars;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileVideoFeed;

/**
 * Mobile watch layout. The ORIGINAL PlaybackFragment controls are the only
 * player transport. No second overlay, buttons, progress bar or timer.
 */
final class MobileWatchPage {
    private final PlaybackActivity activity;
    private final PlaybackFragment player;
    private final FrameLayout screen;
    private final FrameLayout videoFrame;
    private final FrameLayout below;
    private final TextView title, metadata, author, avatar;
    private final MobileVideoFeed feed;
    private final LinearLayout chapterSection;
    private final LinearLayout chapterList;
    private final MobileTouchPlayerControls touchControls;
    private boolean isShortVideo;
    private boolean inPip;
    private TextView subscribe, commentsHint;
    private LinearLayout commentsCard;
    private android.widget.ImageButton like, dislike;
    private boolean busy;
    private long checkingSince;
    private int lastState = -1;
    private final io.reactivex.disposables.CompositeDisposable pending =
            new io.reactivex.disposables.CompositeDisposable();

    MobileWatchPage(PlaybackActivity activity, PlaybackFragment player) {
        this.activity = activity;
        this.player = player;
        screen = activity.findViewById(R.id.mobile_watch_root);
        videoFrame = activity.findViewById(R.id.mobile_player_frame);
        below = activity.findViewById(R.id.mobile_watch_below);
        if (screen == null || videoFrame == null || below == null)
            throw new IllegalStateException("Missing mobile watch containers");
        // The moving player must be allowed to cross the original 16:9 row
        // while it shrinks toward the bottom-right floating-window position.
        screen.setBackgroundColor(MobileAppearance.background(activity));
        below.setBackgroundColor(MobileAppearance.background(activity));
        screen.setClipChildren(false);
        screen.setClipToPadding(false);
        videoFrame.setClipChildren(false);
        videoFrame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (l != ol || t != ot || r != or || b != ob) activity.onMobileViewportLayout();
        });

        // A single phone-only control surface delegates to the ORIGINAL
        // playback engine; the oversized TV transport is hidden on mobile.
        touchControls = new MobileTouchPlayerControls(activity, player, videoFrame);
        touchControls.setSponsorSegments(player.getMobileSponsorSegments());
        touchControls.setChapters(player.getMobileChapters());
        LinearLayout description = new LinearLayout(activity);
        description.setOrientation(LinearLayout.VERTICAL);
        description.setPadding(dp(14), dp(12), dp(14), dp(8));
        below.addView(description, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        title = new TextView(activity);
        title.setTextColor(MobileAppearance.ink(activity));
        title.setTextSize(18);
        title.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setText("Loading video...");
        title.setOnClickListener(v -> {
            title.setMaxLines(title.getMaxLines() <= 2 ? 8 : 2);
        });
        description.addView(title);

        metadata = new TextView(activity);
        metadata.setTextColor(MobileAppearance.muted(activity));
        metadata.setTextSize(13);
        metadata.setMaxLines(2);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(6);
        LinearLayout info = new LinearLayout(activity);
        info.setGravity(Gravity.CENTER_VERTICAL);
        description.addView(info, metaParams);

        LinearLayout channelRow = new LinearLayout(activity);
        channelRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams channelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        channelParams.topMargin = dp(8);
        description.addView(channelRow, channelParams);

        avatar = new TextView(activity);
        avatar.setText("S");
        avatar.setTextColor(Color.WHITE);
        avatar.setTextSize(18);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(rounded(0xFF385C7D, 30));
        channelRow.addView(avatar, new LinearLayout.LayoutParams(dp(34), dp(34)));

        author = new TextView(activity);
        author.setTextColor(MobileAppearance.ink(activity));
        author.setTextSize(13);
        author.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        author.setMaxLines(1);
        author.setEllipsize(TextUtils.TruncateAt.END);
        author.setMaxWidth(dp(154));
        author.setPadding(0,0,dp(8),0);
        info.addView(author);
        info.addView(metadata,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
        avatar.setOnClickListener(v -> player.mobileAction(R.id.action_channel));
        author.setOnClickListener(v -> player.mobileAction(R.id.action_channel));

        subscribe = pill("Subscribe", MobileAppearance.ink(activity), MobileAppearance.background(activity));
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(dp(94),dp(34));
        subParams.setMarginStart(dp(7));
        subscribe.setTextSize(13);
        channelRow.addView(subscribe, subParams);
        subscribe.setOnClickListener(v -> accountAction(R.id.action_subscribe));

        HorizontalScrollView actionsScroll = new HorizontalScrollView(activity);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, 0, dp(8), 0);
        actionsScroll.addView(actions);
        like = addPill(actions, "Like", () -> accountAction(R.id.action_thumbs_up));
        dislike = addPill(actions, "Dislike", () -> accountAction(R.id.action_thumbs_down));
        addPill(actions, "Share", () -> {
            Video video = player.getVideo();
            if (video != null) com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileShare.show(
                    activity,video.videoId,video.isLive ? -1 : player.getPositionMs());
        });
        addPill(actions, "Save", () -> {
            Video current = player.getVideo();
            if (current == null || current.videoId == null || current.incognito) {
                android.widget.Toast.makeText(activity, "Saving is unavailable for this video",
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            boolean saved = MobileProfile.saved(activity, current);
            String phoneAction = saved ? "Remove from this phone" : "Save on this phone";
            String[] options = "local".equals(MobileProfile.key()) ? new String[]{phoneAction} :
                    new String[]{phoneAction, "Add to a YouTube playlist"};
            new android.app.AlertDialog.Builder(activity).setTitle("Save video")
                    .setItems(options, (dialog,index) -> {
                        if (index == 1) player.mobileAction(R.id.action_playlist_add);
                        else {
                            MobileProfile.change(activity, "saved", current, !saved);
                            android.widget.Toast.makeText(activity, saved ? "Removed" : "Saved on this phone",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }).show();
        });
        addPill(actions, "More", touchControls::openSettings);
        actionsScroll.setFillViewport(true);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        channelRow.addView(actionsScroll, new LinearLayout.LayoutParams(0, dp(48),1f));

        commentsCard = new LinearLayout(activity);
        commentsCard.setOrientation(LinearLayout.VERTICAL);
        commentsCard.setPadding(dp(12),dp(9),dp(12),dp(9));
        commentsCard.setBackground(rounded(MobileAppearance.surface(activity), 16));
        LinearLayout.LayoutParams commentsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(76));
        commentsParams.topMargin = dp(4);
        description.addView(commentsCard,commentsParams);
        TextView commentsHeading = new TextView(activity);
        commentsHeading.setText("Comments    ›");
        commentsHeading.setTextSize(16);
        commentsHeading.setTextColor(MobileAppearance.ink(activity));
        commentsHeading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        commentsCard.addView(commentsHeading);
        commentsHint = new TextView(activity);
        commentsHint.setText("View comments for this video");
        commentsHint.setTextSize(13);
        commentsHint.setTextColor(MobileAppearance.muted(activity));
        commentsHint.setBackground(rounded(MobileAppearance.background(activity),14));
        commentsHint.setPadding(dp(12),dp(4),dp(12),dp(4));
        commentsHeading.setPadding(0,0,0,dp(5));
        commentsCard.addView(commentsHint);
        commentsCard.setContentDescription("Open video comments");
        commentsCard.setOnClickListener(v -> player.openMobileComments());
        commentsCard.setEnabled(false);
        commentsHint.setText("Checking comments…");

        // Chapters live in the player settings/seek timeline; the watch content
        // below the video prioritises RELATED VIDEOS rather than sub-sections.
        // Keep the section container for the chapter model but do not display it.
        chapterSection = new LinearLayout(activity);
        chapterSection.setOrientation(LinearLayout.VERTICAL);
        chapterSection.setVisibility(View.GONE);
        description.addView(chapterSection, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView chapterHeading = new TextView(activity);
        chapterHeading.setText("Chapters");
        chapterHeading.setTextSize(17);
        chapterHeading.setTextColor(MobileAppearance.ink(activity));
        chapterHeading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        chapterHeading.setPadding(0,dp(14),0,dp(9));
        chapterSection.addView(chapterHeading);
        HorizontalScrollView chapterScroll = new HorizontalScrollView(activity);
        chapterScroll.setHorizontalScrollBarEnabled(false);
        chapterList = new LinearLayout(activity);
        chapterList.setGravity(Gravity.CENTER_VERTICAL);
        chapterScroll.addView(chapterList);
        chapterSection.addView(chapterScroll);

        feed = new MobileVideoFeed(activity, player::openMobileSuggestion, false);
        feed.setOnVideoVisible(player::onMobileSuggestionVisible);
        feed.setOnRefresh(player::refreshMobileSuggestions);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        listParams.setMargins(-dp(14),dp(12),-dp(14),0);
        description.setClipToPadding(false);
        description.addView(feed.getView(), listParams);

        // Recalculate 16:9 height and native controls on every genuine
        // window-width change (foldables, freeform/split-screen, rotation).
        screen.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if ((r - l) != (orr - ol)) {
                screen.post(() -> {
                    applyLayout();
                    player.onMobileWindowResized();
                });
            }
        });
        // Android's onConfigurationChanged runs before fullscreen's actual
        // player rectangle is measured. The video must bind only after this
        // newly sized rectangle has appeared, rather than accepting the
        // previous portrait surface as already recovered.
        videoFrame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            int width = r - l;
            int height = b - t;
            if (width > 0 && height > 0 && (width != orr - ol || height != ob - ot)) updateScale();
            if (width > 0 && height > 0 &&
                    (width != orr - ol || height != ob - ot))
                videoFrame.post(() -> activity.onMobileVideoFrameLaidOut(
                        videoFrame.getWidth(), videoFrame.getHeight()));
        });
        videoFrame.post(this::applyLayout);
        onVideoChanged(player.getVideo());
        setChapters(player.getMobileChapters());
    }

    private int dp(float value) { return MobileUi.dp(activity, value); }
    private GradientDrawable rounded(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }
    private TextView pill(String label, int bg, int ink) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextColor(ink);
        view.setTextSize(13);
        view.setGravity(Gravity.CENTER);
        view.setBackground(rounded(bg, 22));
        view.setContentDescription(label);
        return view;
    }
    private android.widget.ImageButton addPill(LinearLayout row, String text, Runnable callback) {
        android.widget.ImageButton pill = new android.widget.ImageButton(activity);
        pill.setContentDescription(text);
        pill.setImageResource("Share".equals(text) ? R.drawable.soky_share :
                "Save".equals(text) ? R.drawable.soky_save :
                "More".equals(text) ? R.drawable.mobile_ic_more : R.drawable.soky_like);
        if ("Dislike".equals(text)) pill.setRotation(180f);
        pill.setBackground(MobileAppearance.ripple(activity, Color.TRANSPARENT, 22));
        pill.setColorFilter(MobileAppearance.ink(activity));
        pill.setPadding(dp(9),dp(9),dp(9),dp(9));
        row.addView(pill,new LinearLayout.LayoutParams(dp(44),dp(48)));
        pill.setOnClickListener(v -> callback.run());
        return pill;
    }
    private void message(String text) {
        android.widget.Toast.makeText(activity,text,android.widget.Toast.LENGTH_SHORT).show();
    }

    void refreshActions() {
        Video v = player.getVideo();
        if (v == null || like == null) return;
        boolean timeout = android.os.SystemClock.elapsedRealtime()-checkingSince > 12000;
        int state = (v.mobileLiked ? 1 : 0) | (v.mobileDisliked ? 2 : 0) |
                (v.isSubscribed ? 4 : 0) | (v.mobileMetadataReady ? 8 : 0) |
                (v.mobileCommentsAvailable ? 16 : 0) | (busy ? 32 : 0) | (timeout ? 64 : 0);
        if (lastState == state) return;
        lastState = state;
        subscribe.setText(v.isSubscribed ? "Subscribed" : "Subscribe");
        subscribe.setTextSize(v.isSubscribed ? 12 : 13);
        subscribe.setSelected(v.isSubscribed);
        like.setSelected(v.mobileLiked);
        dislike.setSelected(v.mobileDisliked);
        like.setColorFilter(v.mobileLiked ? MobileAppearance.accent(activity) : MobileAppearance.ink(activity));
        dislike.setColorFilter(v.mobileDisliked ? MobileAppearance.accent(activity) : MobileAppearance.ink(activity));
        for (View button : new View[]{subscribe,like,dislike}) {
            button.setEnabled(!busy);
            button.setAlpha(busy ? .45f : 1f);
        }
        boolean enabled = v.mobileMetadataReady && v.mobileCommentsAvailable;
        commentsCard.setEnabled(enabled);
        commentsCard.setAlpha(enabled ? 1f : .72f);
        commentsHint.setText(enabled ? "Read or write a comment" :
                v.mobileMetadataReady || timeout ? "Comments unavailable for this video" : "Checking comments…");
        commentsCard.setContentDescription(commentsHint.getText());
    }

    private void accountAction(int action) {
        Video video = player.getVideo();
        if (busy || video == null) return;
        com.liskovsoft.mediaserviceinterfaces.ServiceManager manager =
                com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance();
        if (!manager.getSignInService().isSigned()) {
            new android.app.AlertDialog.Builder(activity).setTitle("Sign in to YouTube")
                    .setMessage("Link an account to subscribe or rate videos.")
                    .setPositiveButton("Sign in",(d,i) -> com.liskovsoft.smartyoutubetv2.common.app.presenters
                            .YTSignInPresenter.instance(activity).start())
                    .setNegativeButton("Cancel",null).show();
            return;
        }
        if (!video.mobileMetadataReady) { message("Video details are still loading. Try again shortly."); return; }
        boolean sub = action == R.id.action_subscribe, up = action == R.id.action_thumbs_up;
        boolean enable = !(sub ? video.isSubscribed : up ? video.mobileLiked : video.mobileDisliked);
        if (sub && TextUtils.isEmpty(video.channelId)) { message("Channel unavailable"); return; }
        com.liskovsoft.mediaserviceinterfaces.MediaItemService api = manager.getMediaItemService();
        com.liskovsoft.mediaserviceinterfaces.data.MediaItem item =
                video.mediaItem != null ? video.mediaItem : video.toMediaItem();
        String profile = com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileProfile.key();
        busy = true;
        refreshActions();
        io.reactivex.Observable<Void> request = io.reactivex.Observable.defer(() ->
                sub ? (enable ? api.subscribeObserve(item) : api.unsubscribeObserve(item)) :
                up ? (enable ? api.setLikeObserve(item) : api.removeLikeObserve(item)) :
                        (enable ? api.setDislikeObserve(item) : api.removeDislikeObserve(item)));
        pending.add(request.subscribeOn(io.reactivex.schedulers.Schedulers.io())
                .timeout(15,java.util.concurrent.TimeUnit.SECONDS).ignoreElements()
                .subscribe(() -> activity.runOnUiThread(() -> {
                    busy = false;
                    if (player.getVideo() == video && profile.equals(
                            com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileProfile.key())) {
                        if (sub) video.isSubscribed = enable;
                        else {
                            video.mobileLiked = enable && up;
                            video.mobileDisliked = enable && !up;
                        }
                        message(sub ? (enable ? "Subscribed" : "Unsubscribed") :
                                enable ? (up ? "Liked" : "Disliked") : "Rating removed");
                    }
                    refreshActions();
                }), error -> activity.runOnUiThread(() -> {
                    busy = false;
                    refreshActions();
                    message("Could not confirm the change. Check your connection and account.");
                })));
    }

    void onVideoChanged(Video video) {
        checkingSince = android.os.SystemClock.elapsedRealtime();
        lastState = -1;
        refreshActions();
        if (video == null) return;
        title.setText(video.getTitleFull() != null ? video.getTitleFull() : video.getTitle());
        CharSequence second = video.getSecondTitleFull();
        metadata.setText(second == null ? "" : second);
        String name = video.getAuthor();
        author.setText(!TextUtils.isEmpty(name) ? name : "Channel");
        avatar.setText(TextUtils.isEmpty(name) ? "S" : name.substring(0,name.offsetByCodePoints(0,1)));
        if (!TextUtils.isEmpty(name) && second != null && second.toString().startsWith(name))
            metadata.setText(second.toString().substring(name.length()).replaceFirst("^[ ·•|]+",""));
        boolean wasShort = isShortVideo;
        isShortVideo = video.isShorts;
        if (!TextUtils.equals(sourceId, video.videoId)) {
            sourceId = video.videoId;
            sourceRatio = 0;
            if (expanded && !inPip) videoFrame.postDelayed(this::readFormat, 1200);
        }
        if (wasShort != isShortVideo) videoFrame.post(this::applyLayout);
        // Reinitialise storyboard thumbnails and chapter titles for new video.
        touchControls.onVideoChanged(video);

        feed.setExcludedVideoId(video.videoId);
        touchControls.setVisible(true);
    }
    void setChapters(java.util.List<Video> chapters) {
        touchControls.setChapters(chapters);
        chapterList.removeAllViews();
        if (chapters == null || chapters.isEmpty()) {
            chapterSection.setVisibility(View.GONE);
            return;
        }
        chapterSection.setVisibility(View.GONE);
        for (Video chapter : chapters) {
            if (chapter == null || chapter.startTimeMs < 0) continue;
            String name = chapter.getTitleFull() != null ?
                    chapter.getTitleFull() : "Chapter";
            String timecode = formatChapterTime(chapter.startTimeMs);
            TextView chip = pill(timecode + "  " + name,MobileAppearance.surface(activity),MobileAppearance.ink(activity));
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(15),0,dp(15),0);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    dp(178),dp(47));
            params.setMarginEnd(dp(9));
            chapterList.addView(chip,params);
            chip.setOnClickListener(v -> player.setPositionMs(chapter.startTimeMs));
        }
    }

    private String formatChapterTime(long millis) {
        long secs = Math.max(0L,millis / 1000L);
        if (secs >= 3600L) return String.format(java.util.Locale.US,
                "%d:%02d:%02d",secs/3600L,secs/60L%60L,secs%60L);
        return String.format(java.util.Locale.US,
                "%d:%02d",secs/60L,secs%60L);
    }

    void setSponsorSegments(java.util.List<com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.SeekBarSegment> segments) {
        touchControls.setSponsorSegments(segments);
    }

    void onSuggestions(ObjectAdapter rows) {
        feed.scheduleRows(rows);
    }
    void setPipMode(boolean pip) {
        inPip = pip;
        if (pip && player.getView() != null) player.setResizeMode(com.google.android.exoplayer2.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
        else if (!pip && expanded) requestDirection();
        touchControls.setVisible(false);
        if (pip) touchControls.finishPipHandoff();
        else {
            // The system has already animated PiP -> fullscreen. Running the
            // earlier 260ms bounce on the TextureView subtree can leave a
            // stale GPU buffer until a user touches the video or opens Recents.
            touchControls.clearTransitionTransformImmediately();
        }
        applyLayout();
    }

    void onFullscreenConfigurationChanged() {
        touchControls.clearTransitionTransformImmediately();
        applyLayout();
    }

    void onPlayerWindowFocusRestored() {
        if (inPip) return;
        touchControls.clearTransitionTransformImmediately();
        videoFrame.postInvalidateOnAnimation();
    }

    void applyLayout() {
        if (videoFrame.getParent() == null) return;
        boolean landscape = activity.getResources().getConfiguration().orientation ==
                Configuration.ORIENTATION_LANDSCAPE;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) videoFrame.getLayoutParams();
        if (inPip) {
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            below.setVisibility(View.GONE);
            videoFrame.setLayoutParams(params);
            return;
        }
        // Change system bar state ONLY on a real portrait/fullscreen mode
        // transition. Doing this inside every layout previously reconfigured
        // the Android window repeatedly as the player resized, which can
        // orphan an otherwise valid GPU video layer until window refocus.
        activity.updateMobilePlayerWindowMode(landscape);
        if (landscape || expanded) {
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            below.setVisibility(View.GONE);
        } else {
            // The phone window retains its real status/cutout safe area in
            // portrait; video in landscape may extend into the screen edges.
            int width = screen.getWidth() > 0 ? screen.getWidth()
                    : activity.getResources().getDisplayMetrics().widthPixels;
            // Shorts are portrait videos: give them a tall portrait player,
            // instead of shrinking them inside the 16:9 movie letterbox.
            int availableHeight = screen.getHeight() > 0 ? screen.getHeight() :
                    activity.getResources().getDisplayMetrics().heightPixels;
            float density = Math.max(0.1f,
                    activity.getResources().getDisplayMetrics().density);
            params.height = Math.round(MobileUi.mobileVideoHeightDp(
                    width / density, availableHeight / density, isShortVideo) * density);
            FrameLayout.LayoutParams body = (FrameLayout.LayoutParams) below.getLayoutParams();
            body.topMargin = params.height;
            below.setLayoutParams(body);
            below.setVisibility(View.VISIBLE);
            // No legacy TV-style fullscreen flags are reapplied in portrait.
        }
        videoFrame.setLayoutParams(params);
        touchControls.setFullscreenState(landscape || expanded);
        videoFrame.post(this::updateScale);
    }

    boolean expanded;
    private float sourceRatio;
    private String sourceId;

    private int setting(String key) {
        return activity.getSharedPreferences("mobile_navigation",0).getInt(key,0);
    }

    private void readFormat() {
        if (inPip || activity.isFinishing() || player.getView() == null || sourceRatio > 0) return;
        com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem f = player.getVideoFormat();
        if (f != null && f.getWidth() > 0 && f.getHeight() > 0 &&
                f.getWidth() < 10000 && f.getHeight() < 10000)
            sourceChanged((float)f.getWidth()/f.getHeight());
    }

    void sourceChanged(float ratio) {
        if (!(ratio > 0) || activity.isFinishing()) return;
        sourceRatio = ratio;
        if (expanded && !inPip) requestDirection();
        updateScale();
    }

    private void requestDirection() {
        boolean portrait = MobileDisplay.portrait(setting("direction"),sourceRatio,isShortVideo);
        int target = portrait ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        if (activity.getRequestedOrientation() != target) activity.setRequestedOrientation(target);
    }

    private void updateScale() {
        if (inPip || player.getView() == null || activity.isFinishing()) return;
        boolean full = expanded || activity.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean crop = full && MobileDisplay.crop(setting("framing"),sourceRatio,videoFrame.getWidth(),videoFrame.getHeight());
        player.setResizeMode(crop ? com.google.android.exoplayer2.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                : com.google.android.exoplayer2.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT);
    }

    void enterFullscreen() {
        touchControls.clearTransitionTransformImmediately();
        expanded = true;
        readFormat();
        requestDirection();
        applyLayout();
    }

    void toggleFullscreen() {
        if (!expanded && activity.getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE) {
            enterFullscreen();
            return;
        }
        expanded = false;
        touchControls.clearTransitionTransformImmediately();
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        applyLayout();
    }

    // All player-control lifecycle operations belong to the native fragment.
    void resume() { touchControls.resume(); }
    void stop() { touchControls.pause(); }
    void release() { pending.dispose(); touchControls.release(); }
    void setControlsShown(boolean visible) { touchControls.setVisible(visible); }
}
