package app.kiloquest.wear;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Device-local journal. It does nothing until an explicit save request is submitted. */
final class TravelStampJournal {
    /** One identifier and tap time per explicit save; reuse the identifier on retry. */
    record Stamp(UUID requestId, long savedAtEpochMillis) {
        Stamp {
            Objects.requireNonNull(requestId, "requestId");
            if (savedAtEpochMillis <= 0) throw new IllegalArgumentException("Invalid stamp timestamp");
        }
    }

    enum Status { SAVED, ALREADY_SAVED, NOT_CONFIRMED }

    record Result(Status status, Stamp stamp) {}

    /**
     * Local persistence boundary. Share one adapter for a given store within the process.
     * Implementations must read the persisted snapshot, replace it atomically, and return true
     * only once the write is durable. A false result or I/O error is not proof of rollback.
     */
    interface Storage {
        List<Stamp> read() throws IOException;
        boolean replace(List<Stamp> next) throws IOException;
    }

    private final Storage storage;

    TravelStampJournal(Storage storage) {
        this.storage = Objects.requireNonNull(storage, "storage");
    }

    Result save(Stamp requested) {
        Objects.requireNonNull(requested, "requested");
        synchronized (storage) {
            try {
                List<Stamp> current = immutableCopy(storage.read());
                for (Stamp entry : current) {
                    if (entry.requestId().equals(requested.requestId())) {
                        return new Result(Status.ALREADY_SAVED, entry);
                    }
                }
                List<Stamp> next = new ArrayList<>(current);
                next.add(requested);
                if (storage.replace(immutableCopy(next))) {
                    return new Result(Status.SAVED, requested);
                }
            } catch (IOException ignored) {
                // A retry reads the durable state; it never duplicates an ambiguous write.
            }
            return new Result(Status.NOT_CONFIRMED, null);
        }
    }

    /** Keep defensive, null-rejecting copies without requiring Android API 31. */
    private static List<Stamp> immutableCopy(List<Stamp> source) {
        List<Stamp> copy = new ArrayList<>(source.size());
        for (Stamp entry : source) copy.add(Objects.requireNonNull(entry));
        return Collections.unmodifiableList(copy);
    }
}
