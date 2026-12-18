package com.liskovsoft.smartyoutubetv2.tv.ui.common;

import java.util.*;

/** Stable for a refresh cycle, including asynchronous row updates. */
final class MobileHomeRotation {
    private final Map<String, Integer> recent = new HashMap<>();
    private int round;
    void begin(List<String> ids) {
        ++round;
        int n = Math.min(15,Math.max(1,ids.size()/2));
        for (int i=0;i<n && i<ids.size();i++) recent.put(ids.get(i),round);
        Iterator<Integer> ages = recent.values().iterator();
        while (ages.hasNext()) if (ages.next() < round-2) ages.remove();
    }
    boolean active() { return round > 0; }
    private int age(String id) {
        Integer value = recent.get(id);
        return value == null ? 0 : value;
    }
    int compare(String a, String b) {
        return Integer.compare(age(a),age(b));
    }
}
