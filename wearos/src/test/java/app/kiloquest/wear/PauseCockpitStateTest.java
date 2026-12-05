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

    @Test public void elapsedProgressClampsAndWaitsForUsableStart() {
        assertEquals(-1, PauseCockpitState.progress(0, 200, 150));
        assertEquals(-1, PauseCockpitState.progress(200, 200, 200));
        assertEquals(0, PauseCockpitState.progress(100, 200, 80));
        assertEquals(50, PauseCockpitState.progress(100, 200, 150));
        assertEquals(100, PauseCockpitState.progress(100, 200, 220));
    }
}
