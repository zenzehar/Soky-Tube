package com.liskovsoft.smartyoutubetv2.tv.ui.playback;

/**
 * Main-thread state of an asynchronous car Play request. A Pause, Stop or
 * owner change invalidates the lookup even if Rx has already posted its result.
 */
final class MobileCarRequestGate {
    private long generation;
    private boolean loading;
    private boolean released;

    long begin() {
        if (released || loading) return -1;
        loading = true;
        return ++generation;
    }

    boolean isCurrent(long request) {
        return !released && request > 0 && generation == request;
    }

    boolean isLoading() {
        return loading;
    }

    boolean mayPrepare(long request) {
        return loading && isCurrent(request);
    }

    void prepared(long request) {
        if (isCurrent(request)) loading = false;
    }

    void cancel() {
        generation++;
        loading = false;
    }

    void release() {
        cancel();
        released = true;
    }
}
