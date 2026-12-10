package app.kiloquest.wear;

public final class PausePlanTest {
    private static int checks;
    public static void main(String[] args) {
        long now = 100_000_000;
        long extension = 5 * 60_000L;
        long maxBreak = 30 * 60_000L;
        eq(true, PausePlan.canExtendBreak(now + 600_000, now, now, true, maxBreak, extension));
        eq(true, PausePlan.canExtendBreak(now + 1_500_000, now, now, true, maxBreak, extension));
        eq(false, PausePlan.canExtendBreak(now + 1_500_001, now, now, true, maxBreak, extension));
        eq(false, PausePlan.canExtendBreak(now + 600_000, now + 1, now, true, maxBreak, extension));
        eq(false, PausePlan.canExtendBreak(now + 600_000, Long.MAX_VALUE, now, true, maxBreak, extension));
        eq(false, PausePlan.canExtendBreak(now, now - 1, now, true, maxBreak, extension));
        eq(false, PausePlan.canExtendBreak(now + 1, now - 1, now, false, maxBreak, extension));
        eq(false, PausePlan.canExtendBreak(Long.MAX_VALUE, Long.MAX_VALUE - 10, Long.MAX_VALUE - 1, true, maxBreak, extension));
        equal(now + 45 * 60_000, PausePlan.deadline(now, 45, false));
        equal(now + 15 * 60_000, PausePlan.deadline(now, 15, true));
        equal(now + 90 * 60_000, PausePlan.deadline(now, 10, false));
        equal(now + 10 * 60_000, PausePlan.deadline(now, 90, true));
        equal(1, PausePlan.secondsRemaining(now + 20, now));
        equal(0, PausePlan.secondsRemaining(now - 1, now));
        equal(1, PausePlan.secondsRemaining(now + 1, now));
        equal(0, PausePlan.secondsRemaining(now, now));
        eq(true, PausePlan.reminderDue(now, now, now));
        eq(false, PausePlan.reminderDue(now + 10_000, now, now));
        eq(false, PausePlan.reminderDue(now, now, now - 1));
        eq(false, PausePlan.reminderDue(0, 0, now));
        int[] options = PausePlan.options(false);
        options[0] = 9;
        equal(45, PausePlan.options(false)[0]);
        for (boolean isBreak : new boolean[] {false, true}) {
            for (int option : PausePlan.options(isBreak)) {
                equal(option, PausePlan.validMinutes(option, isBreak));
                equal(now + option * 60_000L, PausePlan.deadline(now, option, isBreak));
            }
        }
        equal(10, PausePlan.defaultMinutes(true));
        equal(90, PausePlan.defaultMinutes(false));
        equal(PausePlan.defaultMinutes(true), PausePlan.validMinutes(0, true));
        equal(PausePlan.defaultMinutes(false), PausePlan.validMinutes(0, false));
        equal(10, PausePlan.validMinutes(120, true));
        equal(90, PausePlan.validMinutes(20, false));
        equal(10, PausePlan.validMinutes(0, true));
        equal(90, PausePlan.validMinutes(-1, false));
        equal(15, PausePlan.nextIntervalMinutes(false, 60, 15));
        equal(60, PausePlan.nextIntervalMinutes(true, 60, 15));
        equal(20, PausePlan.nextIntervalMinutes(false, 60, 20));
        equal(45, PausePlan.nextIntervalMinutes(true, 45, 15));
        equal(10, PausePlan.nextIntervalMinutes(false, 45, 45));
        equal(90, PausePlan.nextIntervalMinutes(true, 20, 20));
        long end = now + 60_000;
        long elapsed = 2_000;
        long displayUntil = elapsed + PausePlan.PAUSE_DISPLAY_LIMIT_MS;
        equal(300_000, PausePlan.PAUSE_DISPLAY_LIMIT_MS);
        eq(true, PausePlan.canOfferPauseDisplay(true, true, end, now));
        eq(false, PausePlan.keepPauseDisplayOn(true, true, end, now, 0, elapsed));
        eq(true, PausePlan.keepPauseDisplayOn(true, true, end, now, displayUntil, displayUntil - 1));
        eq(false, PausePlan.keepPauseDisplayOn(true, true, end, now, displayUntil, displayUntil));
        eq(false, PausePlan.keepPauseDisplayOn(false, true, end, now, displayUntil, elapsed));
        eq(false, PausePlan.keepPauseDisplayOn(true, false, end, now, displayUntil, elapsed));
        eq(false, PausePlan.keepPauseDisplayOn(true, true, end, end, displayUntil, elapsed));
        eq(false, PausePlan.keepPauseDisplayOn(true, true, 0, now, displayUntil, elapsed));
        eq(true, PausePlan.canStartShortBreak(true, 0, 10));
        eq(false, PausePlan.canStartShortBreak(true, now, 20));
        eq(false, PausePlan.canStartShortBreak(true, now + 1, 10));
        eq(false, PausePlan.canStartShortBreak(true, now - 1, 10));
        eq(false, PausePlan.canStartShortBreak(true, -1, 10));
        eq(false, PausePlan.canStartShortBreak(false, 0, 10));
        eq(false, PausePlan.canStartShortBreak(true, 0, 5));
        equal(now + 5 * 60_000, PausePlan.deadline(now, PausePlan.SHORT_BREAK_MINUTES, true));
        int[] oneOffOptions = PausePlan.oneOffBreakOptions();
        equal(3, oneOffOptions.length);
        oneOffOptions[0] = 45;
        equal(15, PausePlan.oneOffBreakOptions()[0]);
        for (int duration : new int[]{15, 20, 25}) {
            equal(now + duration * 60_000L, PausePlan.oneOffBreakDeadline(true, 0, 10, duration, now));
        }
        equal(0, PausePlan.oneOffBreakDeadline(true, 0, 15, 15, now)); // Applies the existing normal button instead.
        equal(0, PausePlan.oneOffBreakDeadline(false, 0, 10, 25, now));
        equal(0, PausePlan.oneOffBreakDeadline(true, now + 1, 10, 25, now));
        equal(0, PausePlan.oneOffBreakDeadline(true, now - 1, 10, 25, now));
        equal(0, PausePlan.oneOffBreakDeadline(true, -1, 10, 25, now));
        equal(0, PausePlan.oneOffBreakDeadline(true, 0, 10, 45, now));
        equal(0, PausePlan.oneOffBreakDeadline(true, 0, 10, 5, now));
        equal(10, PausePlan.validMinutes(25, true)); // Existing persisted preset policy stays intact.
        System.out.println("Passed " + checks + " Wear OS pause planner checks");
    }
    private static void equal(long expected, long actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
        checks++;
    }
    private static void eq(boolean expected, boolean actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
        checks++;
    }
}
