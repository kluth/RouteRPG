package app.kiloquest.wear;

import android.content.SharedPreferences;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Versioning original interval writers makes a change-and-change-back stale too. */
final class IntervalPair {
    static final String TRAVEL = "travel_minutes";
    static final String BREAK = "break_minutes";
    private static final String REVISION = "interval_pair_revision";

    record Snapshot(Integer travelRaw, Integer breakRaw, String revision) {
        int travel() { return PausePlan.validMinutes(travelRaw == null ? 0 : travelRaw, false); }
        int rest() { return PausePlan.validMinutes(breakRaw == null ? 0 : breakRaw, true); }
    }

    private IntervalPair() {}

    static Snapshot snapshot(Map<String, ?> values) {
        Object travel = values.get(TRAVEL), rest = values.get(BREAK), rev = values.get(REVISION);
        if (travel != null && !(travel instanceof Integer) || rest != null && !(rest instanceof Integer)
                || rev != null && !(rev instanceof String)) return null;
        return new Snapshot((Integer) travel, (Integer) rest, (String) rev);
    }

    static SharedPreferences.Editor edit(SharedPreferences prefs) {
        return prefs.edit().putString(REVISION, UUID.randomUUID().toString());
    }

    /** All writers for these keys run on the main thread in this app process. */
    static boolean apply(SharedPreferences prefs, Snapshot expected, int travel, int rest) {
        Map<String, ?> current = prefs.getAll();
        if (expected == null || !Objects.equals(expected, snapshot(current))
                || !DeparturePlanActivity.idleTimer(current)
                || PausePlan.validMinutes(travel, false) != travel
                || PausePlan.validMinutes(rest, true) != rest) return false;
        edit(prefs).putInt(TRAVEL, travel).putInt(BREAK, rest).apply();
        return true;
    }
}
