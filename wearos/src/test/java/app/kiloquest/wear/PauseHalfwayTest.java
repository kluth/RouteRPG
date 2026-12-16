package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public class PauseHalfwayTest {
    @Test public void hiddenUntilOpenedAndClosesExplicitly() {
        var model = new PauseHalfway();
        var t = model.target(true, 1000, 2000, 1499);
        assertNull(model.visible(t));
        model.toggle(t, t);
        assertEquals(PauseHalfway.Status.BEFORE, model.visible(t));
        assertEquals(PauseHalfway.Status.REACHED, model.visible(model.target(true, 1000, 2000, 1500)));
        model.toggle(t, t);
        assertNull(model.visible(t));
    }

    @Test public void storesNoFalseProgressAfterExtensionAndRejectsLateTap() {
        var model = new PauseHalfway();
        var old = model.target(true, 1000, 2001, 1501);
        assertEquals(PauseHalfway.Status.REACHED, old.status());
        model.toggle(old, old);
        var extended = model.target(true, 1000, 3000, 1501);
        assertEquals(PauseHalfway.Status.BEFORE, model.visible(extended));
        model.toggle(old, extended);
        assertEquals(PauseHalfway.Status.BEFORE, model.visible(extended));
        assertEquals(2, PausePlan.secondsRemaining(extended.end(), 1501));
    }

    @Test public void stopBackgroundExpiryOrReplacementDropsDisclosure() {
        var model = new PauseHalfway();
        var original = model.target(true, 1000, 2000, 1499);
        model.toggle(original, original);
        assertNull(model.target(false, 1000, 2000, 1499));
        assertNull(model.visible(model.target(true, 1000, 2000, 1499)));
        model.toggle(original, original);
        var next = model.target(true, 1500, 3000, 1501);
        model.toggle(original, next);
        assertNull(model.visible(next));
        assertNull(model.target(true, 1500, 3000, 3000));
        assertNull(model.target(true, 1500, 3000, 1499));
        assertNull(model.target(true, 0, 3000, 1499));
    }

    @Test public void usesRealWitnessForUnconfirmedOrBadClock() {
        var model = new PauseHalfway();
        var witness = new LastPauseClosure();
        assertNull(model.target(witness.activelyObserved(true, 1000, 8000, 1000, 1000), 1000, 8000, 1000));
        witness.started(true, 1000, 1000, 8000);
        var t = model.target(witness.activelyObserved(true, 1000, 8000, 1000, 1000), 1000, 8000, 1000);
        assertNotNull(t);
        model.toggle(t, t);
        assertNull(model.target(witness.activelyObserved(true, 1000, 8000, 3001, 1000), 1000, 8000, 3001));
    }
}
