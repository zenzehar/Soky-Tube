package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.data.MediaItem;
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileAppearance;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileProfile;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileUi;
import com.liskovsoft.smartyoutubetv2.tv.ui.common.MobileVideoFeed;
import com.liskovsoft.youtubeapi.service.YouTubeServiceManager;
import java.util.*;
import java.util.concurrent.TimeUnit;
import io.reactivex.disposables.Disposable;
import io.reactivex.schedulers.Schedulers;

/** A browsing layer in the playback window. The decoder and texture stay attached. */
final class MobileDock {
    private final PlaybackActivity activity;
    private final PlaybackFragment player;
    private final FrameLayout video;
    private final LinearLayout panel, actions;
    private final MobileVideoFeed feed;
    private final TextView status, play;
    private final Runnable expand;
    private final List<TextView> tabs = new ArrayList<>();
    private Disposable request;
    private int generation, tab;
    private String profile;
    private boolean loaded;
    private int dp(int n) { return MobileUi.dp(activity,n); }

    MobileDock(PlaybackActivity a, PlaybackFragment p, FrameLayout screen, FrameLayout frame, Runnable restore) {
        activity=a; player=p; video=frame; expand=restore;
        panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(MobileAppearance.background(a));
        screen.addView(panel,0,new FrameLayout.LayoutParams(-1,-1));
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout bar = new LinearLayout(a);
        scroll.addView(bar);
        String[] labels={"Home","Subscriptions","History","Saved"};
        for (int i=0;i<labels.length;i++) {
            final int index=i;
            TextView button=button(labels[i],()->load(index));
            tabs.add(button);
            bar.addView(button,new LinearLayout.LayoutParams(-2,dp(50)));
        }
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,dp(52)));
        status=button("Loading…",()->load(tab));
        panel.addView(status,new LinearLayout.LayoutParams(-1,dp(48)));
        feed=new MobileVideoFeed(a, item -> {
            Video current=player.getVideo();
            player.checkpointMobilePosition();
            expand.run();
            if (current==null || !item.videoId.equals(current.videoId)) player.openMobileSuggestion(item);
        },false);
        feed.setOnRefresh(()->load(tab));
        panel.addView(feed.getView(),new LinearLayout.LayoutParams(-1,0,1));
        actions=new LinearLayout(a);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setBackgroundColor(MobileAppearance.surface(a));
        play=button("Pause",()->{
            player.setPlayWhenReady(!player.getPlayWhenReady());
            update();
        });
        actions.addView(play,new LinearLayout.LayoutParams(0,dp(54),1));
        TextView pip=button("PiP",()->{ expand.run(); activity.enterMobilePip(false); });
        pip.setContentDescription("Minimise to system picture-in-picture");
        actions.addView(pip,new LinearLayout.LayoutParams(dp(54),dp(54)));
        TextView close=button("×",()->{ player.checkpointMobilePosition(); activity.finish(); });
        close.setTextSize(26);
        close.setContentDescription("Stop and close player");
        actions.addView(close,new LinearLayout.LayoutParams(dp(48),dp(54)));
        panel.addView(actions,new LinearLayout.LayoutParams(-1,dp(104)));
        panel.setVisibility(View.GONE);
    }

    private TextView button(String text,Runnable action) {
        TextView v=new TextView(activity);
        v.setText(text);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(15);
        v.setPadding(dp(10),0,dp(10),0);
        v.setTextColor(MobileAppearance.ink(activity));
        v.setBackground(MobileAppearance.ripple(activity,0,16));
        v.setOnClickListener(view->action.run());
        return v;
    }

    void show() {
        panel.setVisibility(View.VISIBLE);
        update();
        if (!MobileProfile.key().equals(profile) || !loaded || tab>=2) load(tab);
    }
    void update() {
        boolean playing=player.getPlayWhenReady();
        play.setText(playing?"Ⅱ":"▶");
        play.setTextSize(22);
        play.setContentDescription(playing?"Pause":"Play");
    }
    void layout(int width,int height,boolean animate) {
        if (width<=0 || height<=0 || video.getWidth()==0 || video.getHeight()==0) return;
        int dockH=Math.min(dp(104),Math.max(dp(60),height/3));
        if (actions.getLayoutParams().height!=dockH) {
            actions.getLayoutParams().height=dockH;
            actions.requestLayout();
        }
        float scale=MobileDockPolicy.scale(video.getWidth(),video.getHeight(),width,dockH-dp(8));
        float x=dp(6), y=height-(dockH+video.getHeight()*scale)*.5f;
        actions.setPadding(Math.round(video.getWidth()*scale)+dp(12),0,0,0);
        video.animate().cancel();
        video.setElevation(dp(8));
        // Correct for the pivot chosen under the finger during drag.
        x-=video.getPivotX()*(1f-scale);
        y-=video.getPivotY()*(1f-scale);
        if (animate) video.animate().translationX(x).translationY(y).scaleX(scale)
                .scaleY(scale).setDuration(150).start();
        else {
            video.setScaleX(scale); video.setScaleY(scale);
            video.setTranslationX(x); video.setTranslationY(y);
        }
    }
    void hide() { panel.setVisibility(View.GONE); }
    void release() { generation++; if (request!=null) request.dispose(); }

    private void load(int index) {
        release();
        final int token=generation;
        String nextProfile=MobileProfile.key();
        if (index!=tab || !nextProfile.equals(profile)) feed.setDiscoverVideos(Collections.emptyList(),true);
        profile=nextProfile;
        tab=index;
        loaded=false;
        for(int i=0;i<tabs.size();i++){
            tabs.get(i).setSelected(i==tab);
            tabs.get(i).setTextColor(i==tab?MobileAppearance.accent(activity):MobileAppearance.ink(activity));
            tabs.get(i).setTypeface(android.graphics.Typeface.DEFAULT,i==tab?1:0);
        }
        if(index==3 || (index==2 && "local".equals(profile))) {
            display(token,MobileProfile.videos(activity,index==3?"saved":"history"),"Nothing saved here yet");
            return;
        }
        if(index==1 && "local".equals(profile)) {
            display(token,Collections.emptyList(),"Link YouTube in You → Accounts to see subscriptions");
            return;
        }
        status.setVisibility(View.VISIBLE);
        status.setText("Loading…");
        try {
            io.reactivex.Observable<List<MediaGroup>> source;
            if(index==0) source=YouTubeServiceManager.instance().getContentService().getHomeObserve();
            else if(index==1) source=YouTubeServiceManager.instance().getContentService()
                    .getSubscriptionsObserve().map(group->Collections.singletonList(group));
            else source=YouTubeServiceManager.instance().getContentService()
                    .getHistoryObserve().map(group->Collections.singletonList(group));
            request=source.take(1).first(Collections.<MediaGroup>emptyList())
                    .timeout(12,TimeUnit.SECONDS).subscribeOn(Schedulers.io())
                    .map(MobileDock::flatten)
                    .subscribe(items->panel.post(()->display(token,items,"No videos here · Tap to reload")),
                            error->panel.post(()->failed(token)));
        } catch(RuntimeException e) { failed(token); }
    }
    private static List<Video> flatten(List<MediaGroup> groups) {
        Map<String,Video> result=new LinkedHashMap<>();
        for(MediaGroup group:groups) {
            if(group==null || group.getMediaItems()==null) continue;
            for(MediaItem item:group.getMediaItems()) {
                if(item==null)continue;
                Video v=Video.from(item);
                if(v!=null && v.videoId!=null && !v.videoId.isEmpty() && !v.isUpcoming && !v.isChapter)
                    result.put(v.videoId,v);
            }
        }
        return new ArrayList<>(result.values());
    }
    private void failed(int token) {
        if(token!=generation)return;
        status.setVisibility(View.VISIBLE);
        status.setText("Couldn’t load videos · Tap to retry");
        feed.finishManualRefresh();
    }
    private void display(int token,List<Video> items,String empty) {
        if(token!=generation || !MobileProfile.key().equals(profile))return;
        loaded=!items.isEmpty();
        status.setText(empty);
        status.setVisibility(loaded?View.GONE:View.VISIBLE);
        feed.setDiscoverVideos(items,true);
        feed.finishManualRefresh();
    }
}
