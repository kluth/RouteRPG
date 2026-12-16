package app.kiloquest.wear;

/** Passive review of configured standard durations, not a transfer or a timer. */
final class IntervalMigrationReview {
    private boolean open;

    void toggle(boolean idle) {
        open = idle && !open;
    }

    IntervalPairDraft.Pair render(boolean idle, IntervalPairDraft.Source standard) {
        if (!idle || standard == null) open = false;
        return open && standard != null ? standard.effective() : null;
    }
}
