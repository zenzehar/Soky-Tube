package com.liskovsoft.smartyoutubetv2.common.app.models.playback;

import android.content.Context;

/** Independent of TV repeat modes, including the legacy Shorts loop. */
public final class MobileEnd {
    public static final int NEXT = 0, LOOP = 1, STOP = 2;
    private MobileEnd() {}
    public static int read(Context context) {
        int value = context.getSharedPreferences("mobile_navigation",0).getInt("on_end",NEXT);
        return value == LOOP || value == STOP ? value : NEXT;
    }
    public static void save(Context context, int value) {
        context.getSharedPreferences("mobile_navigation",0).edit().putInt("on_end",value).apply();
    }
    public static boolean different(String current, String candidate) {
        return candidate != null && !candidate.isEmpty() && !candidate.equals(current);
    }
}
