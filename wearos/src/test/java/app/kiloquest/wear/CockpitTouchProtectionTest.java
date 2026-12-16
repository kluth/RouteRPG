package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CockpitTouchProtectionTest {
    @Test public void activePauseCanLockAndUnlockWithoutTimerMutation() {
        var model = new CockpitTouchProtection();
        var pause = CockpitTouchProtection.Pause.active(true, 10, 50, 20);
        model.toggle(pause, pause);
        assertTrue(model.locked(pause));
        model.toggle(pause, pause);
        assertFalse(model.locked(pause));
    }

    @Test public void extensionRetainsProtectionWhileExpiryOrReplacementDropsIt() {
        var model = new CockpitTouchProtection();
        var first = new CockpitTouchProtection.Pause(10, 50);
        model.toggle(first, first);
        var extended = new CockpitTouchProtection.Pause(10, 60);
        assertTrue(model.locked(extended));
        model.toggle(first, extended);
        assertTrue(model.locked(extended));
        assertFalse(model.locked(CockpitTouchProtection.Pause.active(true, 10, 60, 60)));
        assertFalse(model.locked(extended));
        model.toggle(extended, extended);
        assertFalse(model.locked(new CockpitTouchProtection.Pause(55, 80)));
    }
}
