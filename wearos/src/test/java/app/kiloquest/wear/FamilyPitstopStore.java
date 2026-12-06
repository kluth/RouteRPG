package app.kiloquest.wear;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.function.UnaryOperator;

/** Local QA seam: share one instance for the lifetime of the app process, call off the UI thread. */
final class FamilyPitstopStore {
    enum Status { READY, SAVED, UNCHANGED, NOT_CONFIRMED }
    record Result(Status status, FamilyPitstop state) {}

    interface Storage {
        /** Return null only when no snapshot has ever been written. */
        String read() throws IOException;
        void replace(String snapshot) throws IOException;
    }

    private final Storage storage;

    FamilyPitstopStore(Storage storage) {
        this.storage = Objects.requireNonNull(storage);
    }

    synchronized Result load() {
        try {
            return new Result(Status.READY, read());
        } catch (IOException failed) {
            return new Result(Status.NOT_CONFIRMED, null);
        }
    }

    synchronized Result begin(long expectedRevision) {
        return mutate(previous -> previous.begin(expectedRevision));
    }

    synchronized Result setChecked(long expectedRevision, FamilyPitstop.Check check, boolean checked) {
        Objects.requireNonNull(check);
        return mutate(previous -> previous.setChecked(expectedRevision, check, checked));
    }

    synchronized Result end(long expectedRevision) {
        return mutate(previous -> previous.end(expectedRevision));
    }

    private FamilyPitstop read() throws IOException {
        String encoded = storage.read();
        return encoded == null ? FamilyPitstop.fresh() : FamilyPitstop.restore(encoded)
            .orElseThrow(() -> new IOException("Invalid pitstop snapshot"));
    }

    private Result mutate(UnaryOperator<FamilyPitstop> action) {
        try {
            FamilyPitstop previous = read();
            FamilyPitstop next = action.apply(previous);
            if (next == previous) return new Result(Status.UNCHANGED, previous);
            storage.replace(next.encode());
            return new Result(Status.SAVED, next);
        } catch (IOException failed) {
            // A replace can fail after the rename. Do not equate uncertainty with rollback.
            return new Result(Status.NOT_CONFIRMED, null);
        }
    }

    /** Java filesystem adapter for the QA environment. Requires an existing private parent directory. */
    static Storage atomicFile(Path file) {
        Path target = file.toAbsolutePath().normalize();
        Path directory = Objects.requireNonNull(target.getParent());
        return new Storage() {
            @Override public String read() throws IOException {
                try (var input = Files.newInputStream(target)) {
                    byte[] data = input.readNBytes(26);
                    if (data.length > 25) throw new IOException("Oversized pitstop snapshot");
                    return new String(data, StandardCharsets.US_ASCII);
                } catch (NoSuchFileException absent) {
                    if (!Files.isDirectory(directory)) throw absent;
                    return null;
                }
            }

            @Override public void replace(String snapshot) throws IOException {
                Path staged = Files.createTempFile(directory, "pitstop-", ".tmp");
                try {
                    byte[] bytes = snapshot.getBytes(StandardCharsets.US_ASCII);
                    try (var channel = FileChannel.open(staged, StandardOpenOption.WRITE)) {
                        var buffer = ByteBuffer.wrap(bytes);
                        while (buffer.hasRemaining()) channel.write(buffer);
                        channel.force(true);
                    }
                    Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    try (var channel = FileChannel.open(directory, StandardOpenOption.READ)) {
                        channel.force(true);
                    }
                } finally {
                    Files.deleteIfExists(staged);
                }
            }
        };
    }
}
