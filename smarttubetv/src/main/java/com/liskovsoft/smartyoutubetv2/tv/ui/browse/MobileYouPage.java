package com.liskovsoft.smartyoutubetv2.tv.ui.browse;

import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileProfile;
import android.content.Intent;
import com.liskovsoft.smartyoutubetv2.common.app.models.playback.MobileEnd;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.bumptech.glide.Glide;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.VideoGroup;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.tv.R;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileAppearance;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.Disposable;

/**
 * A real handheld You tab. Uses the same accounts/history/playlists sources
 * as the TV browse presenter; no fabricated identity, thumbnails or playlists.
 * The TV BrowseFragment is neither replaced nor modified.
 */
final class MobileYouPage {
    interface Navigation {
        boolean openSection(String name);
        void openVideo(Video video);
        void openSearch();
    }

    private final BrowseActivity activity;
    private final Navigation navigation;
    private final FrameLayout root;
    private final SwipeRefreshLayout refresher;
    private final ScrollView scroll;
    private final LinearLayout page;
    private final TextView initials;
    private final ImageView portrait;
    private final TextView accountName;
    private final TextView accountDetails;
    private final LinearLayout historyRow;
    private final LinearLayout playlistsRow;
    private final TextView historyHint;
    private final TextView playlistsHint;
    private Disposable historyRequest;
    private Disposable playlistsRequest;
    private VideoGroup retainedHistory;
    private VideoGroup retainedPlaylists;
    private boolean shown;
    private final MediaServiceManager.AccountChangeListener accountListener;

    MobileYouPage(BrowseActivity activity, Navigation navigation) {
        this.activity = activity;
        this.navigation = navigation;
        root = new FrameLayout(activity);
        root.setBackgroundColor(MobileAppearance.background(activity));
        root.setVisibility(View.GONE);
        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(5), dp(16), dp(26));
        page.setBackgroundColor(MobileAppearance.background(activity));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresher = new SwipeRefreshLayout(activity);
        refresher.setColorSchemeColors(MobileAppearance.accent(activity));
        refresher.addView(scroll);
        refresher.setOnChildScrollUpCallback((parent, child) -> scroll.canScrollVertically(-1));
        refresher.setOnRefreshListener(this::refresh);
        root.addView(refresher, new FrameLayout.LayoutParams(-1, -1));

        // YouTube's compact page actions are WITHIN the You screen, not the
        // regular Soky Tube logo toolbar above it.
        LinearLayout actions = new LinearLayout(activity);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        addIcon(actions, R.drawable.icon_notification, "Notifications",
                () -> openSection("notification"));
        addIcon(actions, R.drawable.mobile_ic_search, "Search", navigation::openSearch);
        addIcon(actions, R.drawable.mobile_ic_settings, "Settings",
                () -> openSection("settings"));
        page.addView(actions, new LinearLayout.LayoutParams(-1, dp(50)));

        LinearLayout identity = new LinearLayout(activity);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams identityParams = new LinearLayout.LayoutParams(-1, dp(105));
        identityParams.topMargin = dp(11);
        page.addView(identity, identityParams);
        FrameLayout avatarHolder = new FrameLayout(activity);
        avatarHolder.setBackground(round(0xFF006359, 100));
        initials = text("?", 32, Color.WHITE, true);
        initials.setGravity(Gravity.CENTER);
        avatarHolder.addView(initials, new FrameLayout.LayoutParams(-1, -1));
        portrait = new ImageView(activity);
        portrait.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatarHolder.addView(portrait, new FrameLayout.LayoutParams(-1, -1));
        identity.addView(avatarHolder, new LinearLayout.LayoutParams(dp(78), dp(78)));
        avatarHolder.setOnClickListener(v -> openAccountPicker());

        LinearLayout identityLabels = new LinearLayout(activity);
        identityLabels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, -2, 1f);
        labelsParams.leftMargin = dp(15);
        identity.addView(identityLabels, labelsParams);
        accountName = text("Local profile", 24, MobileAppearance.ink(activity), true);
        accountName.setSingleLine(true);
        accountName.setEllipsize(TextUtils.TruncateAt.END);
        identityLabels.addView(accountName);
        accountDetails = text("Sign in to view your account  ›", 13, MobileAppearance.muted(activity), false);
        accountDetails.setMaxLines(2);
        LinearLayout.LayoutParams small = new LinearLayout.LayoutParams(-1, -2);
        small.topMargin = dp(3);
        identityLabels.addView(accountDetails, small);
        identityLabels.setOnClickListener(v -> openAccountPicker());

        HorizontalScrollView chipScroller = new HorizontalScrollView(activity);
        chipScroller.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(activity);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chipScroller.addView(chips);
        addChip(chips, "Appearance", this::chooseAppearance);
        addChip(chips, "Accounts", this::openAccountPicker);
        addChip(chips, "Google Account", () -> browser("https://myaccount.google.com/"));
        addChip(chips, "Local history", this::historyControls);
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-1, dp(58));
        chipParams.topMargin = dp(14);
        page.addView(chipScroller, chipParams);

        historyRow = new LinearLayout(activity);
        historyRow.setOrientation(LinearLayout.HORIZONTAL);
        historyHint = section(page, "History", () -> openSection("history"), false);
        page.addView(horizontal(historyRow), new LinearLayout.LayoutParams(-1, dp(198)));

        playlistsRow = new LinearLayout(activity);
        playlistsRow.setOrientation(LinearLayout.HORIZONTAL);
        playlistsHint = section(page, "Playlists", () -> openSection("playlist"), true);
        page.addView(horizontal(playlistsRow), new LinearLayout.LayoutParams(-1, dp(190)));

        separator();
        menuItem("Your videos", R.drawable.mobile_ic_play, () -> openSection("my videos"));
        menuItem("History", R.drawable.icon_history, () -> openSection("history"));
        menuItem("Your playlists", R.drawable.icon_playlist, () -> openSection("playlist"));
        menuItem("Saved on this phone", R.drawable.icon_playlist, () -> openLocal("saved"));
        menuItem("When video ends", R.drawable.soky_loop, () ->
                new android.app.AlertDialog.Builder(activity)
                        .setTitle("When video ends")
                        .setSingleChoiceItems(new String[]{"Play next","Repeat current","Stop"},
                                MobileEnd.read(activity), (dialog, which) -> {
                                    MobileEnd.save(activity, which);
                                    dialog.dismiss();
                                }).setNegativeButton("Cancel",null).show());
        menuItem("Android Auto diagnostics", R.drawable.mobile_ic_settings, this::carDiagnostics);
        menuItem("Settings", R.drawable.mobile_ic_settings, () -> openSection("settings"));
        separator();

        TextView note = text("Local history and saved videos stay on this phone. Linked accounts use YouTube for their online library.",
                12, MobileAppearance.muted(activity), false);
        note.setPadding(0, dp(15), dp(8), dp(8));
        page.addView(note);

        accountListener = account -> activity.runOnUiThread(() -> {
            if (shown) {
                updateAccount();
                refresh();
            }
        });
        MediaServiceManager.instance().addAccountListener(accountListener);
        updateAccount();
    }

    View getView() { return root; }
    private int dp(float size) { return MobileUi.dp(activity, size); }

    void show() {
        if (!shown) {
            shown = true;
            root.setVisibility(View.VISIBLE);
            updateAccount();
            refresh();
        } else {
            root.setVisibility(View.VISIBLE);
        }
    }
    void hide() {
        shown = false;
        root.setVisibility(View.GONE);
        disposeRequests();
        refresher.setRefreshing(false);
    }
    boolean isShown() { return shown; }
    void onResume() {
        if (shown) {
            updateAccount();
            refresh();
        }
    }
    void destroy() {
        hide();
        MediaServiceManager.instance().removeAccountListener(accountListener);
    }

    private void chooseAppearance() {
        int selected = MobileAppearance.mode(activity);
        new android.app.AlertDialog.Builder(activity)
                .setTitle("Appearance")
                .setSingleChoiceItems(new String[]{"Light", "Dark", "AMOLED black", "Follow system"},
                        selected, (dialog, which) -> {
                            dialog.dismiss();
                            if (which != selected) {
                                MobileAppearance.choose(activity, which);
                                activity.recreate();
                            }
                        })
                .setNegativeButton("Cancel", null).show();
    }

    private void updateAccount() {
        Account account = MediaServiceManager.instance().getSelectedAccount();
        String name = account != null && !TextUtils.isEmpty(account.getName())
                ? account.getName() : "Local profile";
        String email = account != null ? account.getEmail() : null;
        accountName.setText(name);
        accountDetails.setText(email != null && !email.isEmpty()
                ? email + "  ·  Account settings ›"
                : account == null ? "On this phone  ·  Link YouTube or switch ›" : "Account settings ›");
        String initial = !TextUtils.isEmpty(name) ? name.substring(0, 1).toUpperCase(Locale.getDefault()) : "?";
        initials.setText(initial);
        String imageUrl = account == null ? null : account.getAvatarImageUrl();
        if (TextUtils.isEmpty(imageUrl)) {
            Glide.with(activity).clear(portrait);
            portrait.setVisibility(View.GONE);
        } else {
            portrait.setVisibility(View.VISIBLE);
            Glide.with(activity).load(imageUrl).circleCrop().into(portrait);
        }
    }

    private void refresh() {
        disposeRequests();
        historyRow.removeAllViews();
        playlistsRow.removeAllViews();
        if (MediaServiceManager.instance().getSelectedAccount() == null) {
            fillLocal(historyRow, historyHint, "history");
            fillLocal(playlistsRow, playlistsHint, "saved");
            refresher.setRefreshing(false);
            return;
        }
        historyHint.setText("Loading history…");
        playlistsHint.setText("Loading playlists…");
        // The shared media-service observables are the same sources used by
        // SmartTube's existing History and Playlists browse sections.
        try {
            historyRequest = YouTubeServiceManager.instance().getContentService()
                    .getHistoryObserve()
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(group -> applyGroup(group, false),
                            error -> showError(false));
            playlistsRequest = YouTubeServiceManager.instance().getContentService()
                    .getPlaylistsObserve()
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(group -> applyGroup(group, true),
                            error -> showError(true));
        } catch (RuntimeException ex) {
            showError(false);
            showError(true);
        }
        root.postDelayed(() -> refresher.setRefreshing(false), 1200);
    }
    private void disposeRequests() {
        if (historyRequest != null && !historyRequest.isDisposed()) historyRequest.dispose();
        if (playlistsRequest != null && !playlistsRequest.isDisposed()) playlistsRequest.dispose();
        historyRequest = null;
        playlistsRequest = null;
    }
    private void showError(boolean playlist) {
        if (!shown) return;
        (playlist ? playlistsHint : historyHint).setText("Unable to load · tap heading to open");
        refresher.setRefreshing(false);
    }

    private void applyGroup(MediaGroup mediaGroup, boolean playlist) {
        if (!shown) return;
        VideoGroup converted = mediaGroup != null ? VideoGroup.from(mediaGroup) : null;
        if (playlist) retainedPlaylists = converted;
        else retainedHistory = converted;
        LinearLayout row = playlist ? playlistsRow : historyRow;
        TextView hint = playlist ? playlistsHint : historyHint;
        row.removeAllViews();
        List<Video> videos = converted != null ? converted.getVideos() : null;
        if (videos == null || videos.isEmpty()) {
            hint.setText(playlist ? "No playlists yet" : "No recent history");
            return;
        }
        hint.setText("");
        int shownCount = 0;
        for (Video video : videos) {
            if (video == null || video.isChapter) continue;
            row.addView(previewCard(video, playlist));
            if (++shownCount >= 14) break;
        }
        if (shownCount == 0) hint.setText(playlist ? "No playlists yet" : "No recent history");
        refresher.setRefreshing(false);
    }

    private View previewCard(Video video, boolean playlist) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(166), -1);
        params.rightMargin = dp(11);
        card.setLayoutParams(params);
        FrameLayout thumbnail = new FrameLayout(activity);
        ImageView image = new ImageView(activity);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackgroundColor(MobileAppearance.surface(activity));
        thumbnail.addView(image, new FrameLayout.LayoutParams(-1, -1));
        Glide.with(image).load(video.getCardImageUrl()).centerCrop().into(image);
        if (playlist) {
            TextView overlay = text("▶", 16, Color.WHITE, true);
            overlay.setGravity(Gravity.CENTER);
            overlay.setBackgroundColor(0x66000000);
            FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(dp(40), -1, Gravity.END);
            thumbnail.addView(overlay, pos);
        } else if (video.getDurationMs() > 0L) {
            long seconds = video.getDurationMs() / 1000L;
            String duration = seconds >= 3600
                    ? String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                    : String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
            TextView badge = text(duration, 11, Color.WHITE, true);
            badge.setPadding(dp(4), dp(2), dp(4), dp(2));
            badge.setBackground(round(0xDC171717, 4));
            FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(-2, -2,
                    Gravity.END | Gravity.BOTTOM);
            pos.setMargins(0, 0, dp(5), dp(5));
            thumbnail.addView(badge, pos);
        }
        card.addView(thumbnail, new LinearLayout.LayoutParams(-1, dp(93)));
        TextView title = text(video.getTitle() != null ? video.getTitle() : "Untitled",
                13, MobileAppearance.ink(activity), false);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, dp(43));
        titleParams.topMargin = dp(8);
        card.addView(title, titleParams);
        String subtitle = video.getAuthor();
        if (playlist && video.getSecondTitle() != null)
            subtitle = video.getSecondTitle().toString();
        TextView meta = text(subtitle != null ? subtitle : "", 12, MobileAppearance.muted(activity), false);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(meta);
        card.setOnClickListener(v -> navigation.openVideo(video));
        card.setContentDescription((playlist ? "Playlist " : "History video ") + title.getText());
        return card;
    }

    private TextView section(LinearLayout parent, String heading, Runnable action,
            boolean addButton) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(59));
        params.topMargin = dp(14);
        parent.addView(bar, params);
        TextView title = text(heading + "  ›", 20, MobileAppearance.ink(activity), true);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        title.setOnClickListener(v -> action.run());
        if (addButton) {
            TextView plus = text("+", 32, MobileAppearance.ink(activity), false);
            plus.setGravity(Gravity.CENTER);
            bar.addView(plus, new LinearLayout.LayoutParams(dp(44), dp(44)));
            // Opens the real playlists section; no fake creation controls.
            plus.setOnClickListener(v -> action.run());
        }
        TextView hint = text("", 12, MobileAppearance.muted(activity), false);
        parent.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        return hint;
    }

    private HorizontalScrollView horizontal(LinearLayout content) {
        HorizontalScrollView wrapper = new HorizontalScrollView(activity);
        wrapper.setHorizontalScrollBarEnabled(false);
        wrapper.setFillViewport(false);
        wrapper.setClipToPadding(false);
        wrapper.addView(content, new HorizontalScrollView.LayoutParams(-2, -1));
        return wrapper;
    }

    private void addIcon(LinearLayout parent, int resource, String label, Runnable action) {
        ImageButton button = new ImageButton(activity);
        button.setImageResource(resource);
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setPadding(dp(11), dp(11), dp(11), dp(11));
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setColorFilter(MobileAppearance.ink(activity));
        button.setContentDescription(label);
        parent.addView(button, new LinearLayout.LayoutParams(dp(49), dp(49)));
        button.setOnClickListener(v -> action.run());
    }

    private void addChip(LinearLayout parent, String label, Runnable action) {
        TextView chip = text(label, 13, MobileAppearance.ink(activity), false);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setBackground(MobileAppearance.ripple(activity, MobileAppearance.surface(activity), 36));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(39));
        params.rightMargin = dp(8);
        parent.addView(chip, params);
        chip.setOnClickListener(v -> action.run());
    }

    private void menuItem(String label, int icon, Runnable action) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView image = new ImageView(activity);
        image.setImageResource(icon);
        image.setColorFilter(MobileAppearance.ink(activity));
        image.setPadding(dp(7), dp(7), dp(7), dp(7));
        row.addView(image, new LinearLayout.LayoutParams(dp(37), dp(37)));
        TextView name = text(label, 17, MobileAppearance.ink(activity), false);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
        titleParams.leftMargin = dp(17);
        row.addView(name, titleParams);
        page.addView(row, new LinearLayout.LayoutParams(-1, dp(59)));
        row.setOnClickListener(v -> action.run());
    }
    private void separator() {
        View line = new View(activity);
        line.setBackgroundColor(MobileAppearance.divider(activity));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(1));
        params.topMargin = dp(14);
        params.bottomMargin = dp(12);
        page.addView(line, params);
    }

    private TextView text(String message, int size, int color, boolean bold) {
        TextView result = new TextView(activity);
        result.setText(message);
        result.setTextSize(size);
        result.setTextColor(color);
        if (bold) result.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return result;
    }
    private GradientDrawable round(int color, float dpRadius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(dpRadius));
        return shape;
    }
    private void carDiagnostics() {
        String events = activity.getSharedPreferences("soky_video_diagnostics", 0)
                .getString("audio_trace", "No playback events recorded yet.");
        String report = "Android Auto audio • v7.21\n" + events;
        new android.app.AlertDialog.Builder(activity).setTitle("Android Auto audio")
                .setMessage("While parked, check Android Auto → Customise launcher. For a GitHub build, Android Auto may require its developer option for unknown sources. Check Samsung sleeping apps too.\n\n" + report)
                .setPositiveButton("Copy events", (d,w) -> {
                    android.content.ClipboardManager clip = (android.content.ClipboardManager)
                            activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    if (clip != null) clip.setPrimaryClip(android.content.ClipData.newPlainText("Audio events", report));
                }).setNegativeButton("Close", null).show();
    }

    private void historyControls() {
        android.content.SharedPreferences prefs = MobileProfile.prefs(activity);
        boolean enabled = prefs.getBoolean("history_enabled", true);
        new android.app.AlertDialog.Builder(activity).setTitle("Local history")
                .setMessage("Save played videos and submitted searches for this profile on this phone. This does not change YouTube history or player resume points.")
                .setPositiveButton(enabled ? "Pause history" : "Resume history", (d,w) ->
                        prefs.edit().putBoolean("history_enabled", !enabled).apply())
                .setNeutralButton("Clear…", (d,w) -> new android.app.AlertDialog.Builder(activity)
                        .setTitle("Clear this profile’s local searches and viewing history?")
                        .setPositiveButton("Clear", (a,b) -> {
                            prefs.edit().remove("queries").remove("history").remove("language_samples").apply();
                            refresh();
                        }).setNegativeButton("Cancel", null).show())
                .setNegativeButton("Cancel", null).show();
    }

    private void fillLocal(LinearLayout row, TextView hint, String key) {
        List<Video> videos = MobileProfile.videos(activity, key);
        hint.setText(videos.isEmpty() ? "Nothing here yet" : "On this phone");
        for (int i = 0; i < Math.min(14, videos.size()); i++)
            row.addView(previewCard(videos.get(i), false));
    }

    private void openLocal(String key) {
        List<Video> videos = MobileProfile.videos(activity, key);
        String[] names = new String[videos.size()];
        for (int i=0; i<videos.size(); i++) names[i] = videos.get(i).getTitle();
        android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(activity)
                .setTitle("history".equals(key) ? "Local history" : "Saved on this phone");
        if (names.length == 0) dialog.setMessage("Nothing here yet");
        else dialog.setItems(names, (d,i) -> navigation.openVideo(videos.get(i)));
        dialog.setNegativeButton("Close", null).show();
    }

    private void openAccountPicker() {
        java.util.List<Account> accounts = new java.util.ArrayList<>();
        java.util.List<Account> linked = YouTubeServiceManager.instance().getSignInService().getAccounts();
        if (linked != null) accounts.addAll(linked);
        if (accounts.isEmpty()) {
            YTSignInPresenter.instance(activity).start();
            return;
        }
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        names.add("Local profile  ·  This phone");
        int selected = 0;
        for (Account a : accounts) {
            names.add(a.getName() + (TextUtils.isEmpty(a.getEmail()) ? "" : "\n" + a.getEmail()));
            if (a.isSelected()) selected = names.size() - 1;
        }
        names.add("Link a YouTube account…");
        new android.app.AlertDialog.Builder(activity).setTitle("Choose a profile")
                .setSingleChoiceItems(names.toArray(new String[0]), selected, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == accounts.size()+1) {
                        com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter.instance(activity).start();
                    } else {
                        AccountSelectionPresenter.instance(activity).selectAccount(which == 0 ? null : accounts.get(which - 1));
                        updateAccount();
                        refresh();
                    }
                }).setNegativeButton("Cancel", null).show();
    }
    private boolean openSection(String target) {
        if (MediaServiceManager.instance().getSelectedAccount() == null) {
            if ("history".equals(target)) { openLocal("history"); return true; }
            if ("playlist".equals(target)) { openLocal("saved"); return true; }
            if ("my videos".equals(target) || "notification".equals(target)) { openAccountPicker(); return true; }
        }
        boolean opened = navigation.openSection(target);
        if (!opened) android.widget.Toast.makeText(activity,
                "Section not available for this account", android.widget.Toast.LENGTH_SHORT).show();
        return opened;
    }
    private void browser(String url) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException ex) {
            android.widget.Toast.makeText(activity, "No browser available", android.widget.Toast.LENGTH_SHORT).show();
        }
    }
}
