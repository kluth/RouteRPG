package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CockpitPausePurposeTest {
    @Test public void onlyOpenCurrentPauseCanBeChangedOrCleared() {
        var purpose = new CockpitPausePurpose();
        var pause = new CockpitTouchProtection.Pause(10, 50);
        var extended = new CockpitTouchProtection.Pause(10, 60);
        assertFalse(purpose.select(pause, pause, CockpitPausePurpose.Choice.SNACK, false));
        assertTrue(purpose.select(pause, pause, CockpitPausePurpose.Choice.SNACK, true));
        assertEquals(CockpitPausePurpose.Choice.SNACK, purpose.read(extended));
        assertFalse(purpose.select(pause, extended, null, true));
        assertTrue(purpose.select(extended, extended, null, true));
        assertNull(purpose.read(extended));
    }

    @Test public void expiryAndReplacementForgetThePreviousPurpose() {
        var purpose = new CockpitPausePurpose();
        var first = new CockpitTouchProtection.Pause(10, 50);
        var newer = new CockpitTouchProtection.Pause(55, 80);
        assertTrue(purpose.select(first, first, CockpitPausePurpose.Choice.RESTROOM, true));
        assertNull(purpose.read(newer));
        assertNull(purpose.read(first));
        assertTrue(purpose.select(newer, newer, CockpitPausePurpose.Choice.STRETCH, true));
        assertNull(purpose.read(null));
    }
}
