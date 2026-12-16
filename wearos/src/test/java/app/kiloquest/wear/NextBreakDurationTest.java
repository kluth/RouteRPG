package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public final class NextBreakDurationTest {
    @Test public void onlyExplicitIdlePlanningWithAlternateExistingPreset() {
        assertTrue(NextBreakDuration.canQueue(true, true, 15, 10));
        assertFalse(NextBreakDuration.canQueue(true, true, 10, 10));
        assertFalse(NextBreakDuration.canQueue(true, true, 25, 10));
        assertFalse(NextBreakDuration.canQueue(false, true, 15, 10));
        assertFalse(NextBreakDuration.canQueue(true, false, 15, 10));
        assertNull(NextBreakDuration.pending("15"));
        assertEquals(Integer.valueOf(15), NextBreakDuration.pending(15));
    }

    @Test public void exactQueuedStartIsConsumedAndSecondPressCannotRestartAlreadyRunningPause() {
        long now = 1000;
        var start = NextBreakDuration.regularStart(true, false, now + 900_000, now, 10, 15);
        assertEquals(PausePlan.deadline(now, 15, true), start.deadline());
        assertTrue(start.consume());
        assertNull(NextBreakDuration.regularStart(true, true, start.deadline(), now + 1, 10, null));
        var afterStop = NextBreakDuration.regularStart(true, false, 0, now + 2, 10, null);
        assertEquals(PausePlan.deadline(now + 2, 10, true), afterStop.deadline());
        assertFalse(afterStop.consume());
        assertNull(NextBreakDuration.regularStart(false, false, 0, now, 10, 15));
    }

    @Test public void cancelCorruptAndUnrelatedShortPauseDoNotAlterStandardOrQueuedDuration() {
        long now = 1000;
        var cleared = NextBreakDuration.regularStart(true, false, 0, now, 10, null);
        assertEquals(PausePlan.deadline(now, 10, true), cleared.deadline());
        var invalid = NextBreakDuration.regularStart(true, false, 0, now, 10, 25);
        assertEquals(cleared.deadline(), invalid.deadline());
        assertTrue(invalid.consume());
        Object queued = 20;
        // The separate short/instant starts keep their existing deadline math and do not read this memo.
        assertEquals(now + 5 * 60_000, PausePlan.deadline(now, PausePlan.SHORT_BREAK_MINUTES, true));
        assertEquals(now + 25 * 60_000, PausePlan.oneOffBreakDeadline(true, 0L, 10, 25, now));
        assertEquals(Integer.valueOf(20), NextBreakDuration.pending(queued));
    }
}
