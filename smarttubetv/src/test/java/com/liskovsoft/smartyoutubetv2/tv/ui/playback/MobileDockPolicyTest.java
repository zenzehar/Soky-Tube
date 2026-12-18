package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import org.junit.Test;
import static org.junit.Assert.*;

public class MobileDockPolicyTest {
    @Test public void fitInsideDockWithControlsVisible() {
        for (int[] frame : new int[][]{{1080,608},{1080,1920},{1920,1080},{300,169}}) {
            float scale = MobileDockPolicy.scale(frame[0],frame[1],360,96);
            assertTrue(scale>0 && scale<=1);
            assertTrue(frame[0]*scale<=148);
            assertTrue(frame[1]*scale<=96.01f);
        }
    }
    @Test public void rejectMissingOrWrongTimeline() {
        assertFalse(MobileDockPolicy.mayCheckpoint(false,false,0,120000));
        assertFalse(MobileDockPolicy.mayCheckpoint(false,false,65000,0));
        assertFalse(MobileDockPolicy.mayCheckpoint(false,false,65000,-1));
        assertFalse(MobileDockPolicy.mayCheckpoint(false,false,65000,5000));
        assertTrue(MobileDockPolicy.mayCheckpoint(false,false,65000,120000));
    }
    @Test public void skipLiveAndPrivateCheckpoints() {
        assertFalse(MobileDockPolicy.mayCheckpoint(true,false,65000,120000));
        assertFalse(MobileDockPolicy.mayCheckpoint(false,true,65000,120000));
    }
}
