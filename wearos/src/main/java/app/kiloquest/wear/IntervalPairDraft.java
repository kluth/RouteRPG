package app.kiloquest.wear;

/** Foreground proposal using the existing presets; returns one complete edit or none. */
final class IntervalPairDraft {
    record Pair(int drive, int pause) {}
    record Source(Integer drive, Integer pause) {
        static Source capture(Object drive, Object pause) {
            if (drive != null && !(drive instanceof Integer) || pause != null && !(pause instanceof Integer)) return null;
            return new Source((Integer) drive, (Integer) pause);
        }
        Pair effective() {
            return new Pair(PausePlan.validMinutes(drive == null ? 0 : drive, false),
                PausePlan.validMinutes(pause == null ? 0 : pause, true));
        }
    }

    private Source basis;
    private Pair draft;
    private boolean stale;

    void open(boolean available, Source current) {
        if (!available || current == null) return;
        basis = current;
        draft = current.effective();
        stale = false;
    }

    Pair preview(boolean available, Source current) {
        if (!available) { cancel(); return null; }
        if (basis != null && !basis.equals(current)) {
            cancel();
            stale = true;
        }
        return draft;
    }

    Pair original() { return basis == null ? null : basis.effective(); }
    boolean stale() { return stale; }

    void advance(boolean available, Source current, boolean pause) {
        var proposal = preview(available, current);
        if (proposal == null) return;
        draft = pause ? new Pair(proposal.drive(), next(proposal.pause(), true))
            : new Pair(next(proposal.drive(), false), proposal.pause());
    }

    Pair apply(boolean available, Source current) {
        var proposal = preview(available, current);
        if (proposal == null || proposal.equals(original())) return null;
        cancel();
        return proposal;
    }

    void cancel() {
        basis = null;
        draft = null;
        stale = false;
    }

    private static int next(int current, boolean pause) {
        int[] values = PausePlan.options(pause);
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) return values[(i + 1) % values.length];
        }
        return values[0];
    }
}
