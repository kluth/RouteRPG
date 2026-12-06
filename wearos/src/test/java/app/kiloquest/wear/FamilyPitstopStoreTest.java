package app.kiloquest.wear;

import static app.kiloquest.wear.FamilyPitstop.Check.TOILET;
import static app.kiloquest.wear.FamilyPitstopStore.Status.*;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FamilyPitstopStoreTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void inactiveRevisionSurvivesFreshAdapterAndStaleActions() throws IOException {
        Path path = temp.newFolder().toPath().resolve("pitstop");
        var first = new FamilyPitstopStore(FamilyPitstopStore.atomicFile(path));
        assertEquals(READY, first.load().status());
        assertEquals(SAVED, first.begin(0).status());
        assertEquals(SAVED, first.setChecked(1, TOILET, true).status());
        assertEquals(SAVED, first.end(2).status());
        var reopened = new FamilyPitstopStore(FamilyPitstopStore.atomicFile(path));
        var state = reopened.load().state();
        assertFalse(state.isActive());
        assertEquals(3L, state.revision());
        assertEquals(UNCHANGED, reopened.begin(0).status());
        assertEquals(SAVED, reopened.begin(3).status());
        assertEquals(UNCHANGED, reopened.setChecked(1, TOILET, true).status());
        assertFalse(reopened.load().state().isChecked(TOILET));
    }

    @Test public void twoEventsFromSameRenderedRevisionCannotBothWin() throws Exception {
        Path path = temp.newFolder().toPath().resolve("pitstop");
        var store = new FamilyPitstopStore(FamilyPitstopStore.atomicFile(path));
        assertEquals(SAVED, store.begin(0).status());
        var workers = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try {
            var toilet = workers.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return store.setChecked(1, TOILET, true).status();
            });
            var water = workers.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return store.setChecked(1, FamilyPitstop.Check.WATER, true).status();
            });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            var first = toilet.get(5, TimeUnit.SECONDS);
            var second = water.get(5, TimeUnit.SECONDS);
            assertTrue((first == SAVED && second == UNCHANGED)
                || (first == UNCHANGED && second == SAVED));
            var reopened = new FamilyPitstopStore(FamilyPitstopStore.atomicFile(path));
            var snapshot = reopened.load().state();
            assertEquals(2L, snapshot.revision());
            assertEquals(first == SAVED, snapshot.isChecked(TOILET));
            assertEquals(second == SAVED, snapshot.isChecked(FamilyPitstop.Check.WATER));
        } finally {
            workers.shutdownNow();
        }
    }

    @Test public void corruptSnapshotIsNeverReplacedWithFreshState() throws IOException {
        Path path = temp.newFolder().toPath().resolve("pitstop");
        Files.write(path, "invalid".getBytes(StandardCharsets.US_ASCII));
        var state = new FamilyPitstopStore(FamilyPitstopStore.atomicFile(path));
        assertEquals(NOT_CONFIRMED, state.load().status());
        assertEquals(NOT_CONFIRMED, state.begin(0).status());
        assertEquals("invalid", new String(Files.readAllBytes(path), StandardCharsets.US_ASCII));
    }

    @Test public void oversizedSnapshotDoesNotReadAsMissing() throws IOException {
        Path path = temp.newFolder().toPath().resolve("pitstop");
        Files.write(path, ("1:0:0:0" + "0".repeat(26)).getBytes(StandardCharsets.US_ASCII));
        var state = new FamilyPitstopStore(FamilyPitstopStore.atomicFile(path));
        assertEquals(NOT_CONFIRMED, state.load().status());
        assertEquals(NOT_CONFIRMED, state.begin(0).status());
    }

    @Test public void failedWriteAndAmbiguousWriteAreNeverReportedAsSaved() {
        class Storage implements FamilyPitstopStore.Storage {
            String snapshot;
            boolean saveBeforeError;
            @Override public String read() { return snapshot; }
            @Override public void replace(String value) throws IOException {
                if (saveBeforeError) snapshot = value;
                throw new IOException("Simulated failure");
            }
        }
        Storage storage = new Storage();
        var store = new FamilyPitstopStore(storage);
        var rejected = store.begin(0);
        assertEquals(NOT_CONFIRMED, rejected.status());
        assertNull(rejected.state());
        assertEquals(0L, store.load().state().revision());
        storage.saveBeforeError = true;
        assertEquals(NOT_CONFIRMED, store.begin(0).status());
        assertEquals(UNCHANGED, store.begin(0).status());
        assertEquals(1L, store.load().state().revision());
    }
}
