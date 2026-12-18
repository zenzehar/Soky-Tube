package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import org.junit.Test;
import static org.junit.Assert.*;

public class MobileCarHandoffTest {
    @Test public void preparingOrMissingTimelineCannotEraseCheckpoint() {
        assertEquals(95_000, MobileCarPositionPolicy.checkpointPosition(95_000, 0, false, false));
        assertEquals(95_000, MobileCarPositionPolicy.checkpointPosition(95_000, -1, true, false));
    }

    @Test public void validBackwardSeekIncludingZeroIsRetained() {
        assertEquals(0, MobileCarPositionPolicy.checkpointPosition(95_000, 0, true, false));
        assertEquals(25_000, MobileCarPositionPolicy.checkpointPosition(95_000, 25_000, true, false));
    }

    @Test public void completedItemRestartsRatherThanRemainingAtEnd() {
        assertEquals(0, MobileCarPositionPolicy.checkpointPosition(95_000, 100_000, true, true));
        assertEquals(0, MobileCarPositionPolicy.resumePosition(100_000, 100_000, true, false));
        assertEquals(0, MobileCarPositionPolicy.resumePosition(200_000, 100_000, true, false));
    }

    @Test public void seekableVideoResumesAndUnknownDurationPreservesTimestamp() {
        assertEquals(95_000, MobileCarPositionPolicy.resumePosition(95_000, 120_000, true, false));
        assertEquals(95_000, MobileCarPositionPolicy.resumePosition(95_000, -1, true, false));
    }

    @Test public void nonSeekableAndLiveMediaNeverReceiveStaleTimestamp() {
        assertEquals(0, MobileCarPositionPolicy.resumePosition(95_000, 120_000, false, false));
        assertEquals(0, MobileCarPositionPolicy.resumePosition(95_000, 120_000, true, true));
        assertEquals(0, MobileCarPositionPolicy.resumePosition(-1, 120_000, true, false));
    }
}
