package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class IntervalResetUndoTest {
    @Test public void actualChangeCanBeRestoredOnlyInIdleWithNoNewSettings() {
        int drive = java.util.Arrays.stream(PausePlan.options(false))
            .filter(value -> value != PausePlan.defaultMinutes(false)).findFirst().orElseThrow();
        var original = IntervalPairDraft.Source.capture(drive, null);
        var cleared = IntervalPairDraft.Source.capture(null, null);
        assertSame(original, IntervalResetUndo.receipt(original));
        assertNull(IntervalResetUndo.receipt(cleared));
        assertNull(IntervalResetUndo.receipt(IntervalPairDraft.Source.capture(-1, null)));
        assertTrue(IntervalResetUndo.canRestore(original, cleared, true));
        assertFalse(IntervalResetUndo.canRestore(original, cleared, false));
        assertFalse(IntervalResetUndo.canRestore(original,
            IntervalPairDraft.Source.capture(null, PausePlan.defaultMinutes(true)), true));
    }
}
