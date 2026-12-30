package com.liskovsoft.smartyoutubetv2.common.app.models.playback.controllers;

import java.util.ArrayDeque;

/** One queue per player response. Preserve the selected primary and try each source once. */
final class MobileLiveSources {
    enum Source { HLS, DASH_URL, DASH, SABR }
    private final ArrayDeque<Source> remaining = new ArrayDeque<>();

    MobileLiveSources(boolean hls, boolean url, boolean dash, boolean sabr,
                      boolean forceHls, boolean forceUrl, boolean preferSabr, boolean timed) {
        if (forceHls && hls) add(Source.HLS);
        else if (forceUrl && url) add(Source.DASH_URL);
        else if (timed && preferSabr && sabr) add(Source.SABR);
        else if (timed && dash) add(Source.DASH);
        else if (timed && sabr) add(Source.SABR);
        if (hls) add(Source.HLS);
        if (url) add(Source.DASH_URL);
        if (sabr) add(Source.SABR);
        if (dash) add(Source.DASH);
    }

    private void add(Source source) {
        if (!remaining.contains(source)) remaining.add(source);
    }

    Source next() { return remaining.poll(); }
}
