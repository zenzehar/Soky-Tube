package com.liskovsoft.smartyoutubetv2.tv.ui.common;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class MobileDiscoveryAffinityTest {
    private MobileDiscoveryMixer.Item<String> row(String id, String title, String channel) {
        return new MobileDiscoveryMixer.Item<>(id,title,channel,0,false,id);
    }
    @Test public void historyAndExplicitInterestsOutweighRandomness() {
        MobileDiscoveryMixer.Item<String> a = row("a","Gardening tips","channel1");
        MobileDiscoveryMixer.Item<String> b = row("b","Android phones","channel2");
        List<MobileDiscoveryMixer.Item<String>> history = Collections.singletonList(row("h","Android","channel2"));
        for (int seed=0; seed<30; seed++) {
            a.affinity=0;
            assertEquals("b", MobileDiscoveryMixer.mix(Arrays.asList(a,b),null,null,history,null,seed,1).get(0).id);
            a.affinity=6;
            assertEquals("a", MobileDiscoveryMixer.mix(Arrays.asList(a,b),null,null,history,null,seed,1).get(0).id);
        }
        assertTrue(MobileDiscoveryMixer.tokenize("سيارات Android").contains("سيارات"));
    }
}
