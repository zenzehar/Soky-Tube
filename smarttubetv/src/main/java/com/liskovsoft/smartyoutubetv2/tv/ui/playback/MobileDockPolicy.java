package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

final class MobileDockPolicy {
    static float scale(int w, int h, int screenWidth, int slotHeight) {
        return Math.min(1f, Math.min(screenWidth * .41f / Math.max(1,w),
                (float)slotHeight / Math.max(1,h)));
    }

    static boolean mayCheckpoint(boolean live, boolean privateSession, long position, long duration) {
        return !live && !privateSession && position > 0 && duration > 0 && position <= duration;
    }
}
