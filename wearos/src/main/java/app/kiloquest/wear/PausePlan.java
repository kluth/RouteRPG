package app.kiloquest.wear;

public final class PausePlan {
    static final int SHORT_BREAK_MINUTES = 5;
    private static final long MINUTE = 60_000L;
    static final long PAUSE_DISPLAY_LIMIT_MS = 5 * MINUTE;
    private static final int[] TRAVEL = {45, 60, 90, 120};
    private static final int[] BREAK = {5, 10, 15, 20};
    private static final int[] ONE_OFF_BREAK = {15, 20, 25};

    private PausePlan() {}

    public static int[] options(boolean isBreak) {
        return (isBreak ? BREAK : TRAVEL).clone();
    }

    static int validMinutes(int minutes, boolean isBreak) {
        for (int valid : isBreak ? BREAK : TRAVEL) {
            if (minutes == valid) return minutes;
        }
        return defaultMinutes(isBreak);
    }

    static int defaultMinutes(boolean isBreak) {
        return isBreak ? 10 : 90;
    }

    static int nextIntervalMinutes(boolean currentIsBreak, int plannedTravel, int plannedBreak) {
        return currentIsBreak ? validMinutes(plannedTravel, false) : validMinutes(plannedBreak, true);
    }

    public static long deadline(long now, int minutes, boolean isBreak) {
        return now + validMinutes(minutes, isBreak) * MINUTE;
    }

    public static long secondsRemaining(long deadline, long now) {
        if (deadline <= now) return 0;
        long remaining = Math.min(deadline - now, 24 * 60 * MINUTE);
        return (remaining + 999) / 1000;
    }

    static boolean canExtendBreak(long end, long startedAt, long now, boolean isBreak,
                                  long maxBreakMs, long extensionMs) {
        return isBreak && startedAt > 0 && startedAt <= now && end > now
            && end <= Long.MAX_VALUE - extensionMs
            && end - startedAt <= maxBreakMs - extensionMs;
    }

    static boolean canStartShortBreak(boolean foreground, long end, int plannedBreakMinutes) {
        return foreground && end == 0
            && validMinutes(plannedBreakMinutes, true) != SHORT_BREAK_MINUTES;
    }

    static int[] oneOffBreakOptions() {
        return ONE_OFF_BREAK.clone();
    }

    /** Returns zero on any stale/invalid choice; one-off durations never become saved presets. */
    static long oneOffBreakDeadline(boolean foreground, long end, int plannedBreak, int requested, long now) {
        if (!foreground || end != 0 || requested == validMinutes(plannedBreak, true)) return 0;
        for (int candidate : ONE_OFF_BREAK) {
            if (candidate == requested) return now + candidate * MINUTE;
        }
        return 0;
    }

    static boolean canOfferPauseDisplay(boolean foreground, boolean isBreak, long end, long now) {
        return foreground && isBreak && end > 0 && end > now;
    }

    static boolean keepPauseDisplayOn(boolean foreground, boolean isBreak, long end, long now,
            long displayUntilElapsed, long elapsed) {
        return canOfferPauseDisplay(foreground, isBreak, end, now)
            && displayUntilElapsed > 0 && elapsed < displayUntilElapsed;
    }

    // Reject a queued alarm that no longer corresponds to the active timer.
    public static boolean reminderDue(long activeEnd, long alarmEnd, long now) {
        return activeEnd > 0 && activeEnd == alarmEnd && now >= activeEnd;
    }
}
