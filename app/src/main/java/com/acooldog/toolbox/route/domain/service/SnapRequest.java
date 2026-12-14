package com.acooldog.toolbox.route.domain.service;

/** Matches callbacks to both a specific search and its original draft. */
public final class SnapRequest {
    private Object draft;
    private long version;

    public boolean pending() { return draft != null; }
    public void cancel() { draft = null; }
    public long start(Object current) {
        if (pending()) throw new IllegalStateException("Search already pending");
        draft = current;
        return ++version;
    }
    public boolean consume(long request, Object current) {
        if (!pending() || version != request) return false;
        boolean valid = current == draft;
        cancel();
        return valid;
    }
}
