package app.kiloquest.wear;

final class CockpitTouchProtection {
    record Pause(long start, long end) {
        static Pause active(boolean pause, long start, long end, long now) {
            return pause && start > 0 && start <= now && end > now ? new Pause(start, end) : null;
        }
    }

    private Pause guarded;
    boolean locked(Pause current) {
        if (guarded != null && (current == null || guarded.start() != current.start()
                || current.end() < guarded.end())) guarded = null;
        return guarded != null;
    }

    void toggle(Pause shown, Pause current) {
        if (shown == null || !shown.equals(current)) return;
        guarded = locked(current) ? null : current;
    }
}
