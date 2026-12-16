package app.kiloquest.wear;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Read-only clock context for the current process-observed pause in the cockpit. */
final class PauseEndLocalTime {
    record Detail(long endMillis, ZoneId zone, boolean differentDay, boolean showOffset) {
        String utcLabel() {
            return PauseEndLocalTime.utcLabel(endMillis, zone, showOffset);
        }
    }
    static String utcLabel(long millis, ZoneId zone, boolean visible) {
        if (!visible) return null;
        var offset = zone.getRules().getOffset(Instant.ofEpochMilli(millis));
        return offset.getTotalSeconds() == 0 ? "UTC" : "UTC" + offset.getId();
    }

    private long ownerStart;
    private ZoneId lastZone;
    private ZoneOffset lastOffset;
    private boolean changed;

    Detail read(boolean observedActivePause, long start, long end, long now, ZoneId zone) {
        if (!observedActivePause || start <= 0 || start > now || end <= now) {
            ownerStart = 0;
            lastZone = null;
            lastOffset = null;
            changed = false;
            return null;
        }
        var localNow = Instant.ofEpochMilli(now).atZone(zone);
        var localEnd = Instant.ofEpochMilli(end).atZone(zone);
        if (ownerStart != start) {
            ownerStart = start;
            changed = false;
        } else if (!zone.equals(lastZone) || !localNow.getOffset().equals(lastOffset)) {
            changed = true;
        }
        lastZone = zone;
        lastOffset = localNow.getOffset();
        // A repeated wall-clock time is ambiguous even if the offset never changed during the pause.
        boolean repeatedEndTime = zone.getRules().getValidOffsets(localEnd.toLocalDateTime()).size() > 1;
        return new Detail(end, zone, !localEnd.toLocalDate().equals(localNow.toLocalDate()),
            changed || repeatedEndTime || !localEnd.getOffset().equals(lastOffset));
    }
}
