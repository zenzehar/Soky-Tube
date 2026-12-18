package com.liskovsoft.smartyoutubetv2.tv.ui.playback;
import org.junit.Test;
import static org.junit.Assert.*;
public class MobileCarRecoveryTest {
    @Test public void retriesAreBoundedAndRequireCurrentPlayback() {
        assertTrue(MobileCarRecovery.allowed(0,true,true,false));
        assertTrue(MobileCarRecovery.allowed(1,true,true,false));
        assertFalse(MobileCarRecovery.allowed(2,true,true,false));
        assertFalse(MobileCarRecovery.allowed(0,false,true,false));
        assertFalse(MobileCarRecovery.allowed(0,true,false,false));
        assertFalse(MobileCarRecovery.allowed(0,true,true,true));
    }
}
