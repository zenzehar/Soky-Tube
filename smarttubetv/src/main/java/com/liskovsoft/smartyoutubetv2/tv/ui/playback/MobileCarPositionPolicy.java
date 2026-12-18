package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

/** Pure position rules for Android Auto cold resume and checkpointing. */
final class MobileCarPositionPolicy {
    private MobileCarPositionPolicy() {}

    static long checkpointPosition(long savedPosition, long playerPosition,
            boolean timelineReady, boolean ended) {
        if (!timelineReady || playerPosition < 0) return Math.max(0, savedPosition);
        return ended ? 0 : playerPosition;
    }

    static long resumePosition(long savedPosition, long duration, boolean seekable, boolean live) {
        if (!seekable || live || savedPosition < 0) return 0;
        if (duration > 0 && savedPosition >= duration) return 0;
        return savedPosition;
    }
}
