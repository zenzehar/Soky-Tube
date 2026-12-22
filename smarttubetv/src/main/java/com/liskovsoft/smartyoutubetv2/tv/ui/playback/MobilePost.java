package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import com.liskovsoft.youtubeapi.service.YouTubeSignInService;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.googlecommon.common.helpers.RetrofitOkHttpHelper;
import org.json.JSONObject;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;

/** Only talks to the YouTube Data API. Never retry a write automatically. */
final class MobilePost {
    private static final String ROOT = "https://youtube.googleapis.com/youtube/v3/";
    private final Account account;
    private final String channel;

    MobilePost() throws Exception {
        account = YouTubeSignInService.instance().getSelectedAccount();
        JSONObject mine = call("channels?part=snippet&mine=true",null).getJSONArray("items").getJSONObject(0);
        channel = mine.getJSONObject("snippet").getString("title");
        if (channel.trim().isEmpty()) throw new IllegalStateException();
    }

    String author() { return channel; }

    void send(String id, String parent, String text) throws Exception {
        JSONObject snippet = new JSONObject();
        if (parent == null) {
            snippet.put("videoId",id).put("topLevelComment", new JSONObject()
                    .put("snippet", new JSONObject().put("textOriginal",text)));
        } else {
            snippet.put("parentId",parent).put("textOriginal",text);
        }
        String endpoint = parent == null ? "commentThreads" : "comments";
        if (call(endpoint+"?part=snippet",new JSONObject().put("snippet",snippet))
                .optString("id").isEmpty()) throw new IllegalStateException();
    }

    private JSONObject call(String path, JSONObject body) throws Exception {
        YouTubeSignInService service = YouTubeSignInService.instance();
        String auth;
        synchronized (service) {
            if (account == null || account != service.getSelectedAccount()) throw new IllegalStateException();
            service.checkAuth();
            auth = RetrofitOkHttpHelper.getAuthHeaders().get("Authorization");
            if (auth == null || !auth.startsWith("Bearer ") || account != service.getSelectedAccount())
                throw new IllegalStateException();
        }
        HttpsURLConnection c = (HttpsURLConnection)new URL(ROOT+path).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setUseCaches(false);
            c.setRequestProperty("Authorization",auth);
            if (body != null) {
                byte[] bytes = body.toString().getBytes("UTF-8");
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type","application/json; charset=utf-8");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
            }
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new java.io.IOException();
            try (InputStream in = c.getInputStream()) {
                byte[] buffer = new byte[4096];
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (data.size() + count > 1048576) throw new java.io.IOException();
                    data.write(buffer,0,count);
                }
                return new JSONObject(data.toString("UTF-8"));
            }
        } finally { c.disconnect(); }
    }
}
