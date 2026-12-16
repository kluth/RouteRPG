package app.kiloquest.wear;

/** Foreground-only disclosure scoped to a confirmed local pause. No timer ownership. */
final class PauseHalfway {
    enum Status { BEFORE, REACHED }
    record Target(long start, long end, Status status) {}
    private long openedStart;

    Target target(boolean confirmed, long start, long end, long now) {
        if (!confirmed || start <= 0 || start > now || end <= now) {
            openedStart = 0;
            return null;
        }
        if (openedStart != start) openedStart = 0;
        long elapsed = now - start;
        return new Target(start, end, elapsed >= end - now ? Status.REACHED : Status.BEFORE);
    }

    void toggle(Target expected, Target current) {
        if (expected == null || current == null || expected.start() != current.start()
                || expected.end() != current.end()) return;
        openedStart = openedStart == current.start() ? 0 : current.start();
    }

    Status visible(Target current) {
        return current != null && openedStart == current.start() ? current.status() : null;
    }
}
