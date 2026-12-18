package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;

/** Original Soky mobile palette. Applies only to the native phone views. */
public final class MobileAppearance {
    public static final int LIGHT = 0, DARK = 1, AMOLED = 2, SYSTEM = 3;
    public static final int BRAND = 0xFF087B73;
    private MobileAppearance() {}

    public static int mode(Context context) {
        return context.getSharedPreferences("mobile_appearance", Context.MODE_PRIVATE)
                .getInt("mode", AMOLED);
    }

    public static void choose(Context context, int mode) {
        if (mode >= LIGHT && mode <= SYSTEM)
            context.getSharedPreferences("mobile_appearance", Context.MODE_PRIVATE)
                    .edit().putInt("mode", mode).apply();
    }

    public static boolean dark(Context context) {
        int mode = mode(context);
        return mode == DARK || mode == AMOLED || (mode == SYSTEM &&
                (context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                        == Configuration.UI_MODE_NIGHT_YES);
    }

    public static int background(Context c) { return !dark(c) ? 0xFFFAFBFC : mode(c) == AMOLED ? Color.BLACK : 0xFF12191D; }
    public static int surface(Context c) { return dark(c) ? 0xFF1C1D20 : 0xFFE8EFF0; }
    public static int ink(Context c) { return dark(c) ? 0xFFF3F7F7 : 0xFF172629; }
    public static int muted(Context c) { return dark(c) ? 0xFFB8C8CA : 0xFF526567; }
    public static int accent(Context c) { return dark(c) ? 0xFF64D4C5 : 0xFF087B73; }
    public static int divider(Context c) { return dark(c) ? 0xFF354449 : 0xFFD9E3E4; }
    public static RippleDrawable ripple(Context c, int fill, float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(MobileUi.dp(c, radiusDp));
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(MobileUi.dp(c, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(dark(c) ? 0x25FFFFFF : 0x19000000), bg, mask);
    }
}
