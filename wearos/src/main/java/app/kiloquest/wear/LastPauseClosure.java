package app.kiloquest.wear;

/** Optional process-local receipt, not a notification, timeline or another timer. */
final class LastPauseClosure {
    static final LastPauseClosure LOCAL = new LastPauseClosure();
    private static final long CLOCK_TOLERANCE_MS = 2_000;
    private static final long MAX_PAUSE_MS = 30 * 60_000L;
    private static final long TTL_MS = 120_000L;

    enum Cause { ELAPSED, ENDED_BY_YOU }
    private record Observed(long start, long elapsedAtStart, long end, long originalEnd) {}
    record Receipt(Cause cause, long endedAtElapsed, long durationMillis) {}
    private Observed observed;
    private Receipt last;

    void started(boolean isBreak, long start, long elapsedAtStart, long end) {
        observed = null;
        last = null;
        if (isBreak && start > 0 && elapsedAtStart >= 0 && end > start && end - start <= MAX_PAUSE_MS) {
            observed = new Observed(start, elapsedAtStart, end, end);
        }
    }

    void discardObservation() { observed = null; }

    void extended(long start, long oldEnd, long newEnd, long wallNow, long elapsedNow) {
        if (!activelyObserved(true, start, oldEnd, wallNow, elapsedNow)) return;
        if (newEnd <= oldEnd || newEnd - start > MAX_PAUSE_MS) { discardObservation(); return; }
        observed = new Observed(start, observed.elapsedAtStart(), newEnd, observed.originalEnd());
    }

    void extensionUndone(long start, long extended, long restored, long wallNow, long elapsedNow) {
        if (!activelyObserved(true, start, extended, wallNow, elapsedNow)) return;
        if (restored < observed.originalEnd() || restored >= extended || restored <= wallNow
                || elapsedNow - observed.elapsedAtStart() >= restored - start) {
            discardObservation();
            return;
        }
        observed = new Observed(start, observed.elapsedAtStart(), restored, observed.originalEnd());
    }

    void stopped(boolean isBreak, long start, long end, long wallNow, long elapsedNow) {
        if (activelyObserved(isBreak, start, end, wallNow, elapsedNow)) {
            last = new Receipt(Cause.ENDED_BY_YOU, elapsedNow, elapsedNow - observed.elapsedAtStart());
        }
        // Clearing an already-ended entry is not itself a manual end.
        discardObservation();
    }

    boolean activelyObserved(boolean isBreak, long start, long end, long wallNow, long elapsedNow) {
        sample(isBreak, start, end, wallNow, elapsedNow);
        Observed o = observed;
        // A brief one-clock crossing proves neither active nor ended. Keep the witness.
        return o != null && wallNow < o.end() && elapsedNow - o.elapsedAtStart() < o.end() - o.start();
    }

    long activeElapsedMillis(boolean isBreak, long start, long end, long wallNow, long elapsedNow) {
        return activelyObserved(isBreak, start, end, wallNow, elapsedNow)
            ? elapsedNow - observed.elapsedAtStart() : -1;
    }

    PauseEndComparison activeEndComparison(boolean isBreak, long start, long end, long wallNow, long elapsedNow) {
        if (!activelyObserved(isBreak, start, end, wallNow, elapsedNow) || observed.originalEnd() >= end) return null;
        return new PauseEndComparison(observed.originalEnd(), end);
    }

    void sample(boolean isBreak, long start, long end, long wallNow, long elapsedNow) {
        Observed o = observed;
        if (o == null) return;
        if (!isBreak || start != o.start() || end != o.end()
                || wallNow < start || elapsedNow < o.elapsedAtStart()) {
            discardObservation();
            return;
        }
        long elapsedAge = elapsedNow - o.elapsedAtStart();
        long wallAge = wallNow - start;
        long duration = end - start;
        if (Math.abs(wallAge - elapsedAge) > CLOCK_TOLERANCE_MS) {
            discardObservation();
        } else if (wallNow >= end && elapsedAge >= duration) {
            if (elapsedAge - duration < TTL_MS) last = new Receipt(Cause.ELAPSED, o.elapsedAtStart() + duration, duration);
            discardObservation();
        }
    }

    Cause closure(long elapsedNow) {
        Receipt receipt = receipt(elapsedNow);
        return receipt == null ? null : receipt.cause();
    }

    boolean removeDuration(Receipt shown, long elapsedNow) {
        Receipt current = receipt(elapsedNow);
        if (shown == null || shown != current || current.durationMillis() < 0) return false;
        last = new Receipt(current.cause(), current.endedAtElapsed(), -1);
        return true;
    }

    Receipt receipt(long elapsedNow) {
        Receipt receipt = last;
        if (receipt == null) return null;
        if (elapsedNow < receipt.endedAtElapsed() || elapsedNow - receipt.endedAtElapsed() >= TTL_MS) {
            last = null;
            return null;
        }
        return receipt;
    }
}
