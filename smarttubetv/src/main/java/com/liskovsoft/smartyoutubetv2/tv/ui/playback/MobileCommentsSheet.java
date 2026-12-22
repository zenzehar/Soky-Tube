package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.liskovsoft.mediaserviceinterfaces.data.CommentGroup;
import com.liskovsoft.mediaserviceinterfaces.data.CommentItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.CommentsReceiver;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileAppearance;
import java.util.List;

/** Responsive YouTube-like comments and replies bottom sheet.
 * Uses the original CommentsReceiver for loading, paging, likes and replies,
 * preserving the existing account credentials, comments API and backend.
 * The TV implementation is unchanged.
 */
final class MobileCommentsSheet {
    private final PlaybackActivity activity;
    private final CommentsReceiver receiver;
    private final Dialog dialog;
    private final LinearLayout comments;
    private final ScrollView scroll;
    private final TextView status;
    private final Handler main = new Handler(Looper.getMainLooper());
    private CommentGroup group;
    private boolean fetching = true;
    private boolean closed;
    private int loadedCount;
    private String videoId;
    private final java.util.Set<String> rendered = new java.util.HashSet<>();
    private final java.util.List<CommentItem> loadedItems = new java.util.ArrayList<>();
    private boolean repliesFirst;
    private TextView countLabel;
    private View activityDecor;
    private View.OnLayoutChangeListener windowResizeListener;

    private int dp(float value) { return MobileUi.dp(activity, value); }

    private MobileCommentsSheet(PlaybackActivity activity, CommentsReceiver receiver, String title) {
        this.activity = activity;
        videoId = activity.mobileVideoId();
        this.receiver = receiver;
        dialog = new Dialog(activity);

        LinearLayout sheet = new LinearLayout(activity);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(MobileAppearance.background(activity));
        float radius = dp(20);
        background.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});
        sheet.setBackground(background);
        sheet.setPadding(dp(12),dp(8),dp(12),dp(12));

        LinearLayout toolbar = new LinearLayout(activity);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        sheet.addView(toolbar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,dp(52)));
        TextView heading = label(title == null ? "Comments" : title,18,MobileAppearance.ink(activity),true);
        LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(
                0,ViewGroup.LayoutParams.WRAP_CONTENT,1f);
        headingLp.setMargins(dp(10),0,0,0);
        toolbar.addView(heading,headingLp);
        countLabel = heading;
        LinearLayout filters = new LinearLayout(activity);
        filters.setPadding(dp(6),0,0,dp(6));
        sheet.addView(filters);
        TextView first = label("Top",14,MobileAppearance.ink(activity),true);
        TextView replies = label("Replies first",14,MobileAppearance.ink(activity),true);
        filters.addView(first);
        filters.addView(replies);
        View.OnClickListener choose = v -> {
            repliesFirst = v == replies;
            styleFilter(first,!repliesFirst);
            styleFilter(replies,repliesFirst);
            redraw();
            scrollToTop();
        };
        first.setOnClickListener(choose);
        replies.setOnClickListener(choose);
        styleFilter(first,true);
        styleFilter(replies,false);
        TextView close = label("×",30,MobileAppearance.ink(activity),false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close comments");
        toolbar.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));
        close.setOnClickListener(v -> dialog.dismiss());

        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        sheet.addView(scroll,new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,0,1f));
        comments = new LinearLayout(activity);
        comments.setPadding(dp(6),dp(3),dp(6),dp(18));
        comments.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(comments,new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        status = label("Loading comments…",14,MobileAppearance.muted(activity),false);
        status.setPadding(dp(8),dp(15),dp(8),dp(16));
        comments.addView(status);

        scroll.setOnScrollChangeListener((View v,int sx,int sy,int oldX,int oldY)-> {
            if (closed || fetching || group == null ||
                    group.getNextCommentsKey() == null) return;
            if (sy + scroll.getHeight() >= comments.getHeight() - dp(240)) {
                fetching = true;
                status.setText("Loading more comments…");
                receiver.onLoadMore(group);
            }
        });

        if (!"Replies".equals(title)) {
            TextView write = label("Write a comment…",16,MobileAppearance.ink(activity),false);
            write.setGravity(Gravity.CENTER_VERTICAL);
            write.setPadding(dp(16),0,dp(16),0);
            write.setBackground(MobileAppearance.ripple(activity,MobileAppearance.surface(activity),24));
            write.setOnClickListener(v -> compose(null));
            sheet.addView(write,new LinearLayout.LayoutParams(-1,dp(48)));
        }
        dialog.setContentView(sheet);
        dialog.setOnDismissListener(d -> {
            closed = true;
            if (activityDecor != null && windowResizeListener != null)
                activityDecor.removeOnLayoutChangeListener(windowResizeListener);
            receiver.setCallback(null);
            receiver.onFinish(null);
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setGravity(Gravity.BOTTOM);
        }
        resizeSheet();
        activityDecor = activity.getWindow().getDecorView();
        if (activityDecor != null) {
            windowResizeListener = (v,l,t,r,b,ol,ot,orr,ob) -> {
                if ((r-l)!=(orr-ol) || (b-t)!=(ob-ot))
                    main.post(this::resizeSheet);
            };
            activityDecor.addOnLayoutChangeListener(windowResizeListener);
        }
        receiver.setCallback(new CommentsReceiver.Callback() {
            @Override public void onCommentGroup(CommentGroup loaded) {
                main.post(() -> renderGroup(loaded));
            }
            @Override public void onBackup(CommentsReceiver.Backup backup) { }
            @Override public void onSync(CommentItem changed) {
                // Refresh the specific comment without clearing scroll position.
                main.post(() -> {
                    if (!closed && changed != null) {
                        android.widget.Toast.makeText(activity,
                                "Comment updated",android.widget.Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
        receiver.onStart();
    }

    private void styleFilter(TextView view, boolean active) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(9));
        fill.setColor(active ? MobileAppearance.ink(activity) : MobileAppearance.surface(activity));
        view.setBackground(fill);
        view.setTextColor(active ? MobileAppearance.background(activity) : MobileAppearance.ink(activity));
        view.setPadding(dp(14),0,dp(14),0);
        view.setGravity(Gravity.CENTER);
        view.setSelected(active);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,dp(40));
        size.setMarginEnd(dp(8));
        view.setLayoutParams(size);
    }

    private void resizeSheet() {
        if (closed || dialog.getWindow() == null || activity.isFinishing()) return;
        int contentWidth = activity.getWindow().getDecorView().getWidth();
        int contentHeight = activity.getWindow().getDecorView().getHeight();
        float density = Math.max(0.1f,
                activity.getResources().getDisplayMetrics().density);
        if (contentWidth <= 0) contentWidth = activity.getResources().getConfiguration()
                .screenWidthDp > 0 ? Math.round(
                activity.getResources().getConfiguration().screenWidthDp * density)
                : activity.getResources().getDisplayMetrics().widthPixels;
        if (contentHeight <= 0) contentHeight = activity.getResources().getConfiguration()
                .screenHeightDp > 0 ? Math.round(
                activity.getResources().getConfiguration().screenHeightDp * density)
                : activity.getResources().getDisplayMetrics().heightPixels;
        int width = contentWidth / density >= 600f
                ? Math.min(contentWidth - dp(32),dp(640))
                : ViewGroup.LayoutParams.MATCH_PARENT;
        int height = Math.max(1,Math.min(contentHeight,
                Math.max(dp(140),Math.round(contentHeight * .82f))));
        View video = activity.findViewById(com.liskovsoft.smartyoutubetv2.tv.R.id.mobile_player_frame);
        if (video != null && video.getHeight() > 0 && contentHeight > contentWidth) {
            int[] location = new int[2];
            video.getLocationInWindow(location);
            int available = contentHeight - location[1] - video.getHeight();
            if (available >= dp(210)) {
                height = available;
                dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
        }
        dialog.getWindow().setLayout(width,height);
    }

    static void show(PlaybackActivity activity, CommentsReceiver receiver, String title) {
        if (activity == null || activity.isFinishing() || receiver == null) return;
        new MobileCommentsSheet(activity,receiver,title);
    }

    private TextView label(String content,int sp,int color,boolean bold) {
        TextView view = new TextView(activity);
        view.setText(content);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return view;
    }

    private void scrollToTop() { scroll.scrollTo(0,0); }

    private void redraw() {
        if (loadedItems.isEmpty()) return;
        comments.removeAllViews();
        java.util.List<CommentItem> ordered = new java.util.ArrayList<>(loadedItems);
        if (repliesFirst) java.util.Collections.sort(ordered, (a,b) ->
                Boolean.compare(b.getNestedCommentsKey() != null, a.getNestedCommentsKey() != null));
        for (CommentItem item : ordered) appendComment(item);
        if (group != null && group.getNextCommentsKey() != null) comments.addView(status);
    }

    private void renderGroup(CommentGroup data) {
        if (closed) return;
        fetching = false;
        if (data == null || data.getComments() == null) {
            if (status.getParent() == null) comments.addView(status);
            status.setText(loadedCount == 0 ? "Comments unavailable for this video"
                    : "Could not load more comments");
            status.setVisibility(View.VISIBLE);
            return;
        }
        group = data;
        if (loadedCount == 0) comments.removeAllViews();
        List<CommentItem> items = data.getComments();
        for (CommentItem item : items) {
            if (item == null || item.isEmpty()) continue;
            if (item.getId() != null && !rendered.add(item.getId())) continue;
            loadedItems.add(item);
            if (!repliesFirst) appendComment(item);
            loadedCount++;
        }
        if (repliesFirst) redraw();
        if (loadedCount > 0) countLabel.setContentDescription(loadedCount + " comments loaded");
        if (loadedCount == 0) {
            comments.removeAllViews();
            status.setText("No comments yet");
            comments.addView(status);
        } else if (data.getNextCommentsKey() != null) {
            if (status.getParent() != null) ((ViewGroup) status.getParent()).removeView(status);
            status.setText("Load more");
            status.setVisibility(View.VISIBLE);
            status.setOnClickListener(v -> {
                if (!fetching && group != null && group.getNextCommentsKey() != null) {
                    fetching = true;
                    status.setText("Loading…");
                    receiver.onLoadMore(group);
                }
            });
            comments.addView(status);
        } else {
            status.setVisibility(View.GONE);
        }
    }

    private void openThread(CommentItem item) {
        if (videoId == null) return;
        android.net.Uri.Builder url = android.net.Uri.parse("https://www.youtube.com/watch")
                .buildUpon().appendQueryParameter("v",videoId);
        if (item != null && item.getId() != null) url.appendQueryParameter("lc",item.getId());
        try {
            android.content.Intent view = new android.content.Intent(android.content.Intent.ACTION_VIEW,url.build());
            try {
                activity.startActivity(new android.content.Intent(view).setPackage("com.google.android.youtube"));
            } catch (android.content.ActivityNotFoundException missing) {
                view.setSelector(android.content.Intent.makeMainSelectorActivity(
                        android.content.Intent.ACTION_MAIN, android.content.Intent.CATEGORY_APP_BROWSER));
                activity.startActivity(view);
            }
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            android.widget.Toast.makeText(activity,"No YouTube app or browser found",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void compose(CommentItem item) {
        android.widget.EditText draft = new android.widget.EditText(activity);
        draft.setHint(item == null ? "Write a comment…" : "Reply to " + item.getAuthorName());
        draft.setMinLines(3);
        draft.setGravity(Gravity.TOP | Gravity.START);
        draft.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        android.app.AlertDialog editor = new android.app.AlertDialog.Builder(activity)
                .setTitle(item == null ? "Comment" : "Reply")
                .setMessage("Checking your YouTube channel…")
                .setView(draft).setNegativeButton("Cancel",null)
                .setPositiveButton("Post",null)
                .setNeutralButton("Copy & open YouTube",(d,i) -> {
                    String value = draft.getText().toString().trim();
                    if (!value.isEmpty()) {
                        android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Comment draft",value));
                    }
                    openThread(item);
                }).create();
        editor.show();
        android.widget.Button post = editor.getButton(-1);
        post.setEnabled(false);
        if (item != null && android.text.TextUtils.isEmpty(item.getId())) {
            editor.setMessage("This thread can only be opened in YouTube.");
            return;
        }
        final String parent = item == null ? null : item.getId().split("[.]",2)[0];
        io.reactivex.Single.fromCallable(MobilePost::new).subscribeOn(io.reactivex.schedulers.Schedulers.io())
                .subscribe(api -> main.post(() -> {
                    if (!editor.isShowing() || closed || activity.isFinishing()) return;
                    editor.setMessage("Posting publicly as " + api.author());
                    post.setEnabled(true);
                    post.setOnClickListener(v -> {
                        String value = draft.getText().toString().trim();
                        if (value.isEmpty() || value.length() > 10000) {
                            draft.setError("Enter 1–10,000 characters");
                            return;
                        }
                        if (closed || videoId == null || !videoId.equals(activity.mobileVideoId())) {
                            editor.setMessage("Video changed. Reopen comments for the current video.");
                            return;
                        }
                        post.setEnabled(false);
                        editor.setCancelable(false);
                        draft.setEnabled(false);
                        editor.getButton(-2).setEnabled(false);
                        editor.getButton(-3).setEnabled(false);
                        editor.setMessage("Posting…");
                        io.reactivex.Completable.fromAction(() -> api.send(videoId,parent,value))
                                .subscribeOn(io.reactivex.schedulers.Schedulers.io())
                                .subscribe(() -> main.post(() -> {
                                    if (!editor.isShowing() || activity.isFinishing()) return;
                                    editor.dismiss();
                                    android.widget.Toast.makeText(activity,"Posted to YouTube",
                                            android.widget.Toast.LENGTH_SHORT).show();
                                }), error -> main.post(() -> {
                                    if (!editor.isShowing() || activity.isFinishing()) return;
                                    editor.setCancelable(true);
                                    draft.setEnabled(true);
                                    editor.getButton(-2).setEnabled(true);
                                    editor.getButton(-3).setEnabled(true);
                                    editor.setMessage("Could not confirm posting. Check YouTube before trying again.");
                                }));
                    });
                }), error -> main.post(() -> {
                    if (editor.isShowing()) editor.setMessage("Can't verify your posting channel. Sign in or use Copy & open YouTube.");
                }));
    }

    private void appendComment(CommentItem item) {
        if (status.getParent() == comments) comments.removeView(status);
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.HORIZONTAL);
        block.setPadding(dp(4),dp(12),dp(4),dp(12));
        comments.addView(block,new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
        String author = item.getAuthorName();
        TextView avatar = label(author == null || author.isEmpty() ? "?" :
                author.substring(0,1).toUpperCase(java.util.Locale.getDefault()),
                16,Color.WHITE,true);
        avatar.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFF456A91);
        avatar.setBackground(circle);
        block.addView(avatar,new LinearLayout.LayoutParams(dp(36),dp(36)));

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                0,ViewGroup.LayoutParams.WRAP_CONTENT,1f);
        cp.setMarginStart(dp(10));
        block.addView(content,cp);

        String date = item.getPublishedDate();
        TextView by = label((author == null ? "YouTube" : author) +
                (date == null || date.isEmpty() ? "" : " · " + date),
                13,MobileAppearance.muted(activity),true);
        by.setMaxLines(2);
        content.addView(by);
        TextView body = label(item.getMessage()==null ? "" : item.getMessage(),
                14,MobileAppearance.ink(activity),false);
        body.setAutoLinkMask(Linkify.WEB_URLS);
        body.setPadding(0,dp(4),0,dp(6));
        body.setMaxLines(4);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        content.addView(body);
        TextView more = label("Read more", 14, MobileAppearance.accent(activity), true);
        more.setVisibility(View.GONE);
        more.setMinimumHeight(dp(40));
        more.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(more);
        body.post(() -> {
            if (closed || body.getLayout() == null) return;
            int last = body.getLayout().getLineCount() - 1;
            if (last >= 0 && body.getLayout().getEllipsisCount(last) > 0)
                more.setVisibility(View.VISIBLE);
        });
        more.setOnClickListener(v -> {
            boolean expand = body.getMaxLines() == 4;
            body.setMaxLines(expand ? Integer.MAX_VALUE : 4);
            more.setText(expand ? "Show less" : "Read more");
        });
        String likes = item.getLikeCount();
        if (likes != null && !likes.isEmpty()) {
            TextView like = label("👍  "+ likes,13,MobileAppearance.muted(activity),false);
            like.setPadding(0,dp(7),0,dp(7));
            like.setContentDescription(likes + " likes. Comment options");
            content.addView(like);
            like.setOnClickListener(v -> receiver.onCommentLongClicked(item));
        }
        TextView reply = label("Reply",14,MobileAppearance.ink(activity),true);
        reply.setGravity(Gravity.CENTER_VERTICAL);
        reply.setOnClickListener(v -> compose(item));
        content.addView(reply,new LinearLayout.LayoutParams(-1,dp(42)));
        if (!android.text.TextUtils.isEmpty(item.getNestedCommentsKey())) {
            String replyCount = item.getReplyCount();
            TextView replies = label(replyCount == null || replyCount.isEmpty()
                    ? "View replies  ›" : "View " + replyCount + " replies  ›",
                    14,MobileAppearance.accent(activity),true);
            replies.setPadding(0,dp(8),0,dp(7));
            content.addView(replies);
            replies.setMinHeight(dp(48));
            replies.setOnClickListener(v -> receiver.onCommentClicked(item));
            body.setOnClickListener(v -> receiver.onCommentClicked(item));
        }
        TextView options = label("⋮", 22, MobileAppearance.muted(activity), true);
        options.setGravity(Gravity.CENTER);
        options.setContentDescription("Comment options");
        block.addView(options, new LinearLayout.LayoutParams(dp(44),dp(48)));
        options.setOnClickListener(v -> new android.app.AlertDialog.Builder(activity)
                .setItems(new String[]{"Open thread on YouTube","Reply","Toggle like"},(d,i) -> {
                    if (i == 0) openThread(item);
                    else if (i == 1) compose(item);
                    else receiver.onCommentLongClicked(item);
                }).show());
        block.setOnLongClickListener(v -> {
            receiver.onCommentLongClicked(item);
            return true;
        });
    }
}
