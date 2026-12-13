package app.kiloquest.wear;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/** A single explicit instant with the original agreed clock's zone. No rolling schedule. */
record PlannedDeparture(Instant instant, ZoneId zone) {
    static final String STORE = "local_planned_departure";
    static final String VALUE = "value";

    static PlannedDeparture resolve(LocalDate date, int hour, int minute, ZoneId zone) {
        try {
            var local = LocalDateTime.of(date, LocalTime.of(hour, minute));
            var offsets = zone.getRules().getValidOffsets(local);
            // A skipped or repeated local time cannot select an instant without guessing.
            return offsets.size() == 1 ? new PlannedDeparture(local.toInstant(offsets.get(0)), zone) : null;
        } catch (DateTimeException invalid) {
            return null;
        }
    }

    boolean pastAt(Instant now) { return !instant.isAfter(now); }

    String encode() { return instant.toEpochMilli() + "|" + zone.getId(); }

    static PlannedDeparture decode(Object raw) {
        if (!(raw instanceof String data)) return null;
        int split = data.indexOf('|');
        if (split <= 0 || data.indexOf('|', split + 1) >= 0) return null;
        try {
            long millis = Long.parseLong(data.substring(0, split));
            if (millis <= 0) return null;
            return new PlannedDeparture(Instant.ofEpochMilli(millis), ZoneId.of(data.substring(split + 1)));
        } catch (DateTimeException | NumberFormatException invalid) {
            return null;
        }
    }
}
