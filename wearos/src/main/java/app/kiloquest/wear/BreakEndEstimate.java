package app.kiloquest.wear;

import java.time.ZoneId;
import java.util.Objects;

/** Ephemeral preview for the normal configured break, never a timer input. */
record BreakEndEstimate(Integer storedDuration, long wall, long elapsed, ZoneId zone) {
    private static final long VIEW_MS = 60_000L;
    private static final long CLOCK_SKEW_MS = 2_000L;

    int minutes() { return PausePlan.validMinutes(storedDuration == null ? 0 : storedDuration, true); }

    long plannedEnd() { return PausePlan.deadline(wall, minutes(), true); }

    boolean stillCurrent(Integer current, long now, long sinceBoot, ZoneId currentZone) {
        long age = sinceBoot - elapsed;
        if (age < 0 || age >= VIEW_MS || now < wall || !zone.equals(currentZone) || !Objects.equals(storedDuration, current))
            return false;
        long ageDifference = now - wall - age;
        return ageDifference >= -CLOCK_SKEW_MS && ageDifference <= CLOCK_SKEW_MS;
    }
}
