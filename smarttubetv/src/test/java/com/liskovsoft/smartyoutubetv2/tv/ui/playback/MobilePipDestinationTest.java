package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static com.liskovsoft.smartyoutubetv2.tv.ui.playback.MobilePipDestination.*;

public class MobilePipDestinationTest {
    private final MobilePipDestination route = new MobilePipDestination();

    @Test public void dragWaitsForPinAndRestoresBrowseOnlyOnce() {
        route.begin(true);
        assertEquals(NONE, route.consume(false,false));
        assertEquals(BROWSE, route.consume(true,false));
        assertEquals(NONE, route.consume(true,false));
    }

    @Test public void explicitButtonGoesHomeButAutomaticPinDoesNothing() {
        assertEquals(NONE, route.consume(true,false));
        route.begin(false);
        assertEquals(HOME, route.consume(true,false));
    }

    @Test public void rejectedAndClosingWindowsDiscardTheirDestinations() {
        route.begin(true);
        route.clear();
        assertEquals(NONE, route.consume(true,false));
        route.begin(false);
        assertEquals(NONE, route.consume(true,true));
        assertEquals(NONE, route.consume(true,false));
    }
}
