package app.kiloquest.wear;

import java.time.Instant;
import java.time.ZoneId;
import static org.junit.Assert.*;
import org.junit.Test;

public final class PauseEndComparisonTest {
    @Test public void actualWitnessKeepsOriginalThroughTwoExtensionsEvenAfterOriginalEnds() {
        var w = new LastPauseClosure();
        w.started(true, 1000, 1000, 8000);
        assertNull(w.activeEndComparison(true, 1000, 8000, 1000, 1000));
        w.extended(1000, 8000, 9000, 2000, 2000);
        assertEquals(new PauseEndComparison(8000, 9000), w.activeEndComparison(true, 1000, 9000, 2000, 2000));
        w.extended(1000, 9000, 10000, 3000, 3000);
        assertEquals(new PauseEndComparison(8000, 10000), w.activeEndComparison(true, 1000, 10000, 9000, 9000));
        assertEquals(1, PausePlan.secondsRemaining(10000, 9000));
        assertNull(w.activeEndComparison(true, 1000, 10000, 10000, 10000));
    }

    @Test public void legacyReplacementOrUnwitnessedEndReversalNeverInventComparison() {
        var w = new LastPauseClosure();
        assertNull(w.activeEndComparison(true, 1000, 9000, 1000, 1000));
        w.started(true, 1000, 1000, 8000);
        w.extended(1000, 8000, 9000, 2000, 2000);
        assertNull(w.activeEndComparison(true, 1000, 8000, 2000, 2000));
        assertNull(w.activeEndComparison(true, 1000, 9000, 2000, 2000));
        w.started(true, 3000, 3000, 10000);
        assertNull(w.activeEndComparison(true, 3000, 10000, 3000, 3000));
    }

    @Test public void datesAppearWhenEndsCrossMidnightAndBothOffsetsDisambiguateFallback() {
        var berlin = ZoneId.of("Europe/Berlin");
        long regular = instant("2026-12-15T10:00:00Z");
        assertEquals(new PauseEndComparison.Format(false, false),
            new PauseEndComparison(regular, regular + 300_000).format(berlin));
        var midnight = new PauseEndComparison(instant("2026-12-15T22:59:00Z"), instant("2026-12-15T23:04:00Z"));
        assertEquals(new PauseEndComparison.Format(true, false), midnight.format(berlin));
        var fallback = new PauseEndComparison(instant("2026-10-25T00:58:00Z"), instant("2026-10-25T01:03:00Z"));
        assertEquals(new PauseEndComparison.Format(false, true), fallback.format(berlin));
        assertEquals("UTC+02:00", PauseEndLocalTime.utcLabel(fallback.original(), berlin, true));
        assertEquals("UTC+01:00", PauseEndLocalTime.utcLabel(fallback.current(), berlin, true));
    }
    private static long instant(String text) { return Instant.parse(text).toEpochMilli(); }
}
