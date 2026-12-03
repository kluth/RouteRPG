package app.kiloquest.wear;

public final class PausePlanTest {
    private static int checks;
    public static void main(String[] args) {
        long now = 100_000_000;
        equal(now + 45 * 60_000, PausePlan.deadline(now, 45, false));
        equal(now + 15 * 60_000, PausePlan.deadline(now, 15, true));
        equal(now + 90 * 60_000, PausePlan.deadline(now, 10, false));
        equal(now + 10 * 60_000, PausePlan.deadline(now, 90, true));
        equal(1, PausePlan.secondsRemaining(now + 20, now));
        equal(0, PausePlan.secondsRemaining(now - 1, now));
        eq(true, PausePlan.reminderDue(now, now, now));
        eq(false, PausePlan.reminderDue(now + 10_000, now, now));
        eq(false, PausePlan.reminderDue(now, now, now - 1));
        eq(false, PausePlan.reminderDue(0, 0, now));
        int[] options = PausePlan.options(false);
        options[0] = 9;
        equal(45, PausePlan.options(false)[0]);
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
