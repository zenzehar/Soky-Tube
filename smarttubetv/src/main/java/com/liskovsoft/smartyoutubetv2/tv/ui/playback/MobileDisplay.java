package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

final class MobileDisplay {
    static boolean portrait(int mode, float ratio, boolean shorts) {
        if (mode != 0) return mode == 1;
        return ratio > 0 ? ratio <= 1f : shorts;
    }

    static boolean crop(int mode, float source, int width, int height) {
        if (mode != 0) return mode == 2;
        if (source <= 0 || width <= 0 || height <= 0) return false;
        float screen = (float) width / height;
        return Math.min(screen, source) >= .95f * Math.max(screen, source);
    }
}
