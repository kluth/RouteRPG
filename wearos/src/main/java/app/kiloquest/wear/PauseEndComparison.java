package app.kiloquest.wear;

import java.time.Instant;
import java.time.ZoneId;

/** Read-only presentation of two proven ends of the same active pause. */
record PauseEndComparison(long original, long current) {
    record Format(boolean includeDates, boolean includeOffsets) {}

    Format format(ZoneId zone) {
        var before = Instant.ofEpochMilli(original).atZone(zone);
        var after = Instant.ofEpochMilli(current).atZone(zone);
        return new Format(!before.toLocalDate().equals(after.toLocalDate()),
            !before.getOffset().equals(after.getOffset())
            || zone.getRules().getValidOffsets(before.toLocalDateTime()).size() > 1
            || zone.getRules().getValidOffsets(after.toLocalDateTime()).size() > 1);
    }
}
