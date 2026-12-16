package app.kiloquest.wear;

import java.util.Map;

/** Foreground sample walkthrough; no clock, storage, timer or alarm capability. */
final class PracticePause {
    enum Step { CLOSED, READY, DRIVE, BREAK, DONE }
    record Preview(Step step, int exampleMinutes) {}
    private Step step = Step.CLOSED;

    static boolean idleTimerSnapshot(Map<String, ?> values, String endKey, String breakKey, String startKey) {
        Object end = values.get(endKey);
        return (end == null && !values.containsKey(endKey) || Long.valueOf(0L).equals(end))
            && !values.containsKey(breakKey) && !values.containsKey(startKey);
    }

    Preview render(boolean available) {
        if (!available) close();
        return new Preview(step, switch (step) {
            case DRIVE -> 25;
            case BREAK -> 8;
            default -> 0;
        });
    }

    void advance(boolean available, Step expected) {
        if (!available) { close(); return; }
        if (expected != step) return;
        step = switch (step) {
            case CLOSED -> Step.READY;
            case READY -> Step.DRIVE;
            case DRIVE -> Step.BREAK;
            case BREAK -> Step.DONE;
            case DONE -> Step.READY;
        };
    }

    void close() { step = Step.CLOSED; }
}
