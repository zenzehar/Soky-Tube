package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import org.junit.Test;
import static org.junit.Assert.*;

public class MobilePlayerGesturePolicyTest {
    @Test public void rapidSeeksUseRequestedPositionNotStaleDecoderPosition() {
        MobilePlayerGesturePolicy policy = new MobilePlayerGesturePolicy();
        assertEquals(20_000L, policy.seek(10_000L, 100_000L, 1, 100));
        assertEquals(30_000L, policy.seek(10_000L, 100_000L, 1, 350));
        assertEquals(20_000L, policy.distance());
    }

    @Test public void clampsNearEndAndReportsActualDistance() {
        MobilePlayerGesturePolicy policy = new MobilePlayerGesturePolicy();
        assertEquals(100_000L, policy.seek(98_000L, 100_000L, 1, 100));
        assertEquals(2_000L, policy.distance());
        assertEquals(100_000L, policy.seek(98_000L, 100_000L, 1, 350));
        assertEquals(2_000L, policy.distance());
    }

    @Test public void directionOrTimeoutStartsNewBurst() {
        MobilePlayerGesturePolicy policy = new MobilePlayerGesturePolicy();
        policy.seek(20_000L, 100_000L, 1, 100);
        assertEquals(20_000L, policy.seek(30_000L, 100_000L, -1, 200));
        assertEquals(55_000L, policy.seek(65_000L, 100_000L, -1, 2000));
        policy.reset();
        assertEquals(15_000L, policy.seek(25_000L, 100_000L, -1, 2050));
        assertEquals(-1L, policy.seek(25_000L, -1L, 1, 2100));
    }

    @Test public void upwardGestureRequiresDominantVerticalMovement() {
        assertTrue(MobilePlayerGesturePolicy.isSwipeUp(20, -180, 2));
        assertFalse(MobilePlayerGesturePolicy.isSwipeUp(200, -180, 2));
        assertFalse(MobilePlayerGesturePolicy.isSwipeUp(0, 200, 2));
        assertFalse(MobilePlayerGesturePolicy.isSwipeUp(0, -100, 2));
    }

    @Test public void holdOnlyDuringNormalPlayingUncapturedGesture() {
        assertTrue(MobilePlayerGesturePolicy.canHold(1.25f, true, false));
        assertFalse(MobilePlayerGesturePolicy.canHold(2.5f, true, false));
        assertFalse(MobilePlayerGesturePolicy.canHold(1f, false, false));
        assertFalse(MobilePlayerGesturePolicy.canHold(1f, true, true));
        assertFalse(MobilePlayerGesturePolicy.canHold(-1f, true, false));
    }

    @Test public void pinchUsesSafeRangeAndStableSteps() {
        assertEquals(100, MobilePlayerGesturePolicy.clampZoom(20));
        assertEquals(125, MobilePlayerGesturePolicy.clampZoom(124));
        assertEquals(200, MobilePlayerGesturePolicy.clampZoom(400));
    }
}
