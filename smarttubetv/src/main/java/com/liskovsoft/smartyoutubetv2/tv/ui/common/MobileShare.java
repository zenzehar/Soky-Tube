package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import com.liskovsoft.smartyoutubetv2.tv.R;

/** Only send after an explicit target selection. Never query unrelated apps. */
public final class MobileShare {
    private final Activity activity;
    private final Dialog dialog;
    private final String id;
    private final long seconds;
    private final Switch timestamp;

    public static void show(Context context,String id,long positionMs) {
        while (context instanceof ContextWrapper && !(context instanceof Activity))
            context = ((ContextWrapper)context).getBaseContext();
        if (!(context instanceof Activity) || id == null || !id.matches("[A-Za-z0-9_-]{11}")) return;
        new MobileShare((Activity)context,id,positionMs);
    }
    private int dp(int units) { return MobileUi.dp(activity,units); }
    private TextView label(String text,int sp) {
        TextView row = new TextView(activity);
        row.setText(text);
        row.setTextColor(Color.WHITE);
        row.setTextSize(sp);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }
    private Intent send() {
        return new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT,link());
    }
    private String link() {
        return "https://youtu.be/" + id + (timestamp.isChecked() ? "?t=" + seconds : "");
    }
    private void launch(ComponentName target) {
        try {
            activity.startActivity(target == null ? Intent.createChooser(send(),"Share video")
                    : send().setComponent(target));
            dialog.dismiss();
        } catch (ActivityNotFoundException | SecurityException failure) {
            if (target != null) launch(null);
            else Toast.makeText(activity,"No sharing app available",Toast.LENGTH_SHORT).show();
        }
    }
    private void action(LinearLayout parent,int icon,String name,Runnable run) {
        TextView row = label(name,17);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon,0,0,0);
        row.setCompoundDrawablePadding(dp(18));
        row.setPadding(dp(12),0,dp(12),0);
        row.setBackground(MobileAppearance.ripple(activity,Color.TRANSPARENT,14));
        row.setOnClickListener(v -> run.run());
        parent.addView(row,new LinearLayout.LayoutParams(-1,dp(59)));
    }
    private MobileShare(Activity a,String videoId,long positionMs) {
        activity = a;
        id = videoId;
        seconds = Math.max(0L,positionMs/1000);
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12),dp(10),dp(12),dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF090909);
        bg.setCornerRadius(dp(20));
        box.setBackground(bg);
        scroll.addView(box);
        View grip = new View(a);
        grip.setBackgroundColor(0xFF555555);
        LinearLayout.LayoutParams gripSize = new LinearLayout.LayoutParams(dp(38),dp(4));
        gripSize.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(grip,gripSize);
        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8),0,dp(8),0);
        TextView heading = label("Share",19);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(heading,new LinearLayout.LayoutParams(0,dp(56),1f));
        timestamp = new Switch(a);
        timestamp.setTextColor(Color.WHITE);
        timestamp.setText(android.text.format.DateUtils.formatElapsedTime(seconds) + "  ");
        timestamp.setContentDescription("Start at " + timestamp.getText());
        if (positionMs >= 0) header.addView(timestamp);
        box.addView(header);
        HorizontalScrollView apps = new HorizontalScrollView(a);
        apps.setHorizontalScrollBarEnabled(false);
        LinearLayout icons = new LinearLayout(a);
        apps.addView(icons);
        PackageManager pm = a.getPackageManager();
        Set<String> shown = new HashSet<>();
        ComponentName quick = null;
        for (ResolveInfo ri : pm.queryIntentActivities(send(),PackageManager.MATCH_DEFAULT_ONLY)) {
            ActivityInfo info = ri.activityInfo;
            if (info == null || !info.exported || a.getPackageName().equals(info.packageName)) continue;
            ComponentName component = new ComponentName(info.packageName,info.name);
            if (info.packageName.equals("com.samsung.android.app.sharelive") ||
                    (info.packageName.equals("com.google.android.gms") && info.name.contains("NearbyShare"))) {
                quick = component;
                continue;
            }
            if (!shown.add(info.packageName)) continue;
            TextView app = label(String.valueOf(ri.loadLabel(pm)),12);
            app.setMaxLines(2);
            app.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            app.setCompoundDrawablePadding(dp(8));
            Drawable image = ri.loadIcon(pm);
            if (image != null) image.setBounds(0,0,dp(52),dp(52));
            app.setCompoundDrawables(null,image,null,null);
            app.setOnClickListener(v -> launch(component));
            icons.addView(app,new LinearLayout.LayoutParams(dp(84),dp(108)));
        }
        if (!shown.isEmpty()) box.addView(apps);
        View divider = new View(a);
        divider.setBackgroundColor(0xFF333333);
        box.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        action(box,R.drawable.soky_copy,"Copy link",() -> {
            ClipboardManager cm = (ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Video link",link()));
            if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(a,"Link copied",Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });
        final ComponentName quickTarget = quick;
        if (quick != null) action(box,R.drawable.soky_share,"Quick Share",() -> launch(quickTarget));
        action(box,R.drawable.mobile_ic_more,quick == null ? "Quick Share and more apps" : "More apps",() -> launch(null));
        dialog.setContentView(scroll);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM);
            window.setLayout(-1,-2);
        }
    }
}
