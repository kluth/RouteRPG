package app.kiloquest.wear;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.*;

/** Host-JVM recovery fixture only; not an Android storage implementation. */
public final class TravelStampRecoveryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void restartedCallerReusesDurablePendingIdentityAfterLostConfirmation() throws IOException {
        var dir = temp.newFolder().toPath();
        var journalFile = dir.resolve("journal");
        var pendingFile = dir.resolve("pending");
        var original = stamp(1, 1000);
        var tap = stamp(2, 2000);
        var first = new FileFixture(journalFile);
        assertEquals(TravelStampJournal.Status.SAVED, new TravelStampJournal(first).save(original).status());

        new FileFixture(pendingFile).replace(List.of(tap));
        first.loseConfirmation = true;
        var uncertain = new TravelStampJournal(first).save(tap);
        assertEquals(TravelStampJournal.Status.NOT_CONFIRMED, uncertain.status());
        assertNull(uncertain.stamp());

        // Recreate both adapters. Recovery uses persisted tap identity, never creates a new UUID/time.
        var restoredTap = new FileFixture(pendingFile).read().get(0);
        var reopened = new FileFixture(journalFile);
        var retried = new TravelStampJournal(reopened).save(restoredTap);
        assertEquals(TravelStampJournal.Status.ALREADY_SAVED, retried.status());
        assertEquals(tap, retried.stamp());
        assertEquals(List.of(original, tap), reopened.read());
        assertEquals(0, reopened.writes);
    }

    @Test public void truncatedJournalIsNotOverwrittenDuringPendingRecovery() throws IOException {
        var dir = temp.newFolder().toPath();
        var journalFile = dir.resolve("journal");
        var pendingFile = dir.resolve("pending");
        var tap = stamp(3, 3000);
        byte[] truncated = {0, 0, 0, 1, 0};
        Files.write(journalFile, truncated);
        new FileFixture(pendingFile).replace(List.of(tap));

        var reopened = new FileFixture(journalFile);
        var result = new TravelStampJournal(reopened).save(new FileFixture(pendingFile).read().get(0));
        assertEquals(TravelStampJournal.Status.NOT_CONFIRMED, result.status());
        assertNull(result.stamp());
        assertArrayEquals(truncated, Files.readAllBytes(journalFile));
        assertEquals(List.of(tap), new FileFixture(pendingFile).read());
        assertEquals(0, reopened.writes);
    }

    private static TravelStampJournal.Stamp stamp(long id, long time) {
        return new TravelStampJournal.Stamp(new UUID(0, id), time);
    }

    private static final class FileFixture implements TravelStampJournal.Storage {
        private final Path path;
        private boolean loseConfirmation;
        private int writes;

        FileFixture(Path path) { this.path = path; }

        @Override public List<TravelStampJournal.Stamp> read() throws IOException {
            if (Files.notExists(path)) return List.of();
            try (var in = new DataInputStream(Files.newInputStream(path))) {
                int count = in.readInt();
                if (count < 0 || count > 10) throw new IOException("Invalid fixture count");
                var stamps = new ArrayList<TravelStampJournal.Stamp>();
                for (int i = 0; i < count; i++) {
                    var uuid = new UUID(in.readLong(), in.readLong());
                    long time = in.readLong();
                    if (time <= 0) throw new IOException("Invalid fixture timestamp");
                    stamps.add(new TravelStampJournal.Stamp(uuid, time));
                }
                if (in.read() != -1) throw new IOException("Unexpected fixture bytes");
                return stamps;
            }
        }

        @Override public boolean replace(List<TravelStampJournal.Stamp> next) throws IOException {
            writes++;
            Path staged = Files.createTempFile(path.getParent(), "stamp-", ".tmp");
            try {
                try (var out = new DataOutputStream(Files.newOutputStream(staged))) {
                    out.writeInt(next.size());
                    for (var stamp : next) {
                        out.writeLong(stamp.requestId().getMostSignificantBits());
                        out.writeLong(stamp.requestId().getLeastSignificantBits());
                        out.writeLong(stamp.savedAtEpochMillis());
                    }
                }
                Files.move(staged, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                if (loseConfirmation) throw new IOException("Simulated interruption after committed replacement");
                return true;
            } finally {
                Files.deleteIfExists(staged);
            }
        }
    }
}

