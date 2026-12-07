package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PauseCockpitStateTest {
    @Test public void showsOnlyActiveBreakAndNeverDrivingIdleOrExactDeadline() {
        assertTrue(PauseCockpitState.active(true, 101, 100));
        assertFalse(PauseCockpitState.active(false, 101, 100));
        assertFalse(PauseCockpitState.active(true, 100, 100));
        assertFalse(PauseCockpitState.active(true, 99, 100));
        assertFalse(PauseCockpitState.active(true, 0, 100));
    }

    @Test public void activeCountdownKeepsMinuteBoundaryAndStopsAtDeadline() {
        long end = 300_000L;
        long[][] cases = {
            {60_001L, 61L}, {60_000L, 60L}, {59_001L, 60L}, {59_000L, 59L},
            {1L, 1L}, {0L, -1L},
        };
        for (long[] sample : cases) {
            long now = end - sample[0];
            boolean active = PauseCockpitState.active(true, end, now);
            long displayedSeconds = active ? PausePlan.secondsRemaining(end, now) : -1;
            assertEquals("remaining milliseconds: " + sample[0], sample[1], displayedSeconds);
        }
    }

    @Test public void elapsedProgressClampsAndWaitsForUsableStart() {
        assertEquals(-1, PauseCockpitState.progress(0, 200, 150));
        assertEquals(-1, PauseCockpitState.progress(200, 200, 200));
        assertEquals(0, PauseCockpitState.progress(100, 200, 80));
        assertEquals(50, PauseCockpitState.progress(100, 200, 150));
        assertEquals(100, PauseCockpitState.progress(100, 200, 220));
    }
}
