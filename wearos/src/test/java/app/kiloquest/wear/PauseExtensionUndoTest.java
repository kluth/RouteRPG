package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PauseExtensionUndoTest {
    @Test public void onlyExactExtensionOfSameLivePauseWithinTenSecondsQualifies() {
        var undo = PauseExtensionUndo.record(1_000, 30_000, 330_000, 10_000, 40_000);
        assertNotNull(undo);
        assertTrue(undo.available(true, 1_000, 330_000, 19_999, 49_999));
        assertFalse(undo.available(true, 1_000, 330_000, 20_000, 50_000));
        assertFalse(undo.available(true, 2_000, 330_000, 11_000, 41_000));
        assertFalse(undo.available(true, 1_000, 630_000, 11_000, 41_000));
        assertFalse(undo.available(false, 1_000, 330_000, 11_000, 41_000));
        assertNull(PauseExtensionUndo.record(1_000, 30_000, 300_000, 10_000, 40_000));
    }

    @Test public void removingOnlyLatestExtensionPreservesObservedStartAndEarlierExtension() {
        var witness = new LastPauseClosure();
        witness.started(true, 1_000, 10_000, 601_000);
        witness.extended(1_000, 601_000, 901_000, 2_000, 11_000);
        witness.extended(1_000, 901_000, 1_201_000, 3_000, 12_000);
        witness.extensionUndone(1_000, 1_201_000, 901_000, 4_000, 13_000);
        assertEquals(3_000, witness.activeElapsedMillis(true, 1_000, 901_000, 4_000, 13_000));
        assertEquals(new PauseEndComparison(601_000, 901_000),
            witness.activeEndComparison(true, 1_000, 901_000, 4_000, 13_000));
    }

    @Test public void originalExpiryAndClockDisagreementInvalidateReceipt() {
        var undo = PauseExtensionUndo.record(1_000, 14_000, 314_000, 10_000, 40_000);
        assertFalse(undo.available(true, 1_000, 314_000, 14_000, 44_000));
        assertFalse(undo.available(true, 1_000, 314_000, 13_999, 40_100));
        assertFalse(undo.available(true, 1_000, 314_000, 9_999, 40_100));
        assertFalse(undo.available(true, 1_000, 314_000, 10_100, 39_999));
    }
}
