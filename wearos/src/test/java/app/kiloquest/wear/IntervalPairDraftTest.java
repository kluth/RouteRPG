package app.kiloquest.wear;

import static org.junit.Assert.*;
import org.junit.Test;

public final class IntervalPairDraftTest {
    @Test public void previewsBothAndReturnsOneCompleteEditOnlyOnApply() {
        var model = new IntervalPairDraft();
        var current = IntervalPairDraft.Source.capture(60, 10);
        model.open(true, current);
        assertEquals(new IntervalPairDraft.Pair(60, 10), model.preview(true, current));
        assertNull(model.apply(true, current));
        model.advance(true, current, false);
        model.advance(true, current, true);
        assertEquals(new IntervalPairDraft.Pair(90, 15), model.preview(true, current));
        assertEquals(new IntervalPairDraft.Pair(60, 10), model.original());
        assertEquals(new IntervalPairDraft.Pair(90, 15), model.apply(true, current));
        assertNull(model.apply(true, current));
    }

    @Test public void exactExternalChangesAndEvenDefaultMaterializationRejectStaleDraft() {
        var model = new IntervalPairDraft();
        var absent = IntervalPairDraft.Source.capture(null, 5);
        var explicitlyDefault = IntervalPairDraft.Source.capture(90, 5);
        model.open(true, absent);
        model.advance(true, absent, false);
        assertNull(model.apply(true, explicitlyDefault));
        assertTrue(model.stale());
        model.open(true, explicitlyDefault);
        var changed = IntervalPairDraft.Source.capture(90, 20);
        assertNull(model.apply(true, changed));
        assertTrue(model.stale());
    }

    @Test public void idleLossCancelAndMalformedStateDoNotReturnAnEditOrTouchTimerMath() {
        var model = new IntervalPairDraft();
        var initial = IntervalPairDraft.Source.capture(120, 20);
        model.open(true, initial);
        model.advance(true, initial, false);
        model.advance(true, initial, true);
        assertEquals(new IntervalPairDraft.Pair(45, 5), model.preview(true, initial));
        model.cancel();
        assertNull(model.apply(true, initial));
        var active = java.util.Map.of("end", 6000L, "start", 1000L, "break", true);
        model.open(true, initial);
        model.advance(true, initial, true);
        assertNull(model.apply(PracticePause.idleTimerSnapshot(active, "end", "break", "start"), initial));
        assertEquals(5, PausePlan.secondsRemaining((Long) active.get("end"), 1000));
        assertEquals(java.util.Map.of("end", 6000L, "start", 1000L, "break", true), active);
        assertNull(IntervalPairDraft.Source.capture("120", 20));
    }
}
