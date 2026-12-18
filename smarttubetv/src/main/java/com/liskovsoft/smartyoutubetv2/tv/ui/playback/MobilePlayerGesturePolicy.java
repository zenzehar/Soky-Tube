package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

/** Pure policies shared by the mobile gestures and regression tests. */
final class MobilePlayerGesturePolicy {
    static final long BURST_TIMEOUT_MS = 900L;
    private long previousTarget = -1L, origin, lastTime;
    private int direction;

    long seek(long position, long duration, int side, long now) {
        boolean resumeBurst = previousTarget >= 0L && side == direction &&
                now >= lastTime && now - lastTime < BURST_TIMEOUT_MS;
        long from = resumeBurst ? previousTarget : position;
        if (!resumeBurst) origin = Math.max(0L, Math.min(position, duration));
        long result = MobileDoubleTapSeekPolicy.target(from, duration, side);
        if (result < 0L) { reset(); return -1L; }
        previousTarget = result;
        direction = side;
        lastTime = now;
        return result;
    }

    long distance() { return previousTarget < 0L ? 0L : Math.abs(previousTarget - origin); }
    void reset() { previousTarget = -1L; }

    static boolean isSwipeUp(float dx, float dy, float density) {
        return dy < -Math.max(1f, density) * 70f && -dy > Math.abs(dx) * 1.4f;
    }

    static int clampZoom(float percent) {
        return Math.max(100, Math.min(200, Math.round(percent / 5f) * 5));
    }

    static boolean canHold(float speed, boolean playing, boolean captured) {
        return playing && !captured && speed > 0f && speed < 2f;
    }
}
