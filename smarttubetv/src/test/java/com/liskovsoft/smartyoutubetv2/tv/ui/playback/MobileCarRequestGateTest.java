package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import org.junit.Test;
import static org.junit.Assert.*;

public class MobileCarRequestGateTest {
    @Test public void repeatPlayWhileLoadingDoesNotStartAnotherResolution() {
        MobileCarRequestGate gate = new MobileCarRequestGate();
        long first = gate.begin();
        assertTrue(gate.isLoading());
        assertTrue(gate.mayPrepare(first));
        assertEquals(-1, gate.begin());
    }

    @Test public void pauseDuringLookupInvalidatesEvenAlreadyPostedResult() {
        MobileCarRequestGate gate = new MobileCarRequestGate();
        long first = gate.begin();
        gate.cancel();
        assertFalse(gate.isLoading());
        assertFalse(gate.mayPrepare(first));
        assertFalse(gate.isCurrent(first));
    }

    @Test public void playAfterPauseStartsFreshRequestAndRejectsOldCompletion() {
        MobileCarRequestGate gate = new MobileCarRequestGate();
        long first = gate.begin();
        gate.cancel();
        long second = gate.begin();
        assertTrue(second > first);
        gate.prepared(first);
        assertTrue(gate.isLoading());
        assertFalse(gate.mayPrepare(first));
        assertTrue(gate.mayPrepare(second));
    }

    @Test public void preparedPlayerMayReportErrorButCannotPrepareTwice() {
        MobileCarRequestGate gate = new MobileCarRequestGate();
        long request = gate.begin();
        gate.prepared(request);
        assertTrue(gate.isCurrent(request));
        assertFalse(gate.mayPrepare(request));
        assertFalse(gate.isLoading());
    }

    @Test public void ownerChangeOrStopPermanentlyInvalidatesOldEngine() {
        MobileCarRequestGate gate = new MobileCarRequestGate();
        long request = gate.begin();
        gate.release();
        assertFalse(gate.mayPrepare(request));
        assertFalse(gate.isCurrent(request));
        assertFalse(gate.isLoading());
        assertEquals(-1, gate.begin());
    }
}
