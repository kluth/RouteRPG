package app.kiloquest.wear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.time.ZoneId;
import java.util.OptionalLong;

import org.junit.Test;

/** #62 QA contract only: no Android reads, persisted changes, or alarms. */
public final class BootQualifiedPauseTest {
    private static final int SCHEMA = 1;
    private static final int BOOT = 8;
    private static final long ID = 11;
    private static final long START = 20_000;
    private static final long END = 620_000;

    private enum Kind { BREAK, DRIVE }
    private enum Status { NONE, UNRECONSTRUCTABLE, ACTIVE, EXPIRED }

    private static final class Saved {
        final int schema;
        final Integer boot;
        final long id, revision, start, end;
        final Kind kind;

        Saved(int schema, Integer boot, long id, long revision, long start, long end, Kind kind) {
            this.schema = schema;
            this.boot = boot;
            this.id = id;
            this.revision = revision;
            this.start = start;
            this.end = end;
            this.kind = kind;
        }
    }

    private static final class Reading {
        final Status status;
        final OptionalLong remaining;

        Reading(Status status, OptionalLong remaining) {
            this.status = status;
            this.remaining = remaining;
        }

        OptionalLong wallEnd(long wallNow) {
            if (status != Status.ACTIVE) return OptionalLong.empty();
            try {
                return OptionalLong.of(Math.addExact(wallNow, remaining.getAsLong()));
            } catch (ArithmeticException overflow) {
                return OptionalLong.empty();
            }
        }
    }

    // Only the elapsed clock in a known, matching boot qualifies this read.
    private static Reading read(Saved s, Integer bootNow, long elapsedNow) {
        if (s == null) return new Reading(Status.NONE, OptionalLong.empty());
        if (s.schema != SCHEMA || bootNow == null || bootNow < 0
                || s.boot == null || !s.boot.equals(bootNow) || s.kind == null
                || s.id <= 0 || s.revision < 0 || s.start < 0
                || s.end <= s.start || elapsedNow < s.start) {
            return new Reading(Status.UNRECONSTRUCTABLE, OptionalLong.empty());
        }
        if (elapsedNow >= s.end) return new Reading(Status.EXPIRED, OptionalLong.empty());
        return new Reading(Status.ACTIVE, OptionalLong.of(s.end - elapsedNow));
    }

    // An identity/due predicate, NOT delivery or an at-most-once consume operation.
    private static boolean eligible(Saved s, Integer bootNow, long elapsedNow,
            int callbackBoot, long callbackId, long callbackRevision) {
        return read(s, bootNow, elapsedNow).status == Status.EXPIRED
                && s.boot == callbackBoot && s.id == callbackId && s.revision == callbackRevision;
    }

    private static Saved pause(Integer boot, long id, long revision, long end) {
        return new Saved(SCHEMA, boot, id, revision, START, end, Kind.BREAK);
    }

    @Test public void exactDeadlineAndSleepUseElapsedClock() {
        Saved s = pause(BOOT, ID, 0, END);
        assertEquals(600_000L, read(s, BOOT, START).remaining.getAsLong());
        assertEquals(1L, read(s, BOOT, END - 1).remaining.getAsLong());
        assertEquals(Status.EXPIRED, read(s, BOOT, END).status);
        assertEquals(Status.EXPIRED, read(s, BOOT, END + 3_600_000).status);
        assertFalse(read(s, BOOT, END).remaining.isPresent());
    }

    @Test public void wallClockAndZoneOnlyAffectOptionalDisplay() {
        Saved s = pause(BOOT, ID, 0, END);
        long now = 1_800_000_000_000L;
        for (long jump : new long[] {-3_600_000, 0, 3_600_000}) {
            Reading r = read(s, BOOT, END - 59_000);
            assertEquals(59_000, r.remaining.getAsLong());
            long projected = r.wallEnd(now + jump).getAsLong();
            assertEquals(now + jump + 59_000, projected);
            Instant instant = Instant.ofEpochMilli(projected);
            assertEquals(instant, instant.atZone(ZoneId.of("Europe/Berlin")).toInstant());
            assertEquals(instant, instant.atZone(ZoneId.of("America/New_York")).toInstant());
            assertFalse(read(s, BOOT, END).wallEnd(now + jump).isPresent());
        }
    }

    @Test public void processRestartUsesSameBootButRebootDoesNot() {
        Saved afterProcessRestart = pause(BOOT, ID, 2, END);
        assertEquals(80_000L, read(afterProcessRestart, BOOT, END - 80_000).remaining.getAsLong());
        assertEquals(Status.UNRECONSTRUCTABLE, read(afterProcessRestart, BOOT + 1, END + 300_000).status);
        assertFalse(eligible(afterProcessRestart, BOOT + 1, END + 1, BOOT, ID, 2));
    }

    @Test public void missingInvalidOrLegacyNeverUsesWallClock() {
        Saved current = pause(BOOT, ID, 0, END);
        assertEquals(Status.NONE, read(null, null, 0).status);
        assertEquals(Status.UNRECONSTRUCTABLE, read(current, null, START).status);
        assertEquals(Status.UNRECONSTRUCTABLE, read(current, -1, START).status);
        assertEquals(Status.UNRECONSTRUCTABLE, read(pause(null, ID, 0, END), 0, START).status);
        // A genuine explicit zero may be present; unlike a default missing value it matches.
        assertEquals(Status.ACTIVE, read(pause(0, ID, 0, END), 0, START).status);
        Saved legacy = new Saved(0, BOOT, ID, 0, START, END, Kind.BREAK);
        assertEquals(Status.UNRECONSTRUCTABLE, read(legacy, BOOT, START).status);
    }

    @Test public void validatesTimestampAndIdentityBeforeArithmetic() {
        assertEquals(Status.UNRECONSTRUCTABLE, read(pause(BOOT, ID, 0, END), BOOT, START - 1).status);
        assertEquals(Status.UNRECONSTRUCTABLE, read(pause(BOOT, ID, 0, START), BOOT, START).status);
        assertEquals(Status.UNRECONSTRUCTABLE, read(pause(BOOT, 0, 0, END), BOOT, START).status);
        assertEquals(Status.UNRECONSTRUCTABLE, read(pause(BOOT, ID, -1, END), BOOT, START).status);
        Saved huge = new Saved(SCHEMA, BOOT, ID, Long.MAX_VALUE, 0, Long.MAX_VALUE, Kind.BREAK);
        Reading r = read(huge, BOOT, 0);
        assertEquals(Long.MAX_VALUE, r.remaining.getAsLong());
        assertFalse(r.wallEnd(1).isPresent());
        assertEquals(Status.EXPIRED, read(huge, BOOT, Long.MAX_VALUE).status);
    }

    @Test public void rejectsOldAlarmAfterReplacementOrExtensionEvenAtSameDeadline() {
        Saved revised = pause(BOOT, ID, 2, END);
        assertFalse(eligible(revised, BOOT, END - 1, BOOT, ID, 2));
        assertFalse(eligible(revised, BOOT, END, BOOT, ID, 1));
        assertFalse(eligible(revised, BOOT, END, BOOT, ID - 1, 2));
        assertFalse(eligible(revised, BOOT, END, BOOT - 1, ID, 2));
        assertTrue(eligible(revised, BOOT, END, BOOT, ID, 2));
    }
}
