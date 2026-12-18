package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

final class MobilePipCrop {
    /** Center-crop letterboxing without extending the source outside the window. */
    static int[] fit(int width, int height, boolean portrait) {
        float ratio = portrait ? 9f/16 : 16f/9;
        int w = Math.min(width, Math.round(height * ratio));
        int h = Math.min(height, Math.round(width / ratio));
        int x = (width - w)/2, y = (height - h)/2;
        return new int[]{x,y,x+w,y+h};
    }
}
