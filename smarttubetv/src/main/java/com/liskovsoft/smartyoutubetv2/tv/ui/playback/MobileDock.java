package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.content.Intent;

/** Restore browsing underneath the system PiP window without opening a second player. */
final class MobileDock {
    private MobileDock() {}

    static void showBrowse(PlaybackActivity activity) {
        // Browse is a singleInstance activity. Restore its existing task and
        // scroll position without navigating the pinned playback task.
        Class<?> browse = com.liskovsoft.smartyoutubetv2.tv.ui.browse.BrowseActivity.class;
        android.app.ActivityManager manager = (android.app.ActivityManager)
                activity.getSystemService(android.content.Context.ACTIVITY_SERVICE);
        if (manager != null) for (android.app.ActivityManager.AppTask task : manager.getAppTasks()) {
            try {
                android.app.ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (info != null && info.id != activity.getTaskId() && info.baseActivity != null &&
                        browse.getName().equals(info.baseActivity.getClassName())) {
                    task.moveToFront();
                    return;
                }
            } catch (RuntimeException staleTask) { /* Task removed during transition. */ }
        }
        activity.startActivity(new Intent(activity, browse).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK |
                Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }
}
