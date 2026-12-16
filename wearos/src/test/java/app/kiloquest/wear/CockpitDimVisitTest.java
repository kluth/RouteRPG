package app.kiloquest.wear;

import org.junit.Test;
import static org.junit.Assert.*;

public final class CockpitDimVisitTest {
    @Test public void canToggleOnlyForTheCurrentShownPauseAndReturnsToNormal() {
        var mode = new CockpitDimVisit();
        mode.toggle(true, false, 1, 2);
        assertFalse(mode.shown(true, false, 2));
        mode.toggle(true, false, 2, 2);
        assertTrue(mode.shown(true, false, 2));
        mode.toggle(true, false, 2, 2);
        assertFalse(mode.shown(true, false, 2));
    }

    @Test public void contrastBackgroundPauseExpiryAndReplacementResetMode() {
        var mode = new CockpitDimVisit();
        mode.toggle(true, false, 2, 2);
        assertFalse(mode.shown(true, true, 2));
        assertFalse(mode.shown(true, false, 2));
        mode.toggle(true, false, 2, 2);
        assertFalse(mode.shown(false, false, 2));
        assertFalse(mode.shown(true, false, 2));
        mode.toggle(true, false, 2, 2);
        assertFalse(mode.shown(true, false, 0));
        mode.toggle(true, false, 2, 2);
        assertFalse(mode.shown(true, false, 3));
    }
}
