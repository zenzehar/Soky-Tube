package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class Mobile724Test {
    @Test public void originalThenHistoryThenAlphabet() {
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(Locale.ENGLISH);
            MobileLanguageOrder order = new MobileLanguageOrder("ar-original","en en en ar fr fr it");
            List<String> tracks = Arrays.asList("zh","it","fr","en-US","ar","de","es");
            Collections.sort(tracks,order::compare);
            assertEquals(Arrays.asList("ar","en-US","fr","it","zh","de","es"),tracks);
            order = new MobileLanguageOrder("en","en en ar");
            assertTrue(order.compare("en-dubbed","ar") < 0);
            assertTrue(order.compare("ar","fr") < 0);
            assertFalse(new MobileLanguageOrder(null,"en").isSource("en"));
        } finally { Locale.setDefault(old); }
    }
    @Test public void historyIsBoundedAndDeduplicatesCaptions() {
        String history = MobileLanguageOrder.observe("","en-GB","en");
        assertEquals("en",history);
        for (int i=0;i<150;i++) history = MobileLanguageOrder.observe(history,"ar","fr");
        assertEquals(180,history.split(" ").length);
    }
    @Test public void cropStaysInsideSource() {
        assertArrayEquals(new int[]{0,0,709,399},MobilePipCrop.fit(709,399,false));
        assertArrayEquals(new int[]{32,0,672,360},MobilePipCrop.fit(704,360,false));
        assertArrayEquals(new int[]{0,40,360,680},MobilePipCrop.fit(360,720,true));
    }
    @Test public void carActionsRespectSeekability() {
        assertEquals(0,MobileCarSeekPolicy.forAction(MobileCarSeekPolicy.RECAP,21000,90000,true,false));
        assertEquals(21000,MobileCarSeekPolicy.forAction(MobileCarSeekPolicy.RECAP,81000,90000,true,false));
        assertEquals(-1,MobileCarSeekPolicy.forAction(MobileCarSeekPolicy.RESTART,81000,90000,false,false));
        assertEquals(0,MobileCarSeekPolicy.forAction(MobileCarSeekPolicy.RESTART,81000,90000,true,false));
    }

    @Test public void sourceOrientationAndOverrides() {
        assertTrue(MobileDisplay.portrait(0,9f/16,false));
        assertFalse(MobileDisplay.portrait(0,16f/9,true));
        assertTrue(MobileDisplay.portrait(0,1,false));
        assertTrue(MobileDisplay.portrait(0,0,true));
        assertTrue(MobileDisplay.portrait(1,2,false));
        assertFalse(MobileDisplay.portrait(2,.5f,true));
    }
    @Test public void autoCropProtectsEdges() {
        assertTrue(MobileDisplay.crop(0,1.96f,2000,1000));
        assertFalse(MobileDisplay.crop(0,16f/9,2200,1000));
        assertFalse(MobileDisplay.crop(0,0,0,0));
        assertFalse(MobileDisplay.crop(1,1,100,100));
        assertTrue(MobileDisplay.crop(2,1,100,200));
    }
    @Test public void skipSameOrAbsentVideo() {
        assertFalse(com.liskovsoft.smartyoutubetv2.common.app.models.playback.MobileEnd.different("a","a"));
        assertFalse(com.liskovsoft.smartyoutubetv2.common.app.models.playback.MobileEnd.different("a",null));
        assertTrue(com.liskovsoft.smartyoutubetv2.common.app.models.playback.MobileEnd.different("a","b"));
    }
}
