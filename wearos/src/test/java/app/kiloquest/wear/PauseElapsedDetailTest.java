package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public final class PauseElapsedDetailTest {
    @Test public void actualElapsedClockUsesFlooredMinutesAndOnlyOpenedDetail() {
        var witness = new LastPauseClosure();
        var panel = new PauseStartDetail();
        long start = 10_000, atStart = 5_000, end = start + 5 * 60_000;
        witness.started(true, start, atStart, end);
        var target = panel.target(true, true, start, end, start + 60_001);
        assertEquals(-1, panel.elapsedMinutes(target, 60_001));
        panel.toggle(target, target);
        // A small wall-clock correction within tolerance does not drive the displayed duration.
        assertEquals(0, panel.elapsedMinutes(target,
            witness.activeElapsedMillis(true, start, end, start + 60_001, atStart + 59_999)));
        assertEquals(1, panel.elapsedMinutes(target,
            witness.activeElapsedMillis(true, start, end, start + 60_001, atStart + 60_000)));
    }

    @Test public void actualExtensionDoesNotResetElapsedAndDoesNotMutateTimer() {
        var witness = new LastPauseClosure();
        var panel = new PauseStartDetail();
        long start = 10_000, atStart = 5_000, end = start + 5 * 60_000, extended = end + 5 * 60_000;
        witness.started(true, start, atStart, end);
        var target = panel.target(true, true, start, end, start + 120_000);
        panel.toggle(target, target);
        witness.extended(start, end, extended, start + 120_000, atStart + 120_000);
        var next = panel.target(true, true, start, extended, start + 120_000);
        assertEquals(2, panel.elapsedMinutes(next,
            witness.activeElapsedMillis(true, start, extended, start + 120_000, atStart + 120_000)));
        assertEquals(480, PausePlan.secondsRemaining(extended, start + 120_000));
    }

    @Test public void processLossClockDiscontinuityOrExpiredPauseCannotInventElapsed() {
        var missing = new LastPauseClosure();
        var panel = new PauseStartDetail();
        long start = 10_000, atStart = 5_000, end = start + 60_000;
        assertEquals(-1, missing.activeElapsedMillis(true, start, end, start, atStart));
        var witness = new LastPauseClosure();
        witness.started(true, start, atStart, end);
        assertEquals(-1, witness.activeElapsedMillis(true, start, end, start + 2_001, atStart));
        witness.started(true, start, atStart, end);
        assertEquals(-1, witness.activeElapsedMillis(true, start, end, end, atStart + 60_000));
        var target = panel.target(true, false, start, end, start);
        panel.toggle(target, target);
        assertEquals(-1, panel.elapsedMinutes(target, 0));
        assertNull(panel.target(false, true, start, end, start));
    }
}
