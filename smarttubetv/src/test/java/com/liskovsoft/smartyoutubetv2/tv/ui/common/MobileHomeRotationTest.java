package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class MobileHomeRotationTest {
    @Test public void repeatedResponseRotatesAndNewVideosTakePriority() {
        MobileHomeRotation order = new MobileHomeRotation();
        List<String> videos = new ArrayList<>(Arrays.asList("a","b","c","d"));
        order.begin(videos);
        Collections.sort(videos,order::compare);
        assertEquals(Arrays.asList("c","d","a","b"),videos);
        order.begin(videos);
        videos.add("e");
        Collections.sort(videos,order::compare);
        assertEquals(Arrays.asList("e","a","b","c","d"),videos);
    }
}
