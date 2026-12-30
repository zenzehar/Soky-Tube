package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileProfile;
import android.content.Context;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.MobileEnd;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.view.WindowInsets;
import android.view.VelocityTracker;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.widget.ScrollView;
import com.liskovsoft.smartyoutubetv2.common.exoplayer.selector.FormatItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.ui.SeekBarSegment;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.ScaleGestureDetector;
import android.view.HapticFeedbackConstants;
import android.app.AlertDialog;
import android.view.animation.OvershootInterpolator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.ImageButton;
import android.widget.ImageView;

import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;

import java.util.Locale;

/**
 * The ONE player control layer shown on phones.
 * Uses PlaybackFragment's existing player and command actions (no second
 * player engine, hidden TV control bar, or multiple competing overlays).
 * Brief gradient bars leave the image visible instead of covering it.
 */
final class MobileTouchPlayerControls {
    private final PlaybackActivity activity;
    private PlaybackFragment player;
    private final FrameLayout root;
    private final FrameLayout videoContainer;
    private final LinearLayout top;
    private final LinearLayout center;
    private final LinearLayout bottom;
    private final SeekBar seek;
    private final MobileSponsorMarkersView sponsorMarkers;
    private MobileScrubPreview scrubPreviews;
    private final ArrayList<Video> chapterVideos = new ArrayList<>();
    private long chapterMarkerDuration = -1;
    private long sponsorMarkerSignature = Long.MIN_VALUE;

    private final TextView time;
    private final ImageButton play;
    private final ImageButton fullscreen;
    private final MobileDoubleTapSeekFeedback seekFeedback;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean visible = true;
    private boolean tracking;
    private Video profileVideo;
    private String profileKey;
    private long watchedMs, previousSample;
    private boolean released;
    private boolean running = true;
    private Boolean lastMediaPlaying;
    private boolean draggingToPip;
    private final MobilePlayerGesturePolicy seeks = new MobilePlayerGesturePolicy();
    private boolean controlsLocked;
    private long lastCheckpoint;
    private boolean fullscreenMode;
    private boolean multiTouch;
    private boolean holdActive;
    private boolean gestureCaptured;
    private float speedBeforeHold = 1f;
    private int zoomPercent = 100;
    private float pinchZoom = 100;
    private TextView gestureStatus;
    private TextView unlockControls;
    private final Runnable hideGestureStatus = () -> {
        if (gestureStatus != null) gestureStatus.setVisibility(View.GONE);
    };
    private boolean mOriginalAudioApplied;
    private long mAudioMetadataWaitingSince;

    private final Runnable dismiss = () -> {
        if (!tracking && !holdActive && player.getPlayWhenReady()) setVisible(false);
    };
    private final Runnable progressTick = new Runnable() {
        @Override public void run() {
            if (released || !running) return;
            refresh();
            handler.postDelayed(this, 650);
        }
    };

    private int dp(float n) { return MobileUi.dp(activity, n); }

    private GradientDrawable circle() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x55000000);
        bg.setCornerRadius(dp(99));
        return bg;
    }

    private GradientDrawable gradient(boolean isTop) {
        return new GradientDrawable(isTop
                ? GradientDrawable.Orientation.TOP_BOTTOM
                : GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] {0x90000000, 0x00000000});
    }

    private ImageButton button(int drawable, String description, int sizeDp) {
        ImageButton icon = new ImageButton(activity);
        icon.setImageResource(drawable);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setColorFilter(Color.WHITE);
        // Previous 48dp with 10dp padding left an icon only 28dp wide.
        // 56-72dp native touch targets are easier to locate and operate
        // without requiring TV-style D-pad focus.
        int inset = dp(sizeDp >= 68 ? 15 : 11);
        icon.setPadding(inset, inset, inset, inset);
        icon.setBackground(MobileUi.isHandheld(activity)
                ? new android.graphics.drawable.RippleDrawable(
                    ColorStateList.valueOf(0x38FFFFFF), circle(), null)
                : circle());
        icon.setContentDescription(description);
        icon.setMinimumWidth(dp(48));
        icon.setMinimumHeight(dp(48));
        return icon;
    }

    private ImageButton addButton(LinearLayout parent, int drawable, String description,
            Runnable action, int sizeDp) {
        ImageButton b = button(drawable, description, sizeDp);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        p.setMarginStart(dp(5));
        p.setMarginEnd(dp(5));
        parent.addView(b, p);
        b.setOnClickListener(v -> {
            action.run();
            scheduleDismiss();
        });
        return b;
    }

    MobileTouchPlayerControls(PlaybackActivity activity, PlaybackFragment fragment, FrameLayout container) {
        this.activity = activity;
        this.player = fragment;
        this.videoContainer = container;
        root = new FrameLayout(activity);
        root.setClickable(true);
        root.setFocusable(false);
        root.setBackgroundColor(Color.TRANSPARENT);

        GestureDetector gestures = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent event) {
                // Do not toggle the transport controls on the FIRST tap of
                // a double-tap seek. YouTube distinguishes the two gestures.
                if (!controlsLocked && !gestureCaptured && !multiTouch) setVisible(!visible);
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent event) {
                long duration = player.getDurationMs();
                int side = MobileDoubleTapSeekPolicy.direction(
                        event.getX(), root.getWidth());
                if (controlsLocked || gestureCaptured || multiTouch || holdActive) return true;
                long target = seeks.seek(player.getPositionMs(), duration, side,
                        android.os.SystemClock.uptimeMillis());
                if (target >= 0L) {
                    player.setPositionMs(target);
                    seekFeedback.show(side, seeks.distance());
                    // Keep existing controls hidden when they were hidden.
                    // Only the directional seek vignette appears at the edge.
                    scheduleDismiss();
                }
                return true;
            }
            @Override public void onLongPress(MotionEvent event) {
                if (controlsLocked || multiTouch || !MobilePlayerGesturePolicy.canHold(
                        player.getSpeed(), player.getPlayWhenReady(), gestureCaptured || draggingToPip)) return;
                speedBeforeHold = player.getSpeed();
                holdActive = true;
                player.setSpeed(2f);
                root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                showGestureStatus("2×  •  Release to restore", false);
            }
        });
        ScaleGestureDetector pinch = new ScaleGestureDetector(activity,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScaleBegin(ScaleGestureDetector detector) {
                pinchZoom = zoomPercent;
                return !controlsLocked;
            }
            @Override public boolean onScale(ScaleGestureDetector detector) {
                pinchZoom = Math.max(100f, Math.min(200f, pinchZoom * detector.getScaleFactor()));
                int percent = MobilePlayerGesturePolicy.clampZoom(pinchZoom);
                if (percent != zoomPercent) applyZoom(percent);
                showGestureStatus(percent + "% zoom", true);
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        root.setOnTouchListener(new View.OnTouchListener() {
            float downY, downX, pivotX, pivotY;
            float targetDx, targetDy, targetScale;
            VelocityTracker velocity;
            private void addScreenMovement(MotionEvent event) {
                if (velocity == null) return;
                // Coordinates must stay stable while the VIDEO VIEW is moving.
                MotionEvent screen = MotionEvent.obtain(event);
                screen.offsetLocation(event.getRawX() - event.getX(),
                        event.getRawY() - event.getY());
                velocity.addMovement(screen);
                screen.recycle();
            }
            private void clearVelocity() {
                if (velocity != null) {
                    velocity.recycle();
                    velocity = null;
                }
            }
            @Override public boolean onTouch(View view, MotionEvent event) {
                int action = event.getActionMasked();
                if (controlsLocked) return true;
                if (action == MotionEvent.ACTION_DOWN) {
                    multiTouch = false;
                    gestureCaptured = false;
                    finishHold();
                    pinch.onTouchEvent(event);
                    clearVelocity();
                    velocity = VelocityTracker.obtain();
                    addScreenMovement(event);
                    downY = event.getRawY();
                    downX = event.getRawX();
                    draggingToPip = false;
                    videoContainer.animate().cancel();
                    videoContainer.setTranslationX(0f);
                    videoContainer.setTranslationY(0f);
                    videoContainer.setScaleX(1f);
                    videoContainer.setScaleY(1f);
                    // Keep the exact point under the finger while shrinking.
                    pivotX = Math.max(0f, Math.min(videoContainer.getWidth(), event.getX()));
                    pivotY = Math.max(0f, Math.min(videoContainer.getHeight(), event.getY()));
                    videoContainer.setPivotX(pivotX);
                    videoContainer.setPivotY(pivotY);
                    float[] goal = bottomRightPipDestination();
                    // Keep the source larger than the system PiP target. Android
                    // performs the final shrink and can otherwise substitute its icon.
                    targetScale = Math.max(.80f,goal[2]);
                    goal[0] -= (targetScale - goal[2]) * videoContainer.getWidth() / 2f;
                    goal[1] -= (targetScale - goal[2]) * videoContainer.getHeight() / 2f;
                    // Original destination assumes a centre pivot; correct for
                    // the finger pivot so the finished mini window still lands
                    // at the bottom-right of the ENTIRE phone display.
                    targetDx = goal[0] - (1f - targetScale) *
                            (pivotX - videoContainer.getWidth() / 2f);
                    targetDy = goal[1] - (1f - targetScale) *
                            (pivotY - videoContainer.getHeight() / 2f);
                    return gestures.onTouchEvent(event);
                }
                if (action == MotionEvent.ACTION_POINTER_DOWN) {
                    multiTouch = true;
                    gestureCaptured = true;
                    finishHold();
                    cancelGesture(gestures, event);
                    if (draggingToPip) clearTransitionTransformImmediately();
                    draggingToPip = false;
                    clearVelocity();
                }
                pinch.onTouchEvent(event);
                if (multiTouch) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        multiTouch = false;
                        clearVelocity();
                    }
                    return true;
                }
                if (holdActive) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        finishHold();
                        cancelGesture(gestures, event);
                        clearVelocity();
                    }
                    return true;
                }
                addScreenMovement(event);
                float dragY = Math.max(0f, event.getRawY() - downY);
                float dragX = event.getRawX() - downX;
                if (action == MotionEvent.ACTION_MOVE) {
                    if (!draggingToPip && dragY > dp(12) &&
                            dragY > Math.abs(dragX) * 1.25f) {
                        draggingToPip = true;
                        gestureCaptured = true;
                        cancelGesture(gestures, event);
                        liftVideoAboveWatchPage();
                    }
                    if (draggingToPip) {
                        // The video moves WITH the finger. A slow drag never
                        // launches until finger-up; a fast downward flick uses
                        // the release velocity to settle toward native PiP.
                        float[] move = MobilePipDragMath.follow(
                                dragY, dragX, targetDx, targetDy, targetScale,
                                activity.getResources().getDisplayMetrics().density);
                        float inset = 1f - move[2];
                        videoContainer.setTranslationX(Math.max(-pivotX * inset, Math.min(
                                (videoContainer.getWidth() - pivotX) * inset, move[0])));
                        videoContainer.setTranslationY(Math.max(0f,move[1]));
                        videoContainer.setScaleX(move[2]);
                        videoContainer.setScaleY(move[2]);
                        return true;
                    }
                }
                if (action == MotionEvent.ACTION_UP ||
                        action == MotionEvent.ACTION_CANCEL) {
                    float speedY = 0f;
                    if (velocity != null) {
                        velocity.computeCurrentVelocity(1000);
                        speedY = velocity.getYVelocity();
                    }
                    clearVelocity();
                    float density = activity.getResources().getDisplayMetrics().density;
                    if (!draggingToPip && !fullscreenMode && action == MotionEvent.ACTION_UP &&
                            MobilePlayerGesturePolicy.isSwipeUp(dragX, event.getRawY() - downY, density)) {
                        gestureCaptured = true;
                        cancelGesture(gestures, event);
                        activity.toggleMobileFullscreen();
                        return true;
                    }
                    boolean complete = action == MotionEvent.ACTION_UP &&
                            MobilePipDragMath.shouldMinimize(dragY, speedY, density);
                    boolean captured = draggingToPip;
                    if (!captured && complete) {
                        gestureCaptured = true;
                        cancelGesture(gestures, event);
                        captured = true;
                        liftVideoAboveWatchPage();
                    }
                    draggingToPip = false;
                    if (captured) {
                        if (complete) {
                            setVisible(false);
                            activity.enterMobilePip(true);
                        } else {
                            resetPipTransform();
                        }
                        return true;
                    }
                }
                return gestures.onTouchEvent(event);
            }
        });
        container.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        top = new LinearLayout(activity);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), 0, dp(6), 0);
        top.setBackground(gradient(true));
        FrameLayout.LayoutParams topParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56), Gravity.TOP);
        root.addView(top, topParams);
        addButton(top, R.drawable.soky_player_back, "Back", activity::onBackPressed, 48);
        addButton(top, R.drawable.soky_down, "Minimise over Soky Tube", () -> activity.enterMobilePip(true), 48);
        View filler = new View(activity);
        top.addView(filler, new LinearLayout.LayoutParams(0, 1, 1f));
        addButton(top, R.drawable.soky_cc, "Captions", this::showCaptions, 48);
        addButton(top, R.drawable.mobile_ic_settings, "Settings", this::showOptions, 54);

        center = new LinearLayout(activity);
        center.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams middleParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(74), Gravity.CENTER);
        root.addView(center, middleParams);
        addButton(center, R.drawable.mobile_ic_prev, "Previous video", player::skipToPrevious, 62);
        play = addButton(center, R.drawable.mobile_ic_pause, "Pause", () -> {
            player.setPlayWhenReady(!player.getPlayWhenReady());
            refresh();
        }, 70);
        addButton(center, R.drawable.mobile_ic_next, "Next video", player::skipToNext, 62);

        bottom = new LinearLayout(activity);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setPadding(dp(8), dp(4), dp(8), dp(2));
        bottom.setBackground(gradient(false));
        FrameLayout.LayoutParams botParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(65), Gravity.BOTTOM);
        root.addView(bottom, botParams);

        time = new TextView(activity);
        time.setTextColor(Color.WHITE);
        time.setTextSize(12);
        time.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        time.setText("0:00 / --:--");
        bottom.addView(time, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(23)));

        seek = new SeekBar(activity);
        seek.setMax(1000);
        seek.setProgressTintList(ColorStateList.valueOf(0xFFFF2020));
        seek.setThumbTintList(ColorStateList.valueOf(0xFFFF2020));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xCCDDDDDD));
        seek.setContentDescription("Seek video. Drag to scrub");
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                tracking = true;
                handler.removeCallbacks(dismiss);
                if (scrubPreviews != null)
                    scrubPreviews.showAt(Math.round(player.getDurationMs()
                            * bar.getProgress()/1000d));
            }
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) {
                    long duration = Math.max(0L, player.getDurationMs());
                    long at = Math.round(duration * value / 1000d);
                    String chapter = chapterTitle(at);
                    time.setText(duration > 0 ? format(at) + " / " + format(duration) +
                            (chapter == null ? "" : "   ·   " + chapter) : unknownDurationLabel());
                    if (scrubPreviews != null) scrubPreviews.showAt(at);
                }
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                long duration = player.getDurationMs();
                if (duration > 0) player.setPositionMs(Math.round(duration * bar.getProgress() / 1000d));
                tracking = false;
                if (scrubPreviews != null) scrubPreviews.endDrag();
                scheduleDismiss();
            }
        });
        FrameLayout timeline = new FrameLayout(activity);
        timeline.addView(seek, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sponsorMarkers = new MobileSponsorMarkersView(activity, seek);
        timeline.addView(sponsorMarkers, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Markings do not intercept touch, and are drawn over the native seekbar.
        sponsorMarkers.setClickable(false);
        bottom.addView(timeline, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(37)));
        scrubPreviews = new MobileScrubPreview(activity, player, root);
        seek.setOnTouchListener(new View.OnTouchListener() {
            float downY;
            boolean expandedThisGesture;
            @Override public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downY = event.getY();
                    expandedThisGesture = false;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                        && !expandedThisGesture && downY - event.getY() > dp(32)) {
                    expandedThisGesture = true;
                    long duration = Math.max(0L,player.getDurationMs());
                    if (duration > 0) scrubPreviews.showFilmstrip(
                            Math.round(duration*seek.getProgress()/1000d),player::setPositionMs);
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    expandedThisGesture = false;
                }
                // Return false to retain genuine Android SeekBar thumb handling.
                return false;
            }
        });

        // Always-accessible fullscreen and portrait restore, including on
        // compact mobile video frames where the top toolbar is hidden.
        fullscreen = button(R.drawable.mobile_ic_fullscreen, "Enter fullscreen", 54);
        FrameLayout.LayoutParams fullscreenPos = new FrameLayout.LayoutParams(
                dp(54), dp(54), Gravity.END | Gravity.BOTTOM);
        fullscreenPos.rightMargin = dp(10);
        fullscreenPos.bottomMargin = dp(29);
        root.addView(fullscreen, fullscreenPos);
        fullscreen.setOnLongClickListener(v -> { showDisplay(); return true; });
        fullscreen.setOnClickListener(v -> {
            activity.toggleMobileFullscreen();
            scheduleDismiss();
        });

        // Draw above the video and transport without intercepting touch.
        // It is invisible except for a short ±10s double-tap animation.
        seekFeedback = new MobileDoubleTapSeekFeedback(activity);
        root.addView(seekFeedback, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        gestureStatus = new TextView(activity);
        gestureStatus.setTextColor(Color.WHITE);
        gestureStatus.setTextSize(14);
        gestureStatus.setGravity(Gravity.CENTER);
        gestureStatus.setPadding(dp(14),dp(8),dp(14),dp(8));
        gestureStatus.setBackground(circle());
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        statusParams.topMargin = dp(8);
        root.addView(gestureStatus, statusParams);
        gestureStatus.setVisibility(View.GONE);

        unlockControls = new TextView(activity);
        unlockControls.setText("Unlock controls");
        unlockControls.setContentDescription("Unlock player touch controls");
        unlockControls.setTextColor(Color.WHITE);
        unlockControls.setTextSize(14);
        unlockControls.setGravity(Gravity.CENTER);
        unlockControls.setPadding(dp(16), 0, dp(16), 0);
        unlockControls.setBackground(circle());
        FrameLayout.LayoutParams unlockParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        unlockParams.topMargin = dp(8);
        root.addView(unlockControls, unlockParams);
        unlockControls.setVisibility(View.GONE);
        unlockControls.setOnClickListener(v -> setControlsLocked(false));

        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,orr,ob)-> resize(r-l,b-t));
        resize(container.getWidth(), container.getHeight());
        handler.post(progressTick);
        scheduleDismiss();
    }

    private static void cancelGesture(GestureDetector detector, MotionEvent event) {
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        detector.onTouchEvent(cancel);
        cancel.recycle();
    }

    private void applyZoom(int percent) {
        zoomPercent = MobilePlayerGesturePolicy.clampZoom(percent);
        player.setZoomPercents(zoomPercent);
    }

    private void showGestureStatus(String text, boolean autoHide) {
        if (gestureStatus == null) return;
        handler.removeCallbacks(hideGestureStatus);
        gestureStatus.setText(text);
        gestureStatus.setVisibility(View.VISIBLE);
        if (autoHide) handler.postDelayed(hideGestureStatus, 1100L);
    }

    private void finishHold() {
        if (!holdActive) return;
        holdActive = false;
        player.setSpeed(speedBeforeHold);
        hideGestureStatus.run();
        scheduleDismiss();
    }

    private void setControlsLocked(boolean lock) {
        finishHold();
        controlsLocked = lock;
        if (unlockControls != null) unlockControls.setVisibility(lock ? View.VISIBLE : View.GONE);
        if (lock) seeks.reset();
        setVisible(!lock);
        root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private float[] bottomRightPipDestination() {
        // v7.5 measured the player Activity's decor bounds. Those can shrink
        // to the player row as the system starts PiP. The destination must
        // instead use the PHYSICAL PHONE DISPLAY, including the whole page
        // below the video, not the height of its 16:9 player window.
        Point screenSize = new Point();
        activity.getWindowManager().getDefaultDisplay().getRealSize(screenSize);
        int bottomSystemInset = 0;
        View decor = activity.getWindow().getDecorView();
        WindowInsets insets = decor.getRootWindowInsets();
        if (insets != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                bottomSystemInset = insets.getInsetsIgnoringVisibility(
                        WindowInsets.Type.navigationBars()).bottom;
            } else if (Build.VERSION.SDK_INT >= 23) {
                bottomSystemInset = insets.getStableInsetBottom();
            }
        }
        int[] playerPosition = new int[2];
        videoContainer.getLocationOnScreen(playerPosition);
        return MobilePipMorphGeometry.target(
                screenSize.x, screenSize.y, bottomSystemInset,
                playerPosition[0], playerPosition[1],
                videoContainer.getWidth(), videoContainer.getHeight(),
                activity.getResources().getDisplayMetrics().density);
    }

    private void liftVideoAboveWatchPage() {
        // The description/related-video panel draws AFTER the video in the
        // vertical LinearLayout. Without elevation, it covers the entire
        // bottom-screen part of the morph so the thumbnail seems confined
        // to the original video frame. Keep all ancestors unclipped.
        android.view.ViewParent parent = videoContainer.getParent();
        while (parent instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) parent;
            group.setClipChildren(false);
            group.setClipToPadding(false);
            parent = group.getParent();
        }
        videoContainer.setElevation(dp(32));
    }

    /** Called when Android has taken over rendering the real PiP surface. */
    void finishPipHandoff() {
        finishHold();
        controlsLocked = false;
        if (unlockControls != null) unlockControls.setVisibility(View.GONE);
        hideGestureStatus.run();
        videoContainer.animate().cancel();
        videoContainer.setTranslationX(0f);
        videoContainer.setTranslationY(0f);
        videoContainer.setScaleX(1f);
        videoContainer.setScaleY(1f);
        videoContainer.setElevation(0f);
        videoContainer.setPivotX(videoContainer.getWidth() / 2f);
        videoContainer.setPivotY(videoContainer.getHeight() / 2f);
    }

    /**
     * Native PiP expansion and orientation switches must NEVER run an
     * extra ViewPropertyAnimator on the whole video/TextureView hierarchy.
     * A pending GPU transform can retain an old buffer; Android's task
     * switcher or a user touch then forces the apparent "unfreeze".
     *
     * Keep the existing gesture morph on entry and the bounce-back animation
     * for an aborted finger drag; only settled window transitions snap.
     */
    void clearTransitionTransformImmediately() {
        draggingToPip = false;
        videoContainer.animate().cancel();
        videoContainer.clearAnimation();
        videoContainer.setTranslationX(0f);
        videoContainer.setTranslationY(0f);
        videoContainer.setScaleX(1f);
        videoContainer.setScaleY(1f);
        videoContainer.setElevation(0f);
        videoContainer.setPivotX(videoContainer.getWidth() / 2f);
        videoContainer.setPivotY(videoContainer.getHeight() / 2f);
        videoContainer.setLayerType(View.LAYER_TYPE_NONE, null);
        videoContainer.requestLayout();
        videoContainer.invalidate();
    }

    void resetPipTransform() {
        videoContainer.animate().cancel();
        videoContainer.animate().translationX(0f).translationY(0f)
                .scaleX(1f).scaleY(1f)
                .setDuration(260)
                .setInterpolator(new OvershootInterpolator(.65f))
                .withEndAction(() -> {
                    videoContainer.setElevation(0f);
                    videoContainer.setPivotX(videoContainer.getWidth() / 2f);
                    videoContainer.setPivotY(videoContainer.getHeight() / 2f);
                })
                .start();
    }

    // YouTube-style navigation hierarchy with live options from the actual
    // ExoPlayer tracks, not hard-coded '4K/1080p' choices that may not exist.
    void openSettings() { if (!controlsLocked) showOptions(); }

    private void showOptions() {
        FormatItem selected = player.getVideoFormat();
        String quality = selected != null && selected.getHeight() > 0 && selected.getHeight() < 10000
                ? selected.getHeight() + "p" : "Auto";
        String captions = "Off";
        List<FormatItem> tracks = player.getSubtitleFormats();
        if (tracks != null) for (FormatItem track : tracks)
            if (track != null && track.isSelected() && track.getLanguage() != null)
                captions = track.getLanguage();
        showSheet("Playback settings", null,
                new String[]{"Quality    ·    " + quality + "   ›", "Playback speed    ·    " +
                        String.format(Locale.getDefault(), "%.2f×", player.getSpeed()) + "   ›",
                        "Captions    ·    " + captions + "   ›", "When video ends    ·    " + END[MobileEnd.read(activity)] + "   ›",
                        "Fullscreen    ·    " + DIRECTION[option("direction")] + "   ›", "Lock screen", "More   ›"},
                new Runnable[]{this::showQuality, this::showSpeeds, this::showCaptions, this::showEnd, this::showDisplay,
                        () -> setControlsLocked(true), this::showAdvancedOptions});
    }

    /** The provider may offer several bitrates for each audio language.
     * Keep the language list distinct from individual encoding options.
     */
    private List<FormatItem> mobileAudioFormats() {
        List<FormatItem> source = player.getAudioFormats();
        ArrayList<FormatItem> result = new ArrayList<>();
        if (source != null) for (FormatItem track : source) {
            if (track != null && track.getType() == FormatItem.TYPE_AUDIO &&
                    track.getTrack() != null && track.getTrack().format != null)
                result.add(track);
        }
        return result;
    }

    private String audioLabel(FormatItem item) {
        com.google.android.exoplayer2.Format format = item.getTrack() != null
                ? item.getTrack().format : null;
        return format != null ? format.label : null;
    }

    private String audioGroupKey(FormatItem item) {
        return MobileAudioTrackPolicy.groupKey(item.getLanguage(), audioLabel(item),
                item.getFormatId());
    }

    private int audioBitrate(FormatItem item) {
        return item.getTrack() != null && item.getTrack().format != null
                ? Math.max(0, item.getTrack().format.bitrate) : 0;
    }

    private static boolean originalTrack(FormatItem track) {
        return MobileAudioTrackPolicy.original(track.getLanguage(),
                track.getTrack() != null && track.getTrack().format != null ?
                        track.getTrack().format.label : null, track.getFormatId());
    }

    private MobileLanguageOrder languageOrder(List<FormatItem> tracks) {
        String source = null;
        for (FormatItem track : tracks) {
            if (originalTrack(track)) { source = track.getLanguage(); break; }
        }
        String history = privateLanguageSession ? "" :
                MobileProfile.prefs(activity).getString("language_samples", "");
        return new MobileLanguageOrder(source, history);
    }

    private boolean privateLanguageSession = true;
    private long languagePosition, languagePlayed;

    private void sampleLanguages(long position, boolean playing) {
        if (privateLanguageSession) return;
        long delta = position - languagePosition;
        languagePosition = position;
        if (!playing || delta <= 0 || delta >= 2500) return;
        languagePlayed += delta;
        if (languagePlayed < 10000) return;
        // Count the initial view, then one observation per minute of playback.
        languagePlayed = -50000;
        if (!MobileProfile.key().equals(profileKey)) return;
        android.content.SharedPreferences prefs = MobileProfile.prefs(activity);
        if (!prefs.getBoolean("history_enabled",true)) return;
        String audio = null, cc = null;
        for (FormatItem track : mobileAudioFormats())
            if (track.isSelected()) { audio = track.getLanguage(); break; }
        List<FormatItem> captions = player.getSubtitleFormats();
        if (captions != null) for (FormatItem track : captions)
            if (track != null && !track.isDefault() && track.isSelected()) {
                cc = track.getLanguage(); break;
            }
        String old = prefs.getString("language_samples","");
        String next = MobileLanguageOrder.observe(old,audio,cc);
        if (!old.equals(next)) prefs.edit().putString("language_samples",next).apply();
    }

    private void showAudioLanguage() {
        List<FormatItem> tracks = mobileAudioFormats();
        if (tracks.isEmpty()) {
            android.widget.Toast.makeText(activity, "No selectable audio tracks",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        LinkedHashMap<String, FormatItem> groups = new LinkedHashMap<>();
        for (FormatItem track : tracks) {
            String key = audioGroupKey(track);
            FormatItem previous = groups.get(key);
            if (previous == null || (track.isSelected() && !previous.isSelected()) ||
                    (!previous.isSelected() && audioBitrate(track) > audioBitrate(previous)))
                groups.put(key, track);
        }
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        MobileLanguageOrder order = languageOrder(tracks);
        ArrayList<FormatItem> ranked = new ArrayList<>(groups.values());
        Collections.sort(ranked, (a,b) -> {
            int role = Boolean.compare(originalTrack(b),originalTrack(a));
            return role != 0 ? role : order.compare(a.getLanguage(),b.getLanguage());
        });
        for (FormatItem track : ranked) {
            String label = MobileAudioTrackPolicy.displayLanguage(
                    track.getLanguage(), audioLabel(track), track.getFormatId());
            boolean selected = false;
            for (FormatItem variant : tracks) {
                if (audioGroupKey(variant).equals(audioGroupKey(track)) && variant.isSelected()) {
                    selected = true;
                    break;
                }
            }
            if (selected) label += "   ✓";
            labels.add(label);
            actions.add(() -> {
                mOriginalAudioApplied = true; // honor manual language choice
                player.setFormat(track);
            });
        }
        showSheet("Audio language",
                "One entry per language or original/dubbed variant; choose bitrate separately",
                labels.toArray(new String[0]), actions.toArray(new Runnable[0]));
    }

    private void showAudioQuality() {
        List<FormatItem> tracks = mobileAudioFormats();
        if (tracks.isEmpty()) {
            android.widget.Toast.makeText(activity, "Audio quality unavailable",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        FormatItem selected = null;
        for (FormatItem track : tracks) if (track.isSelected()) {selected = track; break;}
        if (selected == null) selected = tracks.get(0);
        final String key = audioGroupKey(selected);
        ArrayList<FormatItem> choices = new ArrayList<>();
        for (FormatItem track : tracks)
            if (audioGroupKey(track).equals(key)) choices.add(track);
        Collections.sort(choices, (a,b) -> Integer.compare(audioBitrate(b), audioBitrate(a)));
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        for (FormatItem track : choices) {
            com.google.android.exoplayer2.Format format = track.getTrack().format;
            String codec = format.sampleMimeType != null ? format.sampleMimeType
                    .replace("audio/", "") : "Audio";
            String bitrate = format.bitrate > 0
                    ? Math.round(format.bitrate / 1000f) + " kbps" : "Auto bitrate";
            String channels = format.channelCount > 2
                    ? " · " + format.channelCount + " channels" : "";
            labels.add(bitrate + " · " + codec + channels +
                    (track.isSelected() ? "   ✓" : ""));
            actions.add(() -> {
                mOriginalAudioApplied = true;
                player.setFormat(track);
            });
        }
        showSheet("Audio quality",
                "Audio encoding only · " + MobileAudioTrackPolicy.displayLanguage(
                        selected.getLanguage(), audioLabel(selected), selected.getFormatId()),
                labels.toArray(new String[0]), actions.toArray(new Runnable[0]));
    }

    private void preferOriginalAudioOnce() {
        if (mOriginalAudioApplied) return;
        List<FormatItem> tracks = mobileAudioFormats();
        if (tracks.isEmpty()) return;
        FormatItem best = null;
        for (FormatItem track : tracks) {
            if (MobileAudioTrackPolicy.original(track.getLanguage(), audioLabel(track),
                    track.getFormatId()) &&
                    (best == null || audioBitrate(track) > audioBitrate(best)))
                best = track;
        }
        if (best != null) {
            mOriginalAudioApplied = true;
            if (!best.isSelected()) player.setFormat(best);
        } else if (android.os.SystemClock.uptimeMillis() -
                mAudioMetadataWaitingSince > 6000) {
            // The source did not identify an original track. Do not make up
            // an original language or switch randomly to a different dub.
            mOriginalAudioApplied = true;
        }
    }

    private void showAdvancedOptions() {
        long timer = MobileSleepTimer.remainingMs();
        showSheet("More settings", null,
                new String[]{"Back button    ·    " + (activity.backToPip() ? "Minimise to PiP" : "Close video"),
                        "Sleep timer    ·    " + (timer > 0 ? format(timer) : "Off") + "   ›",
                        "Audio track   ›", "Screen zoom    ·    " + zoomPercent + "%   ›",
                        "Audio quality   ›", "Chapters   ›", "Background audio",
                        "Minimise to system PiP", "SponsorBlock settings   ›",
                        "Video information", "Copy playback diagnostics"},
                new Runnable[]{() -> { activity.toggleBackToPip(); showAdvancedOptions(); },
                        this::showSleepTimer, this::showAudioLanguage, this::showZoom,
                        this::showAudioQuality, this::showChapters, activity::startMobileBackgroundAudio,
                        () -> activity.enterMobilePip(false),
                        () -> com.liskovsoft.smartyoutubetv2.common.app.presenters.settings
                                .SponsorBlockSettingsPresenter.instance(activity).show(),
                        () -> runAction(R.id.action_info), activity::copyMobileVideoDiagnostics});
    }

    private void showChapters() {
        if (chapterVideos.isEmpty()) {
            android.widget.Toast.makeText(activity,
                    "This video has no chapters",android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = new String[chapterVideos.size()];
        Runnable[] actions = new Runnable[chapterVideos.size()];
        for (int i=0;i<chapterVideos.size();i++) {
            Video chapter = chapterVideos.get(i);
            labels[i] = format(chapter.startTimeMs) + "  " + chapter.getTitleFull();
            actions[i] = () -> player.setPositionMs(chapter.startTimeMs);
        }
        showSheet("Chapters", "Jump to a chapter", labels, actions);
    }


    private void showQuality() {
        FormatItem selected = player.getVideoFormat();
        String current = selected != null && selected.getHeight() > 0
                && selected.getHeight() < 10000 ? selected.getHeight() + "p" : "Auto";
        showSheet("Quality", "Current: " + current,
                new String[]{"Auto (recommended)", "Higher picture quality",
                        "Data saver", "Advanced"},
                new Runnable[]{
                        () -> player.setFormat(FormatItem.VIDEO_AUTO),
                        () -> chooseQuality(true),
                        () -> chooseQuality(false),
                        this::showAdvancedQuality
                });
    }

    private List<FormatItem> availableVideoFormats() {
        List<FormatItem> all = player.getVideoFormats();
        ArrayList<FormatItem> result = new ArrayList<>();
        if (all != null) for (FormatItem track : all) {
            if (track != null && track.getHeight() > 0
                    && track.getWidth() > 0 && track.getHeight() < 10000) result.add(track);
        }
        Collections.sort(result, (left, right) -> {
            int byHeight = Integer.compare(right.getHeight(), left.getHeight());
            return byHeight != 0 ? byHeight :
                    Float.compare(right.getFrameRate(), left.getFrameRate());
        });
        return result;
    }

    private void chooseQuality(boolean high) {
        List<FormatItem> tracks = availableVideoFormats();
        if (tracks.isEmpty()) {
            android.widget.Toast.makeText(activity, "Quality options unavailable for this video",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        player.setFormat(tracks.get(high ? 0 : tracks.size() - 1));
    }

    private void showAdvancedQuality() {
        List<FormatItem> tracks = availableVideoFormats();
        LinkedHashMap<String,FormatItem> distinct = new LinkedHashMap<>();
        for (FormatItem track : tracks) {
            int height = track.getHeight();
            int frameRate = Math.round(track.getFrameRate());
            String label = height + "p" + (frameRate > 30 ? frameRate : "");
            if (!distinct.containsKey(label)) distinct.put(label,track);
        }
        if (distinct.isEmpty()) {
            android.widget.Toast.makeText(activity, "No video resolutions reported",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = distinct.keySet().toArray(new String[0]);
        Runnable[] actions = new Runnable[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final FormatItem chosen = distinct.get(labels[i]);
            actions[i] = () -> player.setFormat(chosen);
        }
        showSheet("Advanced · Quality", "Choose available video resolution", labels, actions);
    }

    private void showSpeeds() {
        final float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] labels = new String[speeds.length + 1];
        Runnable[] actions = new Runnable[speeds.length + 1];
        for (int i=0;i<speeds.length;i++) {
            final float value = speeds[i];
            labels[i] = (value == 1f ? "Normal" : value + "×")
                    + (Math.abs(player.getSpeed()-value)<0.01f ? "  ✓" : "");
            actions[i] = () -> player.setSpeed(value);
        }
        labels[speeds.length] = "Custom speed…";
        actions[speeds.length] = this::showCustomSpeed;
        showSheet("Playback speed", null, labels, actions);
    }

    private void showCustomSpeed() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(22), dp(12), dp(22), dp(12));
        TextView value = new TextView(activity);
        value.setGravity(Gravity.CENTER);
        value.setTextSize(24);
        content.addView(value);
        SeekBar slider = new SeekBar(activity);
        slider.setMax(55);
        slider.setProgress(Math.max(0, Math.min(55, Math.round((player.getSpeed() - .25f) / .05f))));
        value.setText(String.format(Locale.US, "%.2f×", .25f + slider.getProgress() * .05f));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                value.setText(String.format(Locale.US, "%.2f×", .25f + progress * .05f));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        content.addView(slider);
        new AlertDialog.Builder(activity).setTitle("Custom playback speed")
                .setView(content).setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", (dialog, which) ->
                        player.setSpeed(.25f + slider.getProgress() * .05f)).show();
    }

    private void showSleepTimer() {
        long remaining = MobileSleepTimer.remainingMs();
        String status = remaining > 0L
                ? "Pauses playback in " + format(remaining) : "Pause playback after a chosen time";
        int[] times = {0, 10, 15, 30, 45, 60, 90};
        String[] labels = new String[times.length];
        Runnable[] actions = new Runnable[times.length];
        for (int i = 0; i < times.length; i++) {
            final int minutes = times[i];
            labels[i] = minutes == 0 ? "Off" : minutes + " minutes";
            actions[i] = () -> {
                MobileSleepTimer.start(minutes);
                showGestureStatus(minutes == 0 ? "Sleep timer off" :
                        "Sleep timer set • " + minutes + " min", true);
            };
        }
        showSheet("Sleep timer", status, labels, actions);
    }

    private static final String[] END = {"Play next", "Repeat current", "Stop"};
    private static final String[] DIRECTION = {"Auto", "Portrait", "Landscape"};
    private static final String[] FRAME = {"Auto", "Fit", "Fill"};

    private int option(String key) {
        int value = activity.getSharedPreferences("mobile_navigation",0).getInt(key,0);
        return value >= 0 && value <= 2 ? value : 0;
    }

    private void showEnd() {
        String[] labels = END.clone();
        int current = MobileEnd.read(activity);
        labels[current] += "   ✓";
        showSheet("When video ends", "Applies to videos and Shorts", labels,
                new Runnable[]{() -> MobileEnd.save(activity,MobileEnd.NEXT),
                        () -> MobileEnd.save(activity,MobileEnd.LOOP),
                        () -> MobileEnd.save(activity,MobileEnd.STOP)});
    }

    private void showDisplay() {
        String[] labels = new String[6];
        Runnable[] actions = new Runnable[6];
        for (int i = 0; i < 6; i++) {
            final int value = i % 3;
            final String key = i < 3 ? "direction" : "framing";
            labels[i] = (i < 3 ? "Orientation   ·   " + DIRECTION[value] : "Frame   ·   " + FRAME[value])
                    + (option(key) == value ? "   ✓" : "");
            actions[i] = () -> {
                activity.getSharedPreferences("mobile_navigation",0).edit().putInt(key,value).apply();
                applyZoom(100);
                activity.applyMobileDisplay();
            };
        }
        showSheet("Fullscreen", "Auto follows the source. Fill crops the edges.", labels, actions);
    }

    private void showZoom() {
        showSheet("Screen zoom", "Pinch the video to adjust zoom",
                new String[]{"Fit video (100%)", "125%", "150%", "200%"},
                new Runnable[]{() -> applyZoom(100), () -> applyZoom(125),
                        () -> applyZoom(150), () -> applyZoom(200)});
    }

    private void showCaptions() {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        MobileLanguageOrder order = languageOrder(mobileAudioFormats());
        ArrayList<FormatItem> ranked = new ArrayList<>();
        List<FormatItem> tracks = player.getSubtitleFormats();
        if (tracks != null) for (FormatItem track : tracks)
            if (track != null && !track.isDefault() && !TextUtils.isEmpty(track.getLanguage()))
                ranked.add(track);
        Collections.sort(ranked,(a,b) -> order.compare(a.getLanguage(),b.getLanguage()));
        boolean enabled = false;
        for (FormatItem track : ranked) {
            String language = track.getLanguage();
            String name = MobileLanguageOrder.display(language);
            if (order.isSource(language)) name += " · Original language";
            if (track.isSelected()) { name += "   ✓"; enabled = true; }
            labels.add(name);
            actions.add(() -> player.setFormat(track));
        }
        labels.add(enabled ? "Off" : "Off   ✓");
        actions.add(() -> player.setFormat(FormatItem.SUBTITLE_NONE));
        showSheet("Captions", null,
                labels.toArray(new String[0]), actions.toArray(new Runnable[0]));
    }

    private void showSheet(String title, String subtitle, String[] labels, Runnable[] actions) {
        if (released || activity.isFinishing()) return;
        Dialog sheet = new Dialog(activity);
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(16),dp(10),dp(16),dp(14));
        GradientDrawable sheetBackground = new GradientDrawable();
        sheetBackground.setColor(0xFF101113);
        int corner = dp(24);
        sheetBackground.setCornerRadii(new float[]{corner,corner,corner,corner,0,0,0,0});
        layout.setBackground(sheetBackground);
        View handle = new View(activity);
        GradientDrawable grip = new GradientDrawable();
        grip.setCornerRadius(dp(2));
        grip.setColor(0xFF555659);
        handle.setBackground(grip);
        LinearLayout.LayoutParams gripSize = new LinearLayout.LayoutParams(dp(40),dp(4));
        gripSize.gravity = Gravity.CENTER_HORIZONTAL;
        layout.addView(handle,gripSize);
        LinearLayout sheetHeader = new LinearLayout(activity);
        sheetHeader.setGravity(Gravity.CENTER_VERTICAL);
        layout.addView(sheetHeader,new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,dp(52)));
        Runnable parentSheet = title.startsWith("Advanced · Quality") ? this::showQuality :
                ("Audio quality".equals(title) || "Screen zoom".equals(title) ||
                 "Sleep timer".equals(title) || "Audio language".equals(title) || "Chapters".equals(title)) ? this::showAdvancedOptions : this::showOptions;
        if (!"Playback settings".equals(title)) {
            sheet.setOnKeyListener((dialog, key, event) -> {
                if (key != android.view.KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == android.view.KeyEvent.ACTION_UP && !event.isCanceled()) {
                    sheet.dismiss();
                    parentSheet.run();
                }
                return true;
            });
            TextView back = new TextView(activity);
            back.setText("‹");
            back.setTextSize(32);
            back.setTextColor(Color.WHITE);
            back.setGravity(Gravity.CENTER);
            back.setContentDescription("Back to Settings");
            sheetHeader.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
            back.setOnClickListener(v -> {
                sheet.dismiss();
                parentSheet.run();
            });
        }
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(19);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headingParams = new LinearLayout.LayoutParams(
                0,ViewGroup.LayoutParams.MATCH_PARENT,1f);
        headingParams.setMarginStart(dp(6));
        sheetHeader.addView(heading,headingParams);
        TextView close = new TextView(activity);
        close.setText("×");
        close.setTextSize(28);
        close.setGravity(Gravity.CENTER);
        close.setTextColor(Color.WHITE);
        close.setContentDescription("Close player Settings");
        sheetHeader.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));
        close.setOnClickListener(v -> sheet.dismiss());
        if (subtitle != null) {
            TextView detail = new TextView(activity);
            detail.setText(subtitle);
            detail.setTextColor(0xFFCCCCCC);
            detail.setTextSize(13);
            detail.setPadding(dp(8),0,dp(8),dp(10));
            layout.addView(detail);
        }
        ScrollView scroller = new ScrollView(activity);
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroller.addView(rows);
        for (int i=0;i<labels.length;i++) {
            final Runnable action = actions[i];
            TextView row = new TextView(activity);
            String label = labels[i];
            int icon = label.startsWith("Quality") ? R.drawable.soky_quality :
                    label.startsWith("Playback speed") ? R.drawable.soky_speed :
                    label.startsWith("Captions") ? R.drawable.soky_cc :
                    label.startsWith("Lock screen") ? R.drawable.soky_lock :
                    label.startsWith("When video ends") ? R.drawable.soky_loop :
                    label.startsWith("Sleep timer") ? R.drawable.soky_moon :
                    label.startsWith("More   ") ? R.drawable.mobile_ic_settings :
                    label.startsWith("Minimise") ? R.drawable.mobile_ic_pip : 0;
            if (icon != 0) {
                android.graphics.drawable.Drawable glyph = activity.getDrawable(icon).mutate();
                glyph.setTint(Color.WHITE);
                glyph.setBounds(0,0,dp(23),dp(23));
                row.setCompoundDrawablesRelative(glyph,null,null,null);
                row.setCompoundDrawablePadding(dp(20));
            }
            row.setText(label);
            row.setTextColor(labels[i].contains("✓") ? 0xFF64D4C5 : Color.WHITE);
            row.setBackground(com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileAppearance
                    .ripple(activity, Color.TRANSPARENT, 12));
            row.setTextSize(16);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14),dp(8),dp(14),dp(8));
            row.setMinHeight(dp(52));
            rows.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOnClickListener(v -> {
                sheet.dismiss();
                action.run();
                scheduleDismiss();
            });
        }
        layout.addView(scroller);
        sheet.setContentView(layout);
        if (sheet.getWindow() != null) {
            sheet.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            sheet.getWindow().setGravity(Gravity.BOTTOM);
            sheet.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            float availableHeightDp = activity.getResources().getConfiguration().screenHeightDp;
            int max = Math.max(dp(96),Math.round(availableHeightDp *
                    activity.getResources().getDisplayMetrics().density * .72f)
                    - dp(subtitle == null ? 60 : 92));
            scroller.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.max(dp(52),Math.min(dp(labels.length*54),max))));
        }
        sheet.show();
        if (sheet.getWindow() != null) {
            sheet.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            sheet.getWindow().setGravity(Gravity.BOTTOM);
        }
    }

    private boolean runAction(int id) {
        player.mobileAction(id);
        return true;
    }

    private String format(long millis) {
        long seconds = Math.max(0, millis / 1000);
        if (seconds >= 3600) return String.format(Locale.US, "%d:%02d:%02d",
                seconds/3600, seconds/60%60, seconds%60);
        return String.format(Locale.US, "%d:%02d", seconds/60, seconds%60);
    }

    void setSponsorSegments(List<SeekBarSegment> segments) {
        sponsorMarkerSignature = Long.MIN_VALUE;
        sponsorMarkers.updateSegments(segments);
    }

    /** Sync asynchronously loaded SponsorBlock categories after duration resolves.
     * Prevents stale segments and avoids invalidating the seekbar every tick.
     */
    private void refreshSponsorMarkers(long duration) {
        if (duration <= 0) return;
        List<SeekBarSegment> source = player.getMobileSponsorSegmentsForDuration(duration);
        long signature = 1125899906842597L;
        for (SeekBarSegment segment : source) {
            if (segment == null) continue;
            signature = signature * 31 + Float.floatToIntBits(segment.startProgress);
            signature = signature * 31 + Float.floatToIntBits(segment.endProgress);
            signature = signature * 31 + segment.color;
        }
        if (signature != sponsorMarkerSignature) {
            sponsorMarkerSignature = signature;
            // A temporary empty response must not erase original colour markers
            // while the SponsorBlock request is still completing.
            if (!source.isEmpty())
                sponsorMarkers.updateTrustedSponsorSegments(source);
        }
    }
    void setChapters(List<Video> chapters) {
        chapterVideos.clear();
        if (chapters != null) chapterVideos.addAll(chapters);
        chapterMarkerDuration = -1;
        // Chapters may arrive before ExoPlayerController.setVideo(). Defer
        // timeline measurements until refresh() obtains a valid duration.
        sponsorMarkers.updateChapters(chapterVideos, 0L);
        if (scrubPreviews != null) scrubPreviews.setChapters(chapterVideos);
    }

    void onVideoChanged(Video video) {
        privateLanguageSession = video == null || video.incognito;
        languagePosition = languagePlayed = 0L;
        profileVideo = video;
        profileKey = MobileProfile.key();
        watchedMs = previousSample = 0L;
        finishHold();
        seeks.reset();
        if (controlsLocked) setControlsLocked(false);
        if (zoomPercent != 100) applyZoom(100);
        if (scrubPreviews != null) scrubPreviews.setVideo(video);
        chapterMarkerDuration = -1;
        sponsorMarkerSignature = Long.MIN_VALUE;
        mOriginalAudioApplied = false;
        mAudioMetadataWaitingSince = android.os.SystemClock.uptimeMillis();
        sponsorMarkers.updateSegments(java.util.Collections.emptyList());
    }

    private String chapterTitle(long position) {
        String title = null;
        for (Video chapter : chapterVideos) {
            if (chapter != null && chapter.startTimeMs <= position)
                title = chapter.getTitleFull();
        }
        return title;
    }


    void refresh() {
        if (released) return;
        MobileSleepTimer.check();
        activity.refreshMobileActions();
        preferOriginalAudioOnce();
        boolean playing = player.getPlayWhenReady();
        if (lastMediaPlaying == null || lastMediaPlaying != playing) {
            if (!playing && Boolean.TRUE.equals(lastMediaPlaying)) player.checkpointMobilePosition();
            lastMediaPlaying = playing;
            MobilePlaybackService.refresh();
        }
        play.setImageResource(playing ? R.drawable.mobile_ic_pause : R.drawable.mobile_ic_play);
        play.setContentDescription(playing ? "Pause video" : "Resume video");
        if (tracking) return;
        long duration = Math.max(0L, player.getDurationMs());
        long position = Math.max(0L, player.getPositionMs());
        long now = android.os.SystemClock.elapsedRealtime();
        if (playing && !holdActive && now - lastCheckpoint >= 8000L &&
                position > 0 && duration > 0 && player.isPlaying()) {
            lastCheckpoint = now;
            player.checkpointMobilePosition();
        }
        sampleLanguages(position,playing && player.isPlaying());
        if (profileVideo != null && !profileVideo.incognito) {
            long delta = position - previousSample;
            if (playing && delta > 0 && delta < 2500) watchedMs += delta;
            previousSample = position;
            if (watchedMs >= 10000 || (duration > 0 && watchedMs >= duration * .5)) {
                if (MobileProfile.key().equals(profileKey) &&
                        MobileProfile.prefs(activity).getBoolean("history_enabled", true))
                    MobileProfile.change(activity, "history", profileVideo, true);
                profileVideo = null;
            }
        }
        refreshSponsorMarkers(duration);
        if (scrubPreviews != null) scrubPreviews.refresh();
        if (duration != chapterMarkerDuration) {
            chapterMarkerDuration = duration;
            sponsorMarkers.updateChapters(chapterVideos,duration);
        }
        if (duration > 0) {
            seek.setEnabled(true);
            seek.setProgress((int) Math.min(1000d, position * 1000d / duration));
            String chapter = chapterTitle(position);
            time.setText(format(position) + " / " + format(duration)
                    + (chapter == null ? "" : "   ·   " + chapter));
            time.setSingleLine(true);
            time.setEllipsize(TextUtils.TruncateAt.END);
        } else {
            seek.setEnabled(false);
            seek.setProgress(0);
            time.setText(unknownDurationLabel());
        }
    }

    private String unknownDurationLabel() {
        Video current = player.getVideo();
        return current != null && current.isLive && !current.isUpcoming && !current.isLiveEnd
                ? "LIVE" : "0:00 / --:--";
    }

    void setFullscreenState(boolean landscape) {
        fullscreenMode = landscape;
        fullscreen.setImageResource(landscape
                ? R.drawable.mobile_ic_fullscreen_exit : R.drawable.mobile_ic_fullscreen);
        fullscreen.setContentDescription(landscape
                ? "Exit fullscreen" : "Enter fullscreen");
    }

    private void resize(int widthPx, int heightPx) {
        if (heightPx <= 0) return;
        boolean compact = MobileUi.compactTouchPlayer(heightPx /
                Math.max(0.1f, activity.getResources().getDisplayMetrics().density));
        top.setVisibility(visible && heightPx >= dp(152) ? View.VISIBLE : View.GONE);
        center.setVisibility(visible ? View.VISIBLE : View.GONE);
        bottom.setVisibility(visible ? View.VISIBLE : View.GONE);
        fullscreen.setVisibility(visible ? View.VISIBLE : View.GONE);
        // Avoid overlapping the seekbar on short embedded videos while
        // preserving the full 56dp minimum primary touch target.
        ViewGroup.LayoutParams centerParams = center.getLayoutParams();
        int centerHeight = dp(compact ? 58 : 74);
        if (centerParams.height != centerHeight) {
            centerParams.height = centerHeight;
            center.setLayoutParams(centerParams);
        }
        // Hide nonessential previous/next on very short embedded video frames.
        if (center.getChildCount() >= 3) {
            center.getChildAt(0).setVisibility(compact ? View.GONE : View.VISIBLE);
            center.getChildAt(2).setVisibility(compact ? View.GONE : View.VISIBLE);
            // Even on a compact embedded player, the play target remains
            // at least 56dp across. Keep the other buttons large on full video.
            for (int i = 0; i < center.getChildCount(); i++) {
                View child = center.getChildAt(i);
                ViewGroup.LayoutParams target = child.getLayoutParams();
                int size = dp(compact ? 56 : (i == 1 ? 70 : 62));
                if (target.width != size || target.height != size) {
                    target.width = size;
                    target.height = size;
                    child.setLayoutParams(target);
                }
            }
        }
        ViewGroup.LayoutParams params = bottom.getLayoutParams();
        int h = dp(compact ? 46 : 65);
        if (params.height != h) {
            params.height = h;
            bottom.setLayoutParams(params);
        }
        time.setVisibility(compact ? View.GONE : View.VISIBLE);
        if (scrubPreviews != null) scrubPreviews.resize();
    }

    void setVisible(boolean visible) {
        visible = visible && !controlsLocked;
        this.visible = visible;
        top.setVisibility(visible ? View.VISIBLE : View.GONE);
        center.setVisibility(visible ? View.VISIBLE : View.GONE);
        bottom.setVisibility(visible ? View.VISIBLE : View.GONE);
        fullscreen.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (visible) {
            resize(root.getWidth(), root.getHeight());
            refresh();
            scheduleDismiss();
        } else {
            handler.removeCallbacks(dismiss);
            if (scrubPreviews != null) scrubPreviews.hide();
        }
    }

    private void scheduleDismiss() {
        handler.removeCallbacks(dismiss);
        if (visible && !tracking && !released) handler.postDelayed(dismiss, 3200);
    }

    void resume() {
        if (released) return;
        running = true;
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
        scheduleDismiss();
    }

    void pause() {
        finishHold();
        if (controlsLocked) {
            controlsLocked = false;
            unlockControls.setVisibility(View.GONE);
            setVisible(false);
        }
        seeks.reset();
        running = false;
        handler.removeCallbacks(progressTick);
        handler.removeCallbacks(dismiss);
    }

    void release() {
        finishHold();
        released = true;
        handler.removeCallbacks(hideGestureStatus);
        handler.removeCallbacks(dismiss);
        handler.removeCallbacks(progressTick);
        if (scrubPreviews != null) scrubPreviews.release();
        if (seekFeedback != null) seekFeedback.release();
    }
}
