package app.kiloquest.wear;

import java.io.IOException;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import java.util.UUID;

public final class TravelStampJournalTest {
    private static final long TIME = 1_800_000_000_000L;

    @Test public void explicitSaveOnly() {
        var storage = new LocalStorage();
        var journal = new TravelStampJournal(storage);
        assertEquals(0, storage.reads);
        assertEquals(0, storage.writes);
        assertEquals(List.of(), storage.entries);
        var stamp = stamp(1, TIME);
        assertEquals(TravelStampJournal.Status.SAVED, journal.save(stamp).status());
        assertEquals(List.of(stamp), storage.entries);
    }

    @Test public void retryKeepsOriginalTimestampAcrossRecreation() {
        var storage = new LocalStorage();
        var first = stamp(2, TIME);
        new TravelStampJournal(storage).save(first);
        var reopened = new LocalStorage(storage.entries);
        var result = new TravelStampJournal(reopened).save(stamp(2, TIME + 60_000));
        assertEquals(TravelStampJournal.Status.ALREADY_SAVED, result.status());
        assertEquals(first, result.stamp());
        assertEquals(0, reopened.writes);
        assertEquals(1, storage.writes);
    }

    @Test public void distinctTapsAtSameTimestampAreNotCollapsed() {
        var storage = new LocalStorage();
        var journal = new TravelStampJournal(storage);
        var first = stamp(3, TIME);
        var second = stamp(4, TIME);
        journal.save(first);
        journal.save(second);
        assertEquals(List.of(first, second), storage.entries);
        assertEquals(2, storage.writes);
    }

    @Test public void falseWriteDoesNotInventSuccess() {
        var storage = new LocalStorage();
        var journal = new TravelStampJournal(storage);
        var previous = stamp(5, TIME);
        var requested = stamp(6, TIME + 1);
        journal.save(previous);
        storage.rejectWrite = true;
        var failed = journal.save(requested);
        assertEquals(TravelStampJournal.Status.NOT_CONFIRMED, failed.status());
        assertEquals(null, failed.stamp());
        assertEquals(List.of(previous), storage.entries);
        storage.rejectWrite = false;
        assertEquals(TravelStampJournal.Status.SAVED, journal.save(requested).status());
        assertEquals(List.of(previous, requested), storage.entries);
    }

    @Test public void ioErrorDoesNotInventSuccess() {
        var storage = new LocalStorage();
        var journal = new TravelStampJournal(storage);
        storage.failAfterSnapshot = true;
        var requested = stamp(7, TIME);
        var failed = journal.save(requested);
        assertEquals(TravelStampJournal.Status.NOT_CONFIRMED, failed.status());
        assertEquals(null, failed.stamp());
    }

    @Test public void ambiguousWriteIsNotDuplicatedOnRetry() {
        var storage = new LocalStorage();
        var journal = new TravelStampJournal(storage);
        storage.failAfterSnapshot = true;
        var requested = stamp(8, TIME);
        assertEquals(TravelStampJournal.Status.NOT_CONFIRMED, journal.save(requested).status());
        assertEquals(List.of(requested), storage.entries);
        var result = journal.save(requested);
        assertEquals(TravelStampJournal.Status.ALREADY_SAVED, result.status());
        assertEquals(requested, result.stamp());
        assertEquals(1, storage.writes);
    }

    @Test public void readFailurePreventsReplacement() {
        var original = stamp(9, TIME);
        var storage = new LocalStorage(List.of(original));
        storage.failRead = true;
        var result = new TravelStampJournal(storage).save(stamp(10, TIME + 20));
        assertEquals(TravelStampJournal.Status.NOT_CONFIRMED, result.status());
        assertEquals(null, result.stamp());
        assertEquals(0, storage.writes);
        assertEquals(List.of(original), storage.entries);
    }

    @Test public void invalidStampRejectedWithoutPersistence() {
        var storage = new LocalStorage();
        var journal = new TravelStampJournal(storage);
        try {
            journal.save(stamp(11, 0));
            throw new AssertionError("Invalid timestamp was accepted");
        } catch (IllegalArgumentException expected) {
            assertEquals(0, storage.writes);
            assertEquals(0, storage.reads);
        }
    }

    private static TravelStampJournal.Stamp stamp(long id, long time) {
        return new TravelStampJournal.Stamp(new UUID(0, id), time);
    }

    private static final class LocalStorage implements TravelStampJournal.Storage {
        private List<TravelStampJournal.Stamp> entries;
        private int reads;
        private int writes;
        private boolean rejectWrite;
        private boolean failRead;
        private boolean failAfterSnapshot;

        private LocalStorage() { this(List.of()); }
        private LocalStorage(List<TravelStampJournal.Stamp> existing) { entries = existing; }

        @Override public List<TravelStampJournal.Stamp> read() throws IOException {
            reads++;
            if (failRead) throw new IOException("Unable to read");
            return entries;
        }

        @Override public boolean replace(List<TravelStampJournal.Stamp> next) throws IOException {
            writes++;
            if (rejectWrite) return false;
            entries = next;
            if (failAfterSnapshot) throw new IOException("Confirmation interrupted");
            return true;
        }
    }
}
