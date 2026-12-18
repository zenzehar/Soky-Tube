package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

import java.util.*;
import java.text.Collator;

/** Bounded, per-profile language observations. No titles or video IDs. */
final class MobileLanguageOrder {
    private final Map<String,Integer> counts = new HashMap<>();
    private final String original;
    private final Collator alphabet = Collator.getInstance();

    MobileLanguageOrder(String source, String observations) {
        original = base(source);
        for (String code : observations.split(" ")) {
            if (!code.isEmpty()) counts.put(code, count(code) + 1);
        }
    }

    static String base(String tag) {
        String code = MobileAudioTrackPolicy.languageCode(tag).replace('_','-');
        String lang = Locale.forLanguageTag(code).getLanguage();
        return lang.isEmpty() || lang.equals("und") ? "" : lang;
    }

    static String observe(String history, String audio, String cc) {
        String a = base(audio), b = base(cc);
        String result = (a + " " + (a.equals(b) ? "" : b)).trim();
        if (result.isEmpty()) return history;
        String[] words = (result + " " + history).trim().split(" ");
        StringBuilder out = new StringBuilder();
        for (int i=0;i<Math.min(180,words.length);i++) {
            if (i > 0) out.append(' ');
            out.append(words[i]);
        }
        return out.toString();
    }

    private int count(String language) {
        Integer n = counts.get(language);
        return n == null ? 0 : n;
    }

    boolean isSource(String tag) {
        return !original.isEmpty() && original.equals(base(tag));
    }

    int compare(String a, String b) {
        int first = Boolean.compare(isSource(b), isSource(a));
        if (first != 0) return first;
        int rank = Integer.compare(count(base(b)), count(base(a)));
        if (rank != 0) return rank;
        return alphabet.compare(display(a), display(b));
    }

    static String display(String tag) {
        if (base(tag).isEmpty()) return tag == null ? "" : tag;
        return Locale.forLanguageTag(MobileAudioTrackPolicy.languageCode(tag)
                .replace('_','-')).getDisplayName(Locale.getDefault());
    }
}
