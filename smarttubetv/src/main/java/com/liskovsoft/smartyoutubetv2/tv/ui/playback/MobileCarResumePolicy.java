package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

/** Explicit user intent is mandatory for a headless Android Auto cold resume. */
final class MobileCarResumePolicy {
    private MobileCarResumePolicy() {}

    /** The host may use the stable browse row or the current metadata ID.
     * Never resolve arbitrary IDs/URLs supplied by a media-browser client. */
    static boolean matchesCurrentMedia(String requestedId, String currentVideoId) {
        return currentVideoId != null && currentVideoId.matches("[A-Za-z0-9_-]{11}")
                && ("now_playing_audio".equals(requestedId) || currentVideoId.equals(requestedId));
    }

    static boolean mayColdResume(boolean userPressedPlay,
            boolean phonePlayerOwnsSession, boolean savedPlayableVideo) {
        return userPressedPlay && !phonePlayerOwnsSession && savedPlayableVideo;
    }
}
