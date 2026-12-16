package app.kiloquest.wear;

import static org.junit.Assert.*;
import java.time.Instant;
import java.time.ZoneId;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import org.junit.Test;

public final class ClockLabelKeyTest {
    @Test public void stableDeadlineChangesRenderKeyForHourToggleLocaleOrZoneButNotCountdown() {
        long end = Instant.parse("2026-12-15T12:05:00Z").toEpochMilli();
        var zone = ZoneId.of("Europe/Berlin");
        long now = end - 120_000L;
        var key = new ClockLabelKey(end, zone, false, "de-DE");
        assertEquals(key, new ClockLabelKey(end, zone, false, "de-DE"));
        assertNotEquals(key, new ClockLabelKey(end, zone, true, "de-DE"));
        assertNotEquals(key, new ClockLabelKey(end, zone, false, "en-US"));
        assertNotEquals(key, new ClockLabelKey(end, ZoneId.of("UTC"), false, "de-DE"));
        assertNotEquals(key, new ClockLabelKey(end + 1, zone, false, "de-DE"));
        assertEquals(120, PausePlan.secondsRemaining(key.instant(), now));
    }

    @Test public void midnightAndNoonUseSameInstantWhenDisplayModeSwaps() {
        var zone = ZoneId.of("UTC");
        long midnight = Instant.parse("2026-12-15T00:05:00Z").toEpochMilli();
        long noon = Instant.parse("2026-12-15T12:05:00Z").toEpochMilli();
        assertEquals("12:05 AM", reference(new ClockLabelKey(midnight, zone, false, "en-US")));
        assertEquals("12:05 PM", reference(new ClockLabelKey(noon, zone, false, "en-US")));
        assertEquals("00:05", reference(new ClockLabelKey(midnight, zone, true, "en-US")));
        assertEquals("12:05", reference(new ClockLabelKey(noon, zone, true, "en-US")));
    }

    // JVM reference only: Android production uses the watch's DateFormat, not these fixed patterns.
    private static String reference(ClockLabelKey key) {
        var format = new SimpleDateFormat(key.hour24() ? "HH:mm" : "h:mm a", Locale.forLanguageTag(key.localeTags()));
        format.setTimeZone(TimeZone.getTimeZone(key.zone()));
        return format.format(new Date(key.instant()));
    }
}
