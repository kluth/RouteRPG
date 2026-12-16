package app.kiloquest.wear;

/** One optional activity-local target for an exact local walk's pause owner. */
final class WalkTurnaround {
    private static final long DRIFT_MS = 2_000L;
    record Display(long atWall, long leftMillis) {}
    private record Target(PauseWalkSession.Owner owner, long wall, long elapsed, long duration) {}
    private Target target;

    boolean set(PauseWalkSession.Owner owner, long wall, long elapsed, int minutes) {
        if (owner == null || wall < owner.start() || wall >= owner.end() || elapsed < 0
                || (minutes != 5 && minutes != 10 && minutes != 15)) return false;
        long length = minutes * 60_000L;
        if (wall > Long.MAX_VALUE - length || elapsed > Long.MAX_VALUE - length) return false;
        target = new Target(owner, wall, elapsed, length);
        return true;
    }

    Display read(PauseWalkSession.Owner owner, long wall, long elapsed) {
        Target saved = target;
        if (saved == null) return null;
        if (!saved.owner().equals(owner) || wall < saved.wall() || elapsed < saved.elapsed()) {
            clear();
            return null;
        }
        long age = elapsed - saved.elapsed();
        if (Math.abs((wall - saved.wall()) - age) > DRIFT_MS) {
            clear();
            return null;
        }
        return new Display(saved.wall() + saved.duration(), Math.max(0, saved.duration() - age));
    }

    void clear() { target = null; }
}
