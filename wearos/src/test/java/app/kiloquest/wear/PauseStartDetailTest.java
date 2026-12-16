package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public class PauseStartDetailTest {
    @Test public void actualWitnessKeepsOpeningAndOriginalStartAcrossExtension() {
        var model = new PauseStartDetail();
        var witness = new LastPauseClosure();
        witness.started(true, 1000, 1000, 8000);
        var t = model.target(true, witness.activelyObserved(true, 1000, 8000, 2000, 2000), 1000, 8000, 2000);
        assertNull(model.detail(t));
        model.toggle(t, t);
        assertEquals(Long.valueOf(1000), model.detail(t).startMillis());
        witness.extended(1000, 8000, 9000, 2000, 2000);
        var extended = model.target(true, witness.activelyObserved(true, 1000, 9000, 2000, 2000), 1000, 9000, 2000);
        assertEquals(Long.valueOf(1000), model.detail(extended).startMillis());
        assertEquals(7, PausePlan.secondsRemaining(extended.end(), 2000));
    }

    @Test public void missingFutureAndUnprovenStartAreExplicitlyUnavailableWhenOpened() {
        for (long start : new long[]{0, 2000, 4000}) {
            var model = new PauseStartDetail();
            var t = model.target(true, false, start, 9000, 3000);
            assertNull(model.detail(t));
            model.toggle(t, t);
            assertNotNull(model.detail(t));
            assertNull(model.detail(t).startMillis());
        }
    }

    @Test public void witnessLossImmediatelyClearsPreviouslyShownTime() {
        var model = new PauseStartDetail();
        var t = model.target(true, true, 1000, 9000, 1100);
        model.toggle(t, t);
        var lost = model.target(true, false, 1000, 9000, 3201);
        assertNull(model.detail(lost).startMillis());
        model.toggle(t, lost); // stale click does not re-open or close a revised target.
        assertNotNull(model.detail(lost));
    }

    @Test public void backgroundReplacementAndExpiryDoNotCarryDisclosureForward() {
        var model = new PauseStartDetail();
        var t = model.target(true, true, 1000, 9000, 1100);
        model.toggle(t, t);
        var replaced = model.target(true, true, 1200, 9500, 1200);
        model.toggle(t, replaced);
        assertNull(model.detail(replaced));
        model.toggle(replaced, replaced);
        assertNull(model.target(false, true, 1200, 9500, 1300));
        assertNull(model.detail(model.target(true, true, 1200, 9500, 1300)));
        assertNull(model.target(true, true, 1200, 9500, 9500));
    }
}
