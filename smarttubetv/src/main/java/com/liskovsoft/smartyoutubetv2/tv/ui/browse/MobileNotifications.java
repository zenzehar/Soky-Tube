package com.liskovsoft.smartyoutubetv2.tv.ui.browse;

import android.view.View;
import android.widget.*;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.*;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.*;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import java.util.*;
import java.util.concurrent.TimeUnit;
import io.reactivex.disposables.Disposable;

final class MobileNotifications {
    final LinearLayout root;
    private final BrowseActivity activity;
    private final MobileVideoFeed feed;
    private final TextView status;
    private Disposable request;
    private int generation;

    MobileNotifications(BrowseActivity a) {
        activity = a;
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(MobileAppearance.background(a));
        status = new TextView(a);
        int pad = MobileUi.dp(a,16);
        status.setPadding(pad,pad,pad,pad);
        status.setTextColor(MobileAppearance.accent(a));
        root.addView(status,new LinearLayout.LayoutParams(-1,-2));
        feed = new MobileVideoFeed(a,v -> BrowsePresenter.instance(a).onVideoItemClicked(v),false);
        feed.setOnRefresh(this::show);
        root.addView(feed.getView(),new LinearLayout.LayoutParams(-1,0,1));
        hide();
    }
    boolean visible() { return root.getVisibility()==View.VISIBLE; }
    void hide() {
        generation++;
        if (request != null) request.dispose();
        root.setVisibility(View.GONE);
    }
    void show() {
        if (request != null) request.dispose();
        int token = ++generation;
        root.setVisibility(View.VISIBLE);
        feed.setDiscoverVideos(Collections.emptyList(),true);
        status.setVisibility(View.VISIBLE);
        if ("local".equals(MobileProfile.key())) {
            feed.finishManualRefresh();
            status.setText("Sign in to view YouTube notifications  ›");
            status.setOnClickListener(v -> YTSignInPresenter.instance(activity).start());
            return;
        }
        status.setText("Checking notifications…");
        status.setOnClickListener(null);
        request = BrowsePresenter.instance(activity).getMobileNotifications()
                .take(1).map(MobileDiscoveryFeed::fromGroup)
                .first(Collections.<Video>emptyList()).timeout(12,TimeUnit.SECONDS)
                .subscribeOn(io.reactivex.schedulers.Schedulers.io())
                .subscribe(items -> root.post(() -> display(token,items)),
                        error -> root.post(() -> display(token,null)));
    }
    private void display(int token,List<Video> items) {
        if (token != generation) return;
        feed.finishManualRefresh();
        if (items == null || items.isEmpty()) {
            status.setText(items == null ? "Unable to load notifications. Tap to retry" :
                    "No video notifications. Tap to refresh");
            status.setOnClickListener(v -> show());
        } else {
            status.setVisibility(View.GONE);
            feed.setDiscoverVideos(items,true);
        }
    }
}
