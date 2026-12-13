package app.kiloquest.wear;

import android.content.Context;
import android.content.SharedPreferences;

final class BreakReadout {
    static final String KEY = "coarse_break_readout";
    static final int UNDER_ONE_MINUTE = -1;
    private static final long MINUTE = 60_000L;

    private BreakReadout() {}

    static boolean enabled(SharedPreferences state) {
        return state.getBoolean(KEY, false);
    }

    static void toggle(SharedPreferences state) {
        state.edit().putBoolean(KEY, !enabled(state)).apply();
    }

    /** Format only: callers continue to decide activity from the existing timer state. */
    static int bucket(long deadline, long now) {
        if (deadline <= now) return 0;
        // Match the exact readout's display horizon, not the timer's actual boundary.
        long remaining = Math.min(deadline - now, 24 * 60 * MINUTE);
        if (remaining < MINUTE) return UNDER_ONE_MINUTE;
        return (int) (1 + (remaining - 1) / MINUTE);
    }

    static String text(Context context, int bucket) {
        return bucket == UNDER_ONE_MINUTE ? context.getString(R.string.break_readout_last_minute)
            : context.getString(R.string.break_readout_minutes, bucket);
    }
}
