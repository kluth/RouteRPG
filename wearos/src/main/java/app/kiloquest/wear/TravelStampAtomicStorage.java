package app.kiloquest.wear;

import android.content.Context;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.AtomicFile;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** App-private, single-process storage. Not used by any feature until explicitly wired. */
final class TravelStampAtomicStorage implements TravelStampJournal.Storage {
    static final int MAX_STAMPS = 4096;
    private static final String FILE_NAME = "travel-stamps.bin";
    private static final Object STORE_LOCK = new Object();

    private final File directory;
    private final File base;
    private final AtomicFile atomic;

    static TravelStampAtomicStorage open(Context context) throws IOException {
        synchronized (STORE_LOCK) {
            File root = context.getDataDir();
            File directory = context.getNoBackupFilesDir();
            if (root == null || !new File(root, "no_backup").equals(directory)) {
                throw new IOException("Local stamp directory unavailable");
            }
            // Android may have just created no_backup. Persist its directory entry
            // in the already provisioned app data root before any save can succeed.
            syncDirectory(directory);
            syncDirectory(root);
            return new TravelStampAtomicStorage(directory);
        }
    }

    private TravelStampAtomicStorage(File directory) {
        this.directory = directory;
        this.base = new File(directory, FILE_NAME);
        this.atomic = new AtomicFile(base);
    }

    @Override public List<TravelStampJournal.Stamp> read() throws IOException {
        synchronized (STORE_LOCK) {
            List<TravelStampJournal.Stamp> current = readSnapshot();
            // Includes recovery after a replacement whose directory sync was not acknowledged.
            syncDirectory(directory);
            return current;
        }
    }

    @Override public boolean replace(List<TravelStampJournal.Stamp> next) throws IOException {
        synchronized (STORE_LOCK) {
            // Validate and take a stable copy before touching existing bytes.
            List<TravelStampJournal.Stamp> candidate =
                    Collections.unmodifiableList(new ArrayList<>(next));
            validate(candidate);
            if (!isAppend(readSnapshot(), candidate)) return false;

            FileOutputStream stream = atomic.startWrite();
            try {
                DataOutputStream out = new DataOutputStream(stream);
                encode(out, candidate);
                out.flush();
                // Android's AtomicFile.finishWrite() returns void. Do not rely on it
                // to report a failed file sync.
                stream.getFD().sync();
            } catch (IOException | RuntimeException error) {
                atomic.failWrite(stream);
                throw error;
            }

            // Do not call failWrite after finishWrite: publication may already
            // have happened. Sync parent metadata and check the committed bytes.
            atomic.finishWrite(stream);
            syncDirectory(directory);
            return candidate.equals(readSnapshot());
        }
    }

    private List<TravelStampJournal.Stamp> readSnapshot() throws IOException {
        // This is a new API-30+ store; we have never created a legacy backup.
        // Don't let AtomicFile silently promote an unexpected backup over live data.
        File backup = new File(directory, FILE_NAME + ".bak");
        if (!Files.notExists(backup.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Unexpected legacy backup for local stamps");
        }
        FileInputStream stream;
        try {
            stream = atomic.openRead();
        } catch (FileNotFoundException error) {
            // A generic open error is not an empty journal. An abandoned .new
            // alone is uncommitted and can be superseded on the next save.
            if (Files.notExists(base.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                return Collections.emptyList();
            }
            throw error;
        }
        try (DataInputStream in = new DataInputStream(stream)) {
            return decode(in);
        }
    }

    private static void syncDirectory(File directory) throws IOException {
        try {
            FileDescriptor fd = Os.open(directory.getPath(),
                    OsConstants.O_RDONLY | OsConstants.O_NOFOLLOW | OsConstants.O_CLOEXEC, 0);
            try {
                if (!OsConstants.S_ISDIR(Os.fstat(fd).st_mode)) {
                    throw new IOException("Local stamp path is not a directory");
                }
                Os.fsync(fd);
            } catch (ErrnoException | IOException error) {
                try {
                    Os.close(fd);
                } catch (ErrnoException closeError) {
                    error.addSuppressed(closeError);
                }
                throw error;
            }
            Os.close(fd);
        } catch (ErrnoException error) {
            throw new IOException("Unable to sync local stamp directory", error);
        }
    }

    /** The model writes append-only snapshots; refuse stale replacements across adapters. */
    static boolean isAppend(List<TravelStampJournal.Stamp> current,
                            List<TravelStampJournal.Stamp> next) {
        return next.size() == current.size() + 1
                && current.equals(next.subList(0, current.size()));
    }

    private static void validate(List<TravelStampJournal.Stamp> stamps) throws IOException {
        if (stamps.size() > MAX_STAMPS) throw new IOException("Too many stamps");
        Set<UUID> identities = new HashSet<>();
        for (TravelStampJournal.Stamp stamp : stamps) {
            if (stamp == null || !identities.add(stamp.requestId())) {
                throw new IOException("Invalid or duplicate stamp");
            }
        }
    }

    // Same bounded binary tuple: count, then UUID high/low and positive epoch millis.
    static void encode(DataOutputStream out, List<TravelStampJournal.Stamp> stamps)
            throws IOException {
        validate(stamps);
        out.writeInt(stamps.size());
        for (TravelStampJournal.Stamp stamp : stamps) {
            out.writeLong(stamp.requestId().getMostSignificantBits());
            out.writeLong(stamp.requestId().getLeastSignificantBits());
            out.writeLong(stamp.savedAtEpochMillis());
        }
    }

    static List<TravelStampJournal.Stamp> decode(DataInputStream in) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > MAX_STAMPS) throw new IOException("Invalid stamp count");
        List<TravelStampJournal.Stamp> stamps = new ArrayList<>(count);
        Set<UUID> identities = new HashSet<>();
        for (int i = 0; i < count; i++) {
            UUID id = new UUID(in.readLong(), in.readLong());
            long time = in.readLong();
            if (time <= 0 || !identities.add(id)) throw new IOException("Invalid stamp record");
            stamps.add(new TravelStampJournal.Stamp(id, time));
        }
        if (in.read() != -1) throw new IOException("Trailing journal bytes");
        return Collections.unmodifiableList(stamps);
    }
}
