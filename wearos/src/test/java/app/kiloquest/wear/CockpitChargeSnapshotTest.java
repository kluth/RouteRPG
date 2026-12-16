package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CockpitChargeSnapshotTest {
    @Test public void showsOnlyKnownChargingForSameForegroundPause() {
        var model = new CockpitChargeSnapshot();
        var pause = new CockpitTouchProtection.Pause(10, 50);
        model.opened(null, true);
        assertFalse(model.show(true, pause));
        model.opened(pause, false);
        assertFalse(model.show(true, pause));
        model.opened(pause, true);
        assertTrue(model.show(true, new CockpitTouchProtection.Pause(10, 60)));
        assertFalse(model.show(false, pause));
        assertFalse(model.show(true, pause));
    }

    @Test public void expiryOrReplacementDiscardsOldSystemReading() {
        var model = new CockpitChargeSnapshot();
        var pause = new CockpitTouchProtection.Pause(10, 50);
        model.opened(pause, true);
        assertFalse(model.show(true, new CockpitTouchProtection.Pause(20, 60)));
        assertFalse(model.show(true, pause));
        model.opened(pause, true);
        assertFalse(model.show(true, null));
    }
}
