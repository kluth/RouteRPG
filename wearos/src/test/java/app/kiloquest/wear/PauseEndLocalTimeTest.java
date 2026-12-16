package app.kiloquest.wear;

import static org.junit.Assert.*;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.Test;

public class PauseEndLocalTimeTest {
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    private static final long MINUTE = 60_000L;

    @Test public void midnightChangesOnlyDateAnnotation() {
        var clock = new PauseEndLocalTime();
        long start = instant("2026-12-15T22:58:00Z");
        long end = start + 5 * MINUTE;
        var before = clock.read(true, start, end, start, BERLIN);
        assertTrue(before.differentDay());
        assertFalse(before.showOffset());
        var after = clock.read(true, start, end, start + 3 * MINUTE, BERLIN);
        assertFalse(after.differentDay());
        assertEquals(before.endMillis(), after.endMillis());
    }

    @Test public void zoneSwitchRetainsExactTimerAndLabelsNewLocalOffset() {
        var clock = new PauseEndLocalTime();
        long start = instant("2026-12-15T22:58:00Z");
        long end = start + 5 * MINUTE;
        var before = clock.read(true, start, end, start, BERLIN);
        var switched = clock.read(true, start, end, start, LONDON);
        assertEquals(end, switched.endMillis());
        assertNotEquals(before.zone(), switched.zone());
        assertTrue(switched.showOffset());
        assertFalse(switched.differentDay());
        assertEquals(300, PausePlan.secondsRemaining(switched.endMillis(), start));
        assertTrue(clock.read(true, start, end + MINUTE, start, LONDON).showOffset());
        assertFalse(clock.read(true, start + 1, end + MINUTE, start + 1, LONDON).showOffset());
    }

    @Test public void hourRepeatedByDstIsDisambiguatedBeforeAndAfterChange() {
        var clock = new PauseEndLocalTime();
        long start = instant("2026-10-25T00:58:00Z");
        long end = start + 5 * MINUTE;
        var before = clock.read(true, start, end, start, BERLIN);
        assertTrue(before.showOffset());
        assertEquals("+01:00", before.zone().getRules().getOffset(Instant.ofEpochMilli(end)).getId());
        var after = clock.read(true, start, end, start + 3 * MINUTE, BERLIN);
        assertTrue(after.showOffset());
        assertEquals(120, PausePlan.secondsRemaining(after.endMillis(), start + 3 * MINUTE));
    }

    @Test public void absentWitnessOrExpiredPauseSuppressesOnlyTheDetail() {
        var clock = new PauseEndLocalTime();
        long start = instant("2026-12-15T19:00:00Z");
        long end = start + 5 * MINUTE;
        assertNull(clock.read(false, start, end, start, BERLIN));
        assertEquals(300, PausePlan.secondsRemaining(end, start));
        assertNull(clock.read(true, 0, end, start, BERLIN));
        assertNull(clock.read(true, start + 1, end, start, BERLIN));
        assertNull(clock.read(true, start, end, end, BERLIN));
    }

    @Test public void actualPauseWitnessRejectsClockDiscontinuityButNotTimezone() {
        var clock = new PauseEndLocalTime();
        var witness = new LastPauseClosure();
        long start = instant("2026-12-15T19:00:00Z");
        long end = start + 5 * MINUTE;
        long elapsed = MINUTE;
        witness.started(true, start, elapsed, end);
        assertNotNull(clock.read(witness.activelyObserved(true, start, end, start, elapsed),
            start, end, start, BERLIN));
        var changed = clock.read(witness.activelyObserved(true, start, end, start, elapsed),
            start, end, start, LONDON);
        assertTrue(changed.showOffset());
        assertNull(clock.read(witness.activelyObserved(true, start, end, start + 2001, elapsed),
            start, end, start + 2001, LONDON));
        assertEquals(298, PausePlan.secondsRemaining(end, start + 2001));
    }

    @Test public void endInEitherOccurrenceOfRepeatedHourIncludesOffsetOnFirstRender() {
        for (String endText : new String[]{"2026-10-25T00:33:00Z", "2026-10-25T01:33:00Z"}) {
            long end = instant(endText);
            long start = end - 5 * MINUTE;
            var detail = new PauseEndLocalTime().read(true, start, end, start, BERLIN);
            assertTrue(endText, detail.showOffset());
            assertEquals(300, PausePlan.secondsRemaining(detail.endMillis(), start));
        }
    }

    @Test public void actualLabelDistinguishesHalfHourFallbackAndUnchangedCountdown() {
        var zone = ZoneId.of("Australia/Lord_Howe");
        String[] times = {"2026-04-04T14:45:00Z", "2026-04-04T15:15:00Z"};
        String[] labels = {"UTC+11:00", "UTC+10:30"};
        for (int i = 0; i < times.length; i++) {
            long end = instant(times[i]);
            long start = end - 5 * MINUTE;
            var detail = new PauseEndLocalTime().read(true, start, end, start, zone);
            assertEquals(labels[i], detail.utcLabel());
            assertEquals(300, PausePlan.secondsRemaining(detail.endMillis(), start));
        }
    }

    @Test public void actualLabelIsAbsentInOrdinaryCaseAndUnambiguousWhenSwitchingToUtc() {
        long start = instant("2026-12-15T12:00:00Z");
        long end = start + 5 * MINUTE;
        var clock = new PauseEndLocalTime();
        assertNull(clock.read(true, start, end, start, BERLIN).utcLabel());
        assertEquals("UTC", clock.read(true, start, end, start, ZoneId.of("UTC")).utcLabel());
    }

    private static long instant(String text) { return Instant.parse(text).toEpochMilli(); }
}
