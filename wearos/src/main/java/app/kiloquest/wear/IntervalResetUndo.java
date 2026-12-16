package app.kiloquest.wear;

final class IntervalResetUndo {
    static IntervalPairDraft.Source receipt(IntervalPairDraft.Source before) {
        if (before == null || !valid(before.drive(), false) || !valid(before.pause(), true)) return null;
        boolean changesDrive = before.drive() != null && before.drive() != PausePlan.defaultMinutes(false);
        boolean changesPause = before.pause() != null && before.pause() != PausePlan.defaultMinutes(true);
        return changesDrive || changesPause ? before : null;
    }

    static boolean canRestore(IntervalPairDraft.Source before, IntervalPairDraft.Source current, boolean idle) {
        return idle && receipt(before) != null && current != null
            && current.drive() == null && current.pause() == null;
    }

    private static boolean valid(Integer value, boolean breaks) {
        return value == null || value == PausePlan.validMinutes(value, breaks);
    }
}
