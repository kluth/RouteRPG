package app.kiloquest.wear;

/** A single short-lived receipt for a verified five-minute extension. */
record PauseExtensionUndo(long start, long originalEnd, long extendedEnd, long wallAt, long elapsedAt) {
    private static final long EXTEND_MS = 300_000L;
    private static final long WINDOW_MS = 10_000L;
    private static final long CLOCK_TOLERANCE = 1_000L;

    static PauseExtensionUndo record(long start, long original, long extended, long wall, long elapsed) {
        return start > 0 && start <= wall && original > wall && extended > original
            && extended - original == EXTEND_MS && elapsed >= 0
            ? new PauseExtensionUndo(start, original, extended, wall, elapsed) : null;
    }

    boolean available(boolean isBreak, long currentStart, long currentEnd, long wall, long elapsed) {
        if (!isBreak || currentStart != start || currentEnd != extendedEnd
                || wall < wallAt || wall >= originalEnd || elapsed < elapsedAt) return false;
        long age = elapsed - elapsedAt;
        return age < WINDOW_MS && age < originalEnd - wallAt && Math.abs((wall - wallAt) - age) <= CLOCK_TOLERANCE;
    }
}
