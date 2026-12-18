package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

final class MobileCarRecovery {
    static boolean allowed(int attempts, boolean playing, boolean current, boolean released) {
        return attempts >= 0 && attempts < 2 && playing && current && !released;
    }
}
