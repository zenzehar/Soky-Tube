package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import android.content.Context;
import android.content.SharedPreferences;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;

/** Private phone data for the selected profile. Never publish a local action to YouTube. */
public final class MobileProfile {
    public static String key() {
        Account account = MediaServiceManager.instance().getSelectedAccount();
        if (account == null) return "local";
        String identity = String.valueOf(account.getEmail()) + "\n" + account.getName();
        return java.util.UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("soky_profile_" + key(), Context.MODE_PRIVATE);
    }
    public static List<Video> videos(Context c, String list) {
        List<Video> result = new ArrayList<>();
        try {
            JSONArray items = new JSONArray(prefs(c).getString(list, "[]"));
            for (int i = 0; i < items.length(); i++) {
                Video v = Video.fromString(items.optString(i));
                if (v != null && v.videoId != null && !v.incognito) result.add(v);
            }
        } catch (JSONException | RuntimeException ignored) {}
        return result;
    }
    public static void change(Context c, String list, Video v, boolean add) {
        if (v == null || v.incognito || v.videoId == null) return;
        JSONArray result = new JSONArray();
        if (add) result.put(v.toString());
        for (Video old : videos(c, list)) {
            if (!old.videoId.equals(v.videoId)) result.put(old.toString());
            if (result.length() >= 80) break;
        }
        prefs(c).edit().putString(list, result.toString()).apply();
    }
    public static boolean saved(Context c, Video v) {
        for (Video old : videos(c, "saved")) if (old.videoId.equals(v.videoId)) return true;
        return false;
    }
    public static void hide(Context c, String field, String id) {
        if (id == null || id.isEmpty()) return;
        SharedPreferences p = prefs(c);
        Set<String> ids = new HashSet<>(p.getStringSet(field, Collections.emptySet()));
        if (ids.size() >= 500) ids.remove(ids.iterator().next());
        ids.add(id);
        p.edit().putStringSet(field, ids).apply();
    }
}
