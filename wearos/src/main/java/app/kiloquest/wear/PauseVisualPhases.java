package app.kiloquest.wear;

/** Visual-only local checklist for one proven pause. No clock or timer ownership. */
final class PauseVisualPhases {
    enum Step { CLOSED, CHOOSE, REST, NEXT }
    enum Choice { WATER, SNACK }
    record Target(long start, long end) {}
    record View(Step step, Choice choice) {}
    private Target target;
    private Step step = Step.CLOSED;
    private Choice choice;

    Target bind(boolean available, long start, long end) {
        if (!available || start <= 0 || end <= start) {
            clear();
            target = null;
            return null;
        }
        if (target == null || target.start() != start) clear();
        target = new Target(start, end);
        return target;
    }

    private boolean matches(Target expected) { return expected != null && expected.equals(target); }

    void open(Target expected) {
        if (matches(expected) && step == Step.CLOSED) step = Step.CHOOSE;
    }

    void choose(Target expected, Choice selected) {
        if (!matches(expected) || step != Step.CHOOSE || selected == null) return;
        choice = selected;
        step = Step.REST;
    }

    void next(Target expected) {
        if (matches(expected) && step == Step.REST) step = Step.NEXT;
    }

    void close() { clear(); }

    View view() { return new View(step, choice); }

    private void clear() {
        step = Step.CLOSED;
        choice = null;
    }
}
