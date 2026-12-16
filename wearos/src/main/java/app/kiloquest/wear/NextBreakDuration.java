package app.kiloquest.wear;

/** Explicit next-regular-break override; planning never starts or owns a timer. */
final class NextBreakDuration {
    record Start(long deadline, boolean consume) {}

    static Integer pending(Object raw) {
        if (!(raw instanceof Integer value)) return null;
        for (int candidate : PausePlan.options(true)) if (candidate == value) return value;
        return null;
    }

    static boolean canQueue(boolean resumed, boolean idle, int choice, int standard) {
        return resumed && idle && pending(choice) != null && choice != standard;
    }

    static Start regularStart(boolean resumed, boolean currentIsBreak, long currentEnd, long now,
            int standard, Object queued) {
        if (!resumed || currentIsBreak && currentEnd > now) return null;
        Integer oneTime = pending(queued);
        return new Start(PausePlan.deadline(now, oneTime == null ? standard : oneTime, true), queued != null);
    }
}
