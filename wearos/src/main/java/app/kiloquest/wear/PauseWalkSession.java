package app.kiloquest.wear;

/** Foreground-controlled duration on a single known local break; no sensor or history. */
final class PauseWalkSession {
    private static final long MAX_PAUSE_MS = 30 * 60_000L;

    enum Stage { READY, RUNNING, ENDED }
    record Owner(long start, long end) {}
    record Display(Owner owner, Stage stage, int minutes) {}
    private Owner owner;
    private long started, ended = -1;

    static Owner owner(boolean isBreak, long start, long end, long wallNow) {
        if (!isBreak || start <= 0 || start > wallNow || end <= start || end - start > MAX_PAUSE_MS) return null;
        return new Owner(start, end);
    }

    Display read(Owner current, long wallNow, long elapsedNow) {
        if (owner != null && (!owner.equals(current) || elapsedNow < started
                || (ended >= 0 && elapsedNow < ended))) clear();
        if (current == null || elapsedNow < 0) return null;
        if (owner == null) return wallNow < current.end() ? new Display(current, Stage.READY, 0) : null;
        // An already started walk may be ended by hand even after its pause expires.
        long until = ended >= 0 ? ended : elapsedNow;
        int minutes = (int) Math.min(Integer.MAX_VALUE, (until - started) / 60_000L);
        return new Display(current, ended >= 0 ? Stage.ENDED : Stage.RUNNING, minutes);
    }

    boolean act(Display shown, Owner current, long wallNow, long elapsedNow) {
        Display now = read(current, wallNow, elapsedNow);
        if (shown == null || now == null || !shown.owner().equals(now.owner()) || shown.stage() != now.stage())
            return false;
        switch (now.stage()) {
            case READY -> { owner = current; started = elapsedNow; }
            case RUNNING -> ended = elapsedNow;
            case ENDED -> clear();
        }
        return true;
    }

    private void clear() {
        owner = null;
        started = 0;
        ended = -1;
    }
}
