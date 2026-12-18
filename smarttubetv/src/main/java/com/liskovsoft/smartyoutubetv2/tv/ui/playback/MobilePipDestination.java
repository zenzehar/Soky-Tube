package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

/** Consume once after the system pins playback. Automatic Home/Recents PiP has no target. */
final class MobilePipDestination {
    static final int NONE = 0, BROWSE = 1, HOME = 2;
    private int pending;
    void begin(boolean fromDrag) { pending = fromDrag ? BROWSE : HOME; }
    void clear() { pending = NONE; }
    int consume(boolean pinned, boolean finishing) {
        if (finishing) clear();
        if (!pinned) return NONE;
        int result = pending;
        clear();
        return result;
    }
}
