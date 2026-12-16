package app.kiloquest.wear;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/** Small, local day-stamp collection. No sensor, reward, or synchronization IDs. */
final class TripStampLedger {
    interface Store {
        Object read();
        boolean confirm(Set<String> days);
    }
    enum Result { SAVED, ALREADY_SAVED, NOT_CONFIRMED }

    private static final int CAP = 30;
    private final Set<String> unconfirmed = ConcurrentHashMap.newKeySet();

    List<LocalDate> confirmed(Object raw) {
        var days = new TreeSet<LocalDate>();
        if (raw instanceof Set<?> set) {
            for (var item : set) {
                if (!(item instanceof String key) || unconfirmed.contains(key)) continue;
                try {
                    var date = LocalDate.parse(key);
                    if (date.toString().equals(key)) days.add(date);
                } catch (DateTimeParseException ignored) { }
            }
        }
        var sorted = new ArrayList<>(days);
        return List.copyOf(sorted.subList(Math.max(0, sorted.size() - CAP), sorted.size()));
    }

    /** Single writer. A failed disk commit may already have changed volatile SharedPreferences. */
    Result add(LocalDate day, Store store) {
        var known = confirmed(store.read());
        if (known.contains(day)) return Result.ALREADY_SAVED;
        String key = day.toString();
        var next = new HashSet<String>();
        // Keep this deliberate mark and the newest other marks within the small local bound.
        int first = Math.max(0, known.size() - (CAP - 1));
        for (int i = first; i < known.size(); i++) next.add(known.get(i).toString());
        next.add(key);
        unconfirmed.add(key);
        if (!store.confirm(next)) {
            Object volatileState = store.read();
            if (volatileState instanceof Set<?> set) unconfirmed.retainAll(set);
            return Result.NOT_CONFIRMED;
        }
        // The freshly persisted set contains the deliberate mark and confirmed older marks only.
        unconfirmed.clear();
        return Result.SAVED;
    }
}
