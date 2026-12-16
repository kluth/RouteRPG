package app.kiloquest.wear;

/** One transient confirmation for the planner's existing stop action. No timer or alert writes. */
final class PauseStopConfirmation {
    enum Request { IGNORED, DIRECT, CONFIRM }
    record Timer(boolean isBreak, long start, long end) {}
    private record Pending(Timer timer, long wall, long elapsed) {}
    private Pending pending;

    Request request(boolean resumed, Timer timer, long wall, long elapsed) {
        if (!resumed || timer == null || timer.end() <= 0 || pending != null) return Request.IGNORED;
        if (!timer.isBreak() || timer.end() <= wall) return Request.DIRECT;
        pending = new Pending(timer, wall, elapsed);
        return Request.CONFIRM;
    }

    boolean visible(boolean resumed, Timer current, long wall, long elapsed) {
        var p = pending;
        if (p == null) return false;
        if (!resumed || !p.timer().equals(current) || wall >= p.timer().end()
                || wall < p.wall() || elapsed < p.elapsed()
                || Math.abs((wall - p.wall()) - (elapsed - p.elapsed())) > 2_000) {
            cancel();
            return false;
        }
        return true;
    }

    boolean confirm(boolean resumed, Timer current, long wall, long elapsed) {
        boolean valid = visible(resumed, current, wall, elapsed);
        cancel();  // A positive confirmation is consumable at most once.
        return valid;
    }

    void cancel() { pending = null; }
}
