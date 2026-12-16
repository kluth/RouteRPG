package app.kiloquest.wear;

/** Transient disclosure, scoped to the current foreground pause. No estimation. */
final class PauseStartDetail {
    record Target(long start, long end, boolean confirmed) {}
    record Detail(Long startMillis) {}
    private Target opened;

    Target target(boolean visible, boolean confirmed, long start, long end, long now) {
        if (!visible || end <= now) {
            opened = null;
            return null;
        }
        var target = new Target(start, end, confirmed && start > 0 && start <= now);
        // Keep a known pause open after a witnessed extension; nothing else inherits it.
        if (opened != null && !opened.equals(target)) {
            if (opened.confirmed() && target.confirmed() && opened.start() == target.start()) {
                opened = target;
            } else if (opened.start() == target.start() && opened.end() == target.end()) {
                // Witness loss never leaves an old time displayed.
                opened = target;
            } else {
                opened = null;
            }
        }
        return target;
    }

    void toggle(Target expected, Target current) {
        if (expected == null || !expected.equals(current)) return;
        opened = current.equals(opened) ? null : current;
    }

    /** Whole elapsed minutes only when the explicit details panel is open and witnessed. */
    int elapsedMinutes(Target current, long observedMillis) {
        var detail = detail(current);
        if (detail == null || detail.startMillis() == null || observedMillis < 0
                || observedMillis >= current.end() - current.start()) return -1;
        return (int) (observedMillis / 60_000L);
    }

    Detail detail(Target current) {
        if (current == null || !current.equals(opened)) return null;
        return new Detail(current.confirmed() ? current.start() : null);
    }
}
