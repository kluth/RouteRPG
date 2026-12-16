package app.kiloquest.wear;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import static org.junit.Assert.*;
import org.junit.Test;

public final class DepartureMemoTest {
    @Test public void manualTomorrowKeepsOriginalClockAtZoneSwitchAndShowsDate() {
        var berlin = ZoneId.of("Europe/Berlin");
        long now = millis("2026-12-15T21:59:00Z");
        var entry = DepartureMemo.agreed(LocalDate.parse("2026-12-16"), 8, 25, berlin, berlin, now);
        assertEquals(millis("2026-12-16T07:25:00Z"), entry.millis());
        assertTrue(entry.showDate(now, berlin));
        var restored = DepartureMemo.load(entry.millis(), "Europe/Berlin");
        assertEquals(entry, restored);
        assertTrue(restored.showDate(millis("2026-12-16T06:00:00Z"), ZoneId.of("Europe/London")));
        assertFalse(restored.showDate(millis("2026-12-16T06:00:00Z"), berlin));
        assertEquals(8, Instant.ofEpochMilli(restored.millis()).atZone(restored.agreedZone()).getHour());
    }

    @Test public void expiredEntryIsMarkedButDoesNotReplanAndInvalidPickIsRejected() {
        var utc = ZoneId.of("UTC");
        long now = millis("2026-12-15T09:00:00Z");
        var today = LocalDate.parse("2026-12-15");
        var accepted = DepartureMemo.agreed(today, 9, 15, utc, utc, now);
        assertFalse(accepted.past(now));
        assertTrue(accepted.past(accepted.millis()));
        assertEquals(millis("2026-12-15T09:15:00Z"), accepted.millis());
        assertNull(DepartureMemo.agreed(today, 9, 0, utc, utc, now));
        assertNull(DepartureMemo.agreed(today.plusDays(2), 9, 15, utc, utc, now));
        assertNull(DepartureMemo.agreed(today, 9, 15, utc, ZoneId.of("Europe/London"), now));
        assertNull(DepartureMemo.load("2026", "UTC"));
        assertNull(DepartureMemo.load(now, "Bogus/Zone"));
        assertEquals(15, PausePlan.secondsRemaining(now + 15_000, now));
    }

    @Test public void clockGapAndRepeatedTimeAreRejectedRatherThanGuessed() {
        var berlin = ZoneId.of("Europe/Berlin");
        assertNull(DepartureMemo.agreed(LocalDate.parse("2026-03-29"), 2, 30, berlin, berlin,
            millis("2026-03-28T22:00:00Z")));
        assertNull(DepartureMemo.agreed(LocalDate.parse("2026-10-25"), 2, 30, berlin, berlin,
            millis("2026-10-24T21:00:00Z")));
    }

    private static long millis(String timestamp) { return Instant.parse(timestamp).toEpochMilli(); }
}
