package app.kiloquest.wear;

import java.util.function.Supplier;

/** A single explicit read while the idle planner is open, never a monitor. */
final class PlannerBatteryCheck {
    record Snapshot(int percent, boolean systemLow) {
        static Snapshot fromSystem(int level, int scale, boolean systemLow) {
            int percent = scale > 0 && level >= 0 && level <= scale
                ? (int) (100L * level / scale) : -1;
            return new Snapshot(percent, systemLow);
        }
    }

    private Snapshot shown;

    void toggle(boolean foreground, boolean idle, Supplier<Snapshot> readOnce) {
        if (!foreground || !idle || shown != null) {
            shown = null;
            return;
        }
        var fresh = readOnce.get();
        shown = fresh == null ? Snapshot.fromSystem(-1, -1, false) : fresh;
    }

    Snapshot showWhile(boolean allowed) {
        if (!allowed) shown = null;
        return shown;
    }
}
