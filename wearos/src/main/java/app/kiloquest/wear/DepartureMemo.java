package app.kiloquest.wear;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** A manually agreed label for the next departure; never owns a timer. */
final class DepartureMemo {
    record Entry(long millis, ZoneId agreedZone) {
        boolean past(long now) { return millis <= now; }

        boolean showDate(long now, ZoneId currentZone) {
            var date = Instant.ofEpochMilli(millis).atZone(agreedZone).toLocalDate();
            return !agreedZone.equals(currentZone)
                || !date.equals(Instant.ofEpochMilli(now).atZone(agreedZone).toLocalDate());
        }
    }

    static Entry load(Object millis, Object zone) {
        if (!(millis instanceof Long instant) || instant <= 0 || !(zone instanceof String id)) return null;
        try {
            return new Entry(instant, ZoneId.of(id));
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    static Entry agreed(LocalDate selectedDate, int hour, int minute, ZoneId agreedZone,
            ZoneId currentZone, long now) {
        if (!agreedZone.equals(currentZone) || hour < 0 || hour > 23 || minute < 0 || minute > 59) return null;
        var today = Instant.ofEpochMilli(now).atZone(currentZone).toLocalDate();
        if (!selectedDate.equals(today) && !selectedDate.equals(today.plusDays(1))) return null;
        var local = selectedDate.atTime(LocalTime.of(hour, minute));
        var offsets = agreedZone.getRules().getValidOffsets(local);
        if (offsets.size() != 1) return null;
        long value = local.toInstant(offsets.get(0)).toEpochMilli();
        return value <= now ? null : new Entry(value, agreedZone);
    }
}
