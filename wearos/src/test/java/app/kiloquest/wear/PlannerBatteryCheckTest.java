package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlannerBatteryCheckTest {
    @Test public void ineligibleClicksAndRepeatedRefreshNeverReadAndReopeningReadsOnce() {
        var check = new PlannerBatteryCheck();
        int[] reads = {0};
        var battery = PlannerBatteryCheck.Snapshot.fromSystem(1, 4, false);
        java.util.function.Supplier<PlannerBatteryCheck.Snapshot> system = () -> {
            reads[0]++;
            return battery;
        };
        check.toggle(false, true, system);
        check.toggle(true, false, system);
        assertNull(check.showWhile(true));
        assertEquals(0, reads[0]);
        check.toggle(true, true, system);
        assertSame(battery, check.showWhile(true));
        assertSame(battery, check.showWhile(true));
        assertEquals(1, reads[0]);
        check.toggle(true, true, system);
        assertNull(check.showWhile(true));
        check.toggle(true, true, system);
        assertEquals(2, reads[0]);
    }

    @Test public void lossOfIdleOrForegroundDropsTheStaleReading() {
        var check = new PlannerBatteryCheck();
        check.toggle(true, true, () -> PlannerBatteryCheck.Snapshot.fromSystem(12, 100, true));
        assertTrue(check.showWhile(true).systemLow());
        assertNull(check.showWhile(false));
        assertNull(check.showWhile(true));
    }

    @Test public void malformedAndMissingReadingsAreUnknownAndOnlyTheSystemSignalsLow() {
        var check = new PlannerBatteryCheck();
        check.toggle(true, true, () -> null);
        assertEquals(-1, check.showWhile(true).percent());
        assertFalse(check.showWhile(true).systemLow());
        assertEquals(-1, PlannerBatteryCheck.Snapshot.fromSystem(-1, 100, false).percent());
        assertEquals(-1, PlannerBatteryCheck.Snapshot.fromSystem(1, 0, false).percent());
        assertEquals(-1, PlannerBatteryCheck.Snapshot.fromSystem(101, 100, true).percent());
        assertTrue(PlannerBatteryCheck.Snapshot.fromSystem(101, 100, true).systemLow());
        assertFalse(PlannerBatteryCheck.Snapshot.fromSystem(1, 100, false).systemLow());
        assertEquals(0, PlannerBatteryCheck.Snapshot.fromSystem(0, 100, true).percent());
        assertEquals(100, PlannerBatteryCheck.Snapshot.fromSystem(Integer.MAX_VALUE, Integer.MAX_VALUE, false).percent());
        assertEquals(33, PlannerBatteryCheck.Snapshot.fromSystem(1, 3, false).percent());
    }
}
