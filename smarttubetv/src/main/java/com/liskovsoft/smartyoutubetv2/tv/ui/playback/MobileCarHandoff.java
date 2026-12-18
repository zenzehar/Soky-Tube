package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

/** In-memory, one-use return from service-owned audio to the phone player. */
final class MobileCarHandoff {
    final MobileCarResumeState media;
    final boolean playWhenReady;

    MobileCarHandoff(MobileCarResumeState media, boolean playWhenReady) {
        this.media = media;
        this.playWhenReady = playWhenReady;
    }

}
