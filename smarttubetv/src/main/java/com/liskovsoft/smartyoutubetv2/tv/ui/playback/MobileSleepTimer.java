package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Process-wide elapsed-time timer: survives player activity recreation, PiP
 * and background playback, and does not keep an Activity or decoder alive. */
final class MobileSleepTimer {
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static long deadline;
    private static final Runnable EXPIRE = MobileSleepTimer::expire;

    private MobileSleepTimer() {}

    static void start(int minutes) {
        cancel();
        if (minutes <= 0) return;
        deadline = SystemClock.elapsedRealtime() + minutes * 60_000L;
        HANDLER.postDelayed(EXPIRE, minutes * 60_000L);
    }

    static void cancel() {
        HANDLER.removeCallbacks(EXPIRE);
        deadline = 0L;
    }

    static long remainingMs() {
        return deadline == 0L ? 0L : Math.max(0L, deadline - SystemClock.elapsedRealtime());
    }

    static void check() {
        if (deadline > 0L && remainingMs() == 0L) expire();
    }

    private static void expire() {
        if (deadline == 0L) return;
        long remaining = remainingMs();
        if (remaining > 0L) {
            HANDLER.removeCallbacks(EXPIRE);
            HANDLER.postDelayed(EXPIRE, remaining);
            return;
        }
        cancel();
        MobilePlaybackService.pauseForSleepTimer();
    }
}
