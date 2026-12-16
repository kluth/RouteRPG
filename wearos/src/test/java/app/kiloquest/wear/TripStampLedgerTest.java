package app.kiloquest.wear;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;
import org.junit.Test;

public final class TripStampLedgerTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 15);

    private static final class Store implements TripStampLedger.Store {
        Set<String> ram = Set.of(), disk = Set.of();
        boolean fail;
        int writes;
        public Object read() { return ram; }
        public boolean confirm(Set<String> days) {
            writes++;
            ram = new HashSet<>(days); // Failed synchronous commit can still update volatile state.
            if (fail) return false;
            disk = Set.copyOf(days);
            return true;
        }
    }

    @Test public void diskFailureDoesNotShowSuccessAndSameDayRetryDoesNotDuplicate() {
        var ledger = new TripStampLedger();
        var store = new Store();
        store.fail = true;
        assertEquals(TripStampLedger.Result.NOT_CONFIRMED, ledger.add(TODAY, store));
        assertEquals(Set.of(TODAY.toString()), store.ram);
        assertTrue(ledger.confirmed(store.read()).isEmpty());
        store.fail = false;
        assertEquals(TripStampLedger.Result.SAVED, ledger.add(TODAY, store));
        assertEquals(TripStampLedger.Result.ALREADY_SAVED, ledger.add(TODAY, store));
        assertEquals(2, store.writes);
        assertEquals(Set.of(TODAY.toString()), store.disk);
        assertEquals(java.util.List.of(TODAY), new TripStampLedger().confirmed(store.disk));
    }

    @Test public void freshDayDoesNotPersistAFormerFailedStamp() {
        var ledger = new TripStampLedger();
        var store = new Store();
        store.fail = true;
        ledger.add(TODAY, store);
        store.fail = false;
        assertEquals(TripStampLedger.Result.SAVED, ledger.add(TODAY.plusDays(1), store));
        assertEquals(Set.of(TODAY.plusDays(1).toString()), store.disk);
    }

    @Test public void localCollectionIsBoundedAndMalformedValuesNeverCount() {
        var ledger = new TripStampLedger();
        var store = new Store();
        var raw = new HashSet<String>();
        for (int i=1;i<=35;i++) raw.add(TODAY.minusDays(i).toString());
        raw.add("not a date");
        store.ram = raw;
        assertEquals(30, ledger.confirmed(raw).size());
        assertEquals(TripStampLedger.Result.SAVED, ledger.add(TODAY, store));
        assertEquals(30, store.disk.size());
        assertTrue(store.disk.contains(TODAY.toString()));
        assertFalse(store.disk.contains("not a date"));
        assertTrue(ledger.confirmed("not a set").isEmpty());
    }
}
