package app.kiloquest.wear;

public final class PausePlan {
    private static final long MINUTE = 60_000L;
    private static final int[] TRAVEL = {45, 60, 90, 120};
    private static final int[] BREAK = {5, 10, 15, 20};

    private PausePlan() {}

    public static int[] options(boolean isBreak) {
        return (isBreak ? BREAK : TRAVEL).clone();
    }

    static int validMinutes(int minutes, boolean isBreak) {
        for (int valid : isBreak ? BREAK : TRAVEL) {
            if (minutes == valid) return minutes;
        }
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

    // Reject a queued alarm that no longer corresponds to the active timer.
    public static boolean reminderDue(long activeEnd, long alarmEnd, long now) {
        return activeEnd > 0 && activeEnd == alarmEnd && now >= activeEnd;
    }
}
