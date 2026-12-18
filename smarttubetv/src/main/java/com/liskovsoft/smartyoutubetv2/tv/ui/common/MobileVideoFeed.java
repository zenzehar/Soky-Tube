package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ObjectAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** A virtualised, vertically scrolling mobile video feed. The source is still
 * the existing Leanback adapters, so search/history/subscriptions keep their
 * original data, click actions and pagination semantics.
 */
public final class MobileVideoFeed {
    public interface OnVideoClick { void onVideo(Video video); }
    public interface OnVideoVisible { void onVideoVisible(Video video); }
    private final int INK;
    private final int SUBTEXT;
    private final int BACKGROUND;
    private final Context context;
    private final LinearLayout root;
    private final RecyclerView list;
    private final SwipeRefreshLayout swipeRefresh;
    private Runnable onRefresh;
    private String excludedVideoId;
    private final GridLayoutManager gridLayoutManager;
    private final LinearLayout chipsRow;
    private final HorizontalScrollView chipsScroll;
    private final FeedAdapter adapter = new FeedAdapter();
    private final ArrayList<FeedItem> allVideos = new ArrayList<>();
    private final OnVideoClick onVideoClick;
    private OnVideoVisible onVideoVisible;
    private final boolean showChips;
    private String filter = "All";
    private boolean refreshQueued;
    private final MobileHomeRotation homeRotation = new MobileHomeRotation();
    private boolean resetHome;

    public void beginHomeRefresh() {
        ArrayList<String> ids = new ArrayList<>();
        for (FeedItem item : adapter.displayed) if (item.video.videoId != null) ids.add(item.video.videoId);
        homeRotation.begin(ids);
        resetHome = true;
    }
    private java.util.Map<String,String> reasons;
    private Runnable rerank;
    public void setDiscoveryFeedback(java.util.Map<String,String> reasons, Runnable rerank) {
        this.reasons = reasons;
        this.rerank = rerank;
    }

    private static final class FeedItem {
        Video video;
        String category;
        FeedItem(Video item, String category) {
            this.video = item;
            this.category = category;
        }
    }

    public MobileVideoFeed(Context context, OnVideoClick onClick, boolean categories) {
        this.context = context;
        INK = MobileAppearance.ink(context);
        SUBTEXT = MobileAppearance.muted(context);
        BACKGROUND = MobileAppearance.background(context);
        this.onVideoClick = onClick;
        this.showChips = categories;
        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACKGROUND);
        root.setFocusableInTouchMode(true);

        chipsScroll = new HorizontalScrollView(context);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setFillViewport(false);
        chipsScroll.setBackgroundColor(BACKGROUND);
        chipsRow = new LinearLayout(context);
        chipsRow.setPadding(dp(12), dp(6), dp(12), dp(8));
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsScroll.addView(chipsRow);
        if (categories) root.addView(chipsScroll,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        list = new RecyclerView(context);
        gridLayoutManager = new GridLayoutManager(context, 1);
        list.setLayoutManager(gridLayoutManager);
        list.setAdapter(adapter);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setItemAnimator(null);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                if (onVideoVisible == null) return;
                int position = ((LinearLayoutManager)view.getLayoutManager()).findLastVisibleItemPosition();
                if (position >= 0 && position < adapter.displayed.size()) {
                    onVideoVisible.onVideoVisible(adapter.displayed.get(position).video);
                }
            }
        }); // Updating thumbnails shouldn't animate the entire screen.
        // Narrow windows retain a small symmetric inset; no video, title,
        // or clickable dots should extend beyond the visible app viewport.
        list.setClipToPadding(false);
        list.setPadding(dp(6), 0, dp(6), 0);
        root.setClipChildren(true);
        root.setClipToPadding(true);
        // Native Android spring-style pull-to-refresh. Interception occurs only
        // when the list is at its top; ordinary flicks and nested scrolling stay native.
        swipeRefresh = new SwipeRefreshLayout(context);
        swipeRefresh.setColorSchemeColors(0xFFFF173B, 0xFF222222);
        swipeRefresh.setOnChildScrollUpCallback((parent, child) ->
                list.canScrollVertically(-1));
        swipeRefresh.setOnRefreshListener(() -> {
            if (onRefresh != null) onRefresh.run();
            // A fixed 850ms delay hid the spinner before a slow News network
            // request had even finished. Stop on real returned content and
            // only use a timeout as a failure safeguard.
            swipeRefresh.postDelayed(() -> swipeRefresh.setRefreshing(false), 12_000);
        });
        swipeRefresh.addView(list, new SwipeRefreshLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(swipeRefresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // One full-width thumbnail on portrait phones, two on wide phones and
        // tablets, three on larger tablets. Reflow when the window is resized,
        // not just when the device physically rotates.
        root.addOnLayoutChangeListener((v, left, top, right, bottom,
                                        oldLeft, oldTop, oldRight, oldBottom) -> {
            if ((right - left) != (oldRight - oldLeft)) updateColumns(right - left);
        });
    }

    private void updateColumns(int widthPx) {
        float widthDp = widthPx / Math.max(0.1f,
                context.getResources().getDisplayMetrics().density);
        int span = MobileUi.feedColumnsForWidthDp(widthDp);
        if (gridLayoutManager.getSpanCount() != span) {
            // Avoid re-entrant RecyclerView layout during rotation/resize.
            list.post(() -> {
                if (gridLayoutManager.getSpanCount() != span) {
                    gridLayoutManager.setSpanCount(span);
                    adapter.notifyDataSetChanged();
                }
            });
        }
    }

    private int dp(float value) { return MobileUi.dp(context, value); }
    private boolean channelMode;

    public void setChannelHeader(Video channel) {
        if (channelMode || channel == null) return;
        channelMode = true;
        String name = TextUtils.isEmpty(channel.getAuthor()) ? channel.getTitle() : channel.getAuthor();
        if (TextUtils.isEmpty(name)) return;
        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16),dp(16),dp(16),dp(12));
        TextView initial = new TextView(context);
        initial.setText(name.substring(0,name.offsetByCodePoints(0,1)));
        initial.setTextSize(25);
        initial.setTextColor(Color.WHITE);
        initial.setGravity(Gravity.CENTER);
        initial.setBackground(rounded(0xFF285A63,34));
        header.addView(initial,new LinearLayout.LayoutParams(dp(64),dp(64)));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(14),0,0,0);
        TextView heading = new TextView(context);
        heading.setText(name);
        heading.setTextSize(23);
        heading.setMaxLines(2);
        heading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        heading.setTextColor(INK);
        labels.addView(heading);
        if (!TextUtils.isEmpty(channel.subscriberCount)) {
            TextView subs = new TextView(context);
            subs.setText(channel.subscriberCount);
            subs.setTextColor(SUBTEXT);
            labels.addView(subs);
        }
        header.addView(labels);
        root.addView(header,0);
    }

    public View getView() { return root; }
    public void setOnVideoVisible(OnVideoVisible callback) { onVideoVisible = callback; }
    public void setOnRefresh(Runnable listener) {
        onRefresh = listener;
        swipeRefresh.setEnabled(listener != null);
    }
    public void setExcludedVideoId(String id) {
        if (TextUtils.equals(excludedVideoId, id)) return;
        excludedVideoId = id;
        applyFilter();
    }

    public void setBottomInsetDp(int bottomDp) {
        list.setPadding(0, 0, 0, dp(bottomDp));
    }

    /** Debounce multiple pages received in the same UI frame. */
    public void scheduleRows(ObjectAdapter rows) {
        if (refreshQueued) return;
        refreshQueued = true;
        root.postDelayed(() -> {
            refreshQueued = false;
            setRows(rows);
        }, 80);
    }

    public void setRows(ObjectAdapter rows) {
        if (rows == null) return;
        ArrayList<FeedItem> next = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int r = 0; r < rows.size(); r++) {
            Object value = rows.get(r);
            if (!(value instanceof ListRow)) continue;
            ListRow row = (ListRow) value;
            String category = row.getHeaderItem() != null ? row.getHeaderItem().getName() : "";
            ObjectAdapter videos = row.getAdapter();
            if (videos == null) continue;
            for (int v = 0; v < videos.size(); v++) {
                Object item = videos.get(v);
                if (item instanceof Video && !((Video) item).isChapter &&
                        !TextUtils.equals(((Video) item).videoId, excludedVideoId) &&
                        !String.valueOf(category).toLowerCase(Locale.ROOT).contains("chapter")) {
                    Video video = (Video) item;
                    if (excludedVideoId != null && video.videoId != null && !seen.add(video.videoId)) continue;
                    next.add(new FeedItem(video, category));
                }
            }
        }
        setItems(next);
    }

    /** Standalone Discover feed: immutable screen snapshot until a manual swipe.
     * No Leanback pagination event or provider adapter can reorder these cards. */
    public void setDiscoverVideos(List<Video> videos, boolean resetToTop) {
        ArrayList<FeedItem> items = new ArrayList<>();
        if (videos != null) {
            for (Video video : videos) {
                if (video != null && !TextUtils.isEmpty(video.videoId) &&
                        !video.isChapter && !video.isUpcoming)
                    items.add(new FeedItem(video, "Discover"));
            }
        }
        setItems(items);
        if (resetToTop) list.post(() -> list.scrollToPosition(0));
    }

    public void finishManualRefresh() {
        swipeRefresh.setRefreshing(false);
    }

    public void setVideos(ObjectAdapter videos, String category) {
        ArrayList<FeedItem> next = new ArrayList<>();
        if (videos != null) {
            for (int i = 0; i < videos.size(); i++) {
                Object item = videos.get(i);
                if (item instanceof Video) next.add(new FeedItem((Video)item, category));
            }
        }
        setItems(next);
    }

    private void setItems(List<FeedItem> next) {
        String previousTopId = null;
        int previousTopOffset = 0;
        LinearLayoutManager manager = (LinearLayoutManager) list.getLayoutManager();
        int firstPosition = manager.findFirstVisibleItemPosition();
        if (firstPosition >= 0 && firstPosition < adapter.displayed.size()) {
            Video top = adapter.displayed.get(firstPosition).video;
            previousTopId = top.videoId;
            View topView = manager.findViewByPosition(firstPosition);
            previousTopOffset = topView != null ? topView.getTop() : 0;
        }
        allVideos.clear();
        allVideos.addAll(next);
        if (!next.isEmpty() && swipeRefresh.isRefreshing())
            swipeRefresh.setRefreshing(false);
        rebuildChips();
        applyFilter();
        // Keep the user's scroll position during background pagination.
        if (resetHome && !adapter.displayed.isEmpty()) {
            resetHome = false;
            manager.scrollToPositionWithOffset(0,0);
        } else if (previousTopId != null) {
            for (int i = 0; i < adapter.displayed.size(); i++) {
                if (TextUtils.equals(previousTopId, adapter.displayed.get(i).video.videoId)) {
                    manager.scrollToPositionWithOffset(i, previousTopOffset);
                    break;
                }
            }
        }
    }

    private void rebuildChips() {
        if (!showChips) return;
        Set<String> categories = new LinkedHashSet<>();
        categories.add("All");
        for (FeedItem item : allVideos) {
            if (!TextUtils.isEmpty(item.category)) categories.add(item.category);
            if (categories.size() >= 12) break;
        }
        chipsScroll.setVisibility(categories.size() > 1 ? View.VISIBLE : View.GONE);
        if (!categories.contains(filter)) filter = "All";
        chipsRow.removeAllViews();
        for (String category : categories) {
            TextView chip = new TextView(context);
            chip.setText(category);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMaxWidth(dp(168));
            chip.setTextSize(14);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), 0, dp(16), 0);
            boolean selected = category.equals(filter);
            chip.setTextColor(selected ? Color.WHITE : INK);
            chip.setBackground(MobileAppearance.ripple(context, selected ? MobileAppearance.BRAND : MobileAppearance.surface(context), 18));
            chip.setOnClickListener(v -> {
                filter = category;
                rebuildChips();
                applyFilter();
                list.scrollToPosition(0);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            params.setMarginEnd(dp(8));
            chipsRow.addView(chip, params);
        }
    }

    private void applyFilter() {
        adapter.displayed.clear();
        Set<String> seenHome = new LinkedHashSet<>();
        for (FeedItem item : allVideos) {
            if (!item.video.isChapter && !TextUtils.equals(item.video.videoId, excludedVideoId) &&
                    (filter.equals("All") || filter.equals(item.category))) {
                if (!homeRotation.active() || seenHome.add(item.video.videoId))
                    adapter.displayed.add(item);
            }
        }
        if (homeRotation.active()) java.util.Collections.sort(adapter.displayed,
                (a,b) -> homeRotation.compare(a.video.videoId,b.video.videoId));
        adapter.notifyDataSetChanged();
    }

    private GradientDrawable rounded(int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private final class FeedAdapter extends RecyclerView.Adapter<VideoHolder> {
        private final ArrayList<FeedItem> displayed = new ArrayList<>();
        @NonNull @Override
        public VideoHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(channelMode ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            card.setLayoutParams(new GridLayoutManager.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setBackground(MobileAppearance.ripple(context, BACKGROUND, 14));
            card.setPadding(channelMode ? dp(12) : 0, 0, 0, dp(10));

            AspectFrame imageFrame = new AspectFrame(context);
            imageFrame.setBackground(rounded(MobileAppearance.surface(context), channelMode ? 8 : 0));
            imageFrame.setClipToOutline(true);
            ImageView image = new ImageView(context);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            imageFrame.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            TextView duration = new TextView(context);
            duration.setTextColor(Color.WHITE);
            duration.setTextSize(11);
            duration.setPadding(dp(5), dp(2), dp(5), dp(2));
            duration.setBackground(rounded(0xDB151515, 4));
            FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.END);
            durationParams.setMargins(0, 0, dp(8), dp(8));
            imageFrame.addView(duration, durationParams);
            android.widget.ProgressBar watched = new android.widget.ProgressBar(context, null,
                    android.R.attr.progressBarStyleHorizontal);
            watched.setMax(100);
            watched.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF5CE0CA));
            watched.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x66000000));
            watched.setVisibility(View.GONE);
            imageFrame.addView(watched, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.BOTTOM));
            card.addView(imageFrame, new LinearLayout.LayoutParams(
                    channelMode ? dp(140) : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout details = new LinearLayout(context);
            details.setPadding(channelMode ? 0 : dp(12), channelMode ? 0 : dp(12), dp(4), dp(8));
            details.setGravity(Gravity.TOP | Gravity.START);
            TextView avatar = new TextView(context);
            avatar.setGravity(Gravity.CENTER);
            avatar.setTextColor(Color.WHITE);
            avatar.setTextSize(16);
            avatar.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            avatar.setBackground(rounded(0xFF243C72, 28));
            if (!channelMode) details.addView(avatar, new LinearLayout.LayoutParams(dp(36), dp(36)));

            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            labelsParams.setMargins(dp(11), 0, dp(5), 0);
            details.addView(labels, labelsParams);
            TextView title = new TextView(context);
            title.setTextSize(channelMode ? 14 : 16);
            title.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            title.setTextColor(INK);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            labels.addView(title);
            TextView metadata = new TextView(context);
            metadata.setTextSize(channelMode ? 12 : 13);
            metadata.setTextColor(SUBTEXT);
            metadata.setMaxLines(2);
            metadata.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subtitleParams.topMargin = dp(5);
            labels.addView(metadata, subtitleParams);

            TextView more = new TextView(context);
            more.setText("\u22EE");
            more.setTextSize(26);
            more.setTextColor(INK);
            more.setGravity(Gravity.CENTER);
            more.setContentDescription("More options for video");
            details.addView(more, new LinearLayout.LayoutParams(dp(42), dp(48)));
            if (channelMode) card.addView(details,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
            else card.addView(details);

            return new VideoHolder(card, image, duration, title, metadata, avatar, more, watched);
        }

        @Override public void onBindViewHolder(@NonNull VideoHolder h, int index) {
            Video video = displayed.get(index).video;
            h.title.setText(video.getTitle());
            CharSequence second = video.getSecondTitle();
            CharSequence info = second != null ? second : video.getAuthor();
            String reason = reasons == null ? null : reasons.get(video.videoId);
            h.metadata.setText(reason == null ? info : reason + "\n" + (info == null ? "" : info));
            String author = video.getAuthor();
            String initial = author == null || author.length() == 0 ? "S" :
                    author.substring(0, 1).toUpperCase(Locale.getDefault());
            h.avatar.setText(initial);
            h.duration.setText(video.isLive ? "LIVE" : durationText(video.getDurationMs()));
            h.duration.setVisibility(video.isLive || video.getDurationMs() > 0 ? View.VISIBLE : View.GONE);
            int progress = Math.max(0, Math.min(100, Math.round(video.percentWatched)));
            h.watched.setVisibility(!video.isLive && progress > 0 ? View.VISIBLE : View.GONE);
            h.watched.setProgress(progress);
            h.watched.setContentDescription(progress + "% watched");
            Glide.with(h.image)
                    .load(video.getCardImageUrl())
                    .centerCrop()
                    .into(h.image);
            h.itemView.setOnClickListener(v -> {
                if (onVideoClick != null) onVideoClick.onVideo(video);
            });
            h.more.setOnClickListener(v -> {
                PopupMenu menu = new PopupMenu(context, h.more);
                menu.getMenu().add("Play").setOnMenuItemClickListener(item -> {
                    if (onVideoClick != null) onVideoClick.onVideo(video);
                    return true;
                });
                if (!TextUtils.isEmpty(video.videoId)) {
                    if (!video.incognito) {
                        boolean saved = MobileProfile.saved(context, video);
                        menu.getMenu().add(saved ? "Remove from phone" : "Save on this phone")
                                .setOnMenuItemClickListener(item -> {
                                    MobileProfile.change(context, "saved", video, !saved);
                                    android.widget.Toast.makeText(context, saved ? "Removed" : "Saved on this phone",
                                            android.widget.Toast.LENGTH_SHORT).show();
                                    return true;
                                });
                    }
                    if (rerank != null) {
                        if (!video.incognito) menu.getMenu().add("More like this").setOnMenuItemClickListener(item -> {
                            MobileProfile.change(context,"inspiration",video,true);
                            rerank.run();
                            return true;
                        });
                        menu.getMenu().add("Not interested").setOnMenuItemClickListener(item -> {
                            MobileProfile.hide(context,"hidden", video.videoId);
                            rerank.run();
                            return true;
                        });
                        if (!TextUtils.isEmpty(video.channelId))
                            menu.getMenu().add("Don’t recommend this channel").setOnMenuItemClickListener(item -> {
                                MobileProfile.hide(context,"blocked", video.channelId);
                                rerank.run();
                                return true;
                            });
                    }
                    menu.getMenu().add("Share").setOnMenuItemClickListener(item -> {
                        MobileShare.show(context,video.videoId,-1);
                        return true;
                    });
                    menu.getMenu().add("Copy video link").setOnMenuItemClickListener(item -> {
                        ClipboardManager clipboard = (ClipboardManager)
                                context.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText(
                                "Video", "https://www.youtube.com/watch?v=" + video.videoId));
                        return true;
                    });
                }
                menu.show();
            });
        }

        @Override public void onViewRecycled(@NonNull VideoHolder holder) {
            Glide.with(holder.image).clear(holder.image);
            super.onViewRecycled(holder);
        }

        @Override public int getItemCount() { return displayed.size(); }
    }

    private String durationText(long ms) {
        long seconds = TimeUnit.MILLISECONDS.toSeconds(Math.max(0, ms));
        if (seconds >= 3600) return String.format(Locale.US, "%d:%02d:%02d",
                seconds / 3600, seconds / 60 % 60, seconds % 60);
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static final class VideoHolder extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView duration, title, metadata, avatar, more;
        final android.widget.ProgressBar watched;
        VideoHolder(View root, ImageView image, TextView duration, TextView title,
                    TextView metadata, TextView avatar, TextView more, android.widget.ProgressBar watched) {
            super(root);
            this.image=image;
            this.duration=duration;
            this.title=title;
            this.metadata=metadata;
            this.avatar=avatar;
            this.more=more;
            this.watched=watched;
        }
    }

    private static final class AspectFrame extends FrameLayout {
        AspectFrame(Context context) { super(context); }
        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = View.MeasureSpec.getSize(widthMeasureSpec);
            int height = Math.round(width * 9f / 16f);
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        }
    }
}
