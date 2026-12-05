package app.kiloquest.wear;

/** Pure read model for the single, existing local pause timer. */
final class PauseCockpitState {
    private PauseCockpitState() {}

    static boolean active(boolean isBreak, long end, long now) {
        return isBreak && end > 0 && end > now;
    }

    static int progress(long start, long end, long now) {
        if (start <= 0 || end <= start) return -1;
        if (now <= start) return 0;
        if (now >= end) return 100;
        return (int) Math.round(100.0 * (now - start) / (end - start));
    }
}
