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
    private MobileDock dock;
    private boolean docked;
    private final FrameLayout videoFrame;
    private final FrameLayout below;
    private final TextView title, metadata, author;
    private final MobileVideoFeed feed;
    private final LinearLayout chapterSection;
    private final LinearLayout chapterList;
    private final MobileTouchPlayerControls touchControls;
    private boolean isShortVideo;
    private boolean inPip;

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
        title.setTextSize(20);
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
        metadata.setTextSize(12);
        metadata.setMaxLines(2);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(6);
        description.addView(metadata, metaParams);

        LinearLayout channelRow = new LinearLayout(activity);
        channelRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams channelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        channelParams.topMargin = dp(8);
        description.addView(channelRow, channelParams);

        TextView avatar = new TextView(activity);
        avatar.setText("S");
        avatar.setTextColor(Color.WHITE);
        avatar.setTextSize(18);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(rounded(0xFF385C7D, 30));
        channelRow.addView(avatar, new LinearLayout.LayoutParams(dp(40), dp(40)));

        author = new TextView(activity);
        author.setTextColor(MobileAppearance.ink(activity));
        author.setTextSize(15);
        author.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        author.setMaxLines(1);
        author.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams authorParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        authorParams.setMargins(dp(10), 0, dp(6), 0);
        channelRow.addView(author, authorParams);
        avatar.setOnClickListener(v -> player.mobileAction(R.id.action_channel));
        author.setOnClickListener(v -> player.mobileAction(R.id.action_channel));

        TextView subscribe = pill("Subscribe", MobileAppearance.BRAND, Color.WHITE);
        channelRow.addView(subscribe, new LinearLayout.LayoutParams(dp(105), dp(39)));
        subscribe.setOnClickListener(v -> player.mobileAction(R.id.action_subscribe));

        HorizontalScrollView actionsScroll = new HorizontalScrollView(activity);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, 0, dp(8), 0);
        actionsScroll.addView(actions);
        addPill(actions, "Like", () -> player.mobileAction(R.id.action_thumbs_up));
        addPill(actions, "Dislike", () -> player.mobileAction(R.id.action_thumbs_down));
        addPill(actions, "Share", () -> player.mobileAction(R.id.action_share));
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
        addPill(actions, "Captions", () -> player.mobileAction(R.id.lb_control_closed_captioning));
        addPill(actions, "Comments", player::openMobileComments);
        addPill(actions, "Settings", touchControls::openSettings);
        addPill(actions, "PiP", () -> activity.enterMobilePip(false));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
        actionParams.topMargin = dp(8);
        description.addView(actionsScroll, actionParams);

        // Like the YouTube phone watch page: comments are in the content
        // column, not hidden in the TV player-button strip.
        LinearLayout commentsCard = new LinearLayout(activity);
        commentsCard.setOrientation(LinearLayout.VERTICAL);
        commentsCard.setPadding(dp(16),dp(12),dp(16),dp(12));
        commentsCard.setBackground(rounded(MobileAppearance.surface(activity), 16));
        LinearLayout.LayoutParams commentsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(84));
        commentsParams.topMargin = dp(10);
        description.addView(commentsCard,commentsParams);
        TextView commentsHeading = new TextView(activity);
        commentsHeading.setText("Comments    ›");
        commentsHeading.setTextSize(16);
        commentsHeading.setTextColor(MobileAppearance.ink(activity));
        commentsHeading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        commentsCard.addView(commentsHeading);
        TextView commentsHint = new TextView(activity);
        commentsHint.setText("View comments for this video");
        commentsHint.setTextSize(13);
        commentsHint.setTextColor(MobileAppearance.muted(activity));
        commentsHint.setPadding(0,dp(7),0,0);
        commentsCard.addView(commentsHint);
        commentsCard.setContentDescription("Open video comments");
        commentsCard.setOnClickListener(v -> player.openMobileComments());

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

        TextView nextHeader = new TextView(activity);
        nextHeader.setText("Suggested videos");
        nextHeader.setTextColor(MobileAppearance.ink(activity));
        nextHeader.setTextSize(17);
        nextHeader.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nextHeader.setPadding(0, dp(12), 0, dp(9));
        description.addView(nextHeader);

        feed = new MobileVideoFeed(activity, player::openMobileSuggestion, true);
        feed.setOnVideoVisible(player::onMobileSuggestionVisible);
        feed.setOnRefresh(player::refreshMobileSuggestions);
        description.addView(feed.getView(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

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
    private void addPill(LinearLayout row, String text, Runnable callback) {
        TextView pill = pill(text, MobileAppearance.surface(activity), MobileAppearance.ink(activity));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        params.setMarginEnd(dp(8));
        pill.setPadding(dp(16),0,dp(16),0);
        row.addView(pill, params);
        pill.setOnClickListener(v -> callback.run());
    }
    void onVideoChanged(Video video) {
        if (video == null) return;
        title.setText(video.getTitleFull() != null ? video.getTitleFull() : video.getTitle());
        CharSequence second = video.getSecondTitleFull();
        metadata.setText(second == null ? "" : second);
        String name = video.getAuthor();
        author.setText(name != null ? name : "Channel");
        boolean wasShort = isShortVideo;
        isShortVideo = video.isShorts;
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
    boolean isDocked() { return docked; }

    void minimiseInApp() {
        if (docked || inPip || activity.isFinishing()) return;
        player.checkpointMobilePosition();
        if (dock == null) dock = new MobileDock(activity, player, screen, videoFrame, this::expandDock);
        docked = true;
        touchControls.setDocked(true);
        below.setVisibility(View.GONE);
        dock.show();
        dock.layout(screen.getWidth(), screen.getHeight(), true);
    }

    void updateDock() { if (docked) dock.update(); }

    void expandDock() {
        if (!docked) return;
        docked = false;
        dock.hide();
        touchControls.clearTransitionTransformImmediately();
        touchControls.setDocked(false);
        applyLayout();
    }

    void setPipMode(boolean pip) {
        if (pip && docked) {
            docked = false;
            dock.hide();
            touchControls.setDocked(false);
        }
        inPip = pip;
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
        if (inPip || docked) return;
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
        if (landscape) {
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
            below.setVisibility(docked ? View.GONE : View.VISIBLE);
            // No legacy TV-style fullscreen flags are reapplied in portrait.
        }
        videoFrame.setLayoutParams(params);
        touchControls.setFullscreenState(landscape);
        if (docked) videoFrame.post(() -> {
            if (docked) dock.layout(screen.getWidth(),screen.getHeight(),false);
        });
    }

    /** One predictable fullscreen/restore action, irrespective of rotation sensor. */
    void toggleFullscreen() {
        boolean landscape = activity.getResources().getConfiguration().orientation ==
                Configuration.ORIENTATION_LANDSCAPE;
        touchControls.clearTransitionTransformImmediately();
        activity.setRequestedOrientation(landscape
                ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    // All player-control lifecycle operations belong to the native fragment.
    void resume() { touchControls.resume(); }
    void stop() { touchControls.pause(); }
    void release() { if (dock != null) dock.release(); touchControls.release(); }
    void setControlsShown(boolean visible) { touchControls.setVisible(visible); }
}
