package app.kiloquest.wear;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Session-only preview for the pause preset. Never reads or writes a timer, settings or Android APIs.
 * The caller must pass a fresh observation for every interaction; a revision identifies the same
 * foreground and idle session (recreated/background windows invalidate the previous revision).
 */
final class PauseWheelDraft {
    enum Phase { IDLE, TRAVEL, BREAK, EXPIRED, UNKNOWN }

    record Observation(Phase phase, int configuredBreakMinutes, long revision) {}

    private final int[] options;
    private final int initialIndex;
    private final Observation anchor;
    private int index;
    private boolean open = true;

    private PauseWheelDraft(int[] options, int index, Observation anchor) {
        this.options = options;
        this.index = index;
        initialIndex = index;
        this.anchor = anchor;
    }

    static Optional<PauseWheelDraft> open(Observation live) {
        if (live == null || live.phase() != Phase.IDLE || live.revision() <= 0) return Optional.empty();
        int[] options = PausePlan.options(true);
        for (int i = 0; i < options.length; i++) {
            if (options[i] == live.configuredBreakMinutes()) {
                return Optional.of(new PauseWheelDraft(options, i, live));
            }
        }
        // Callers normalize absent preferences through PausePlan before opening; reject bad input.
        return Optional.empty();
    }

    OptionalInt preview(Observation live) {
        return matches(live) ? OptionalInt.of(options[index]) : OptionalInt.empty();
    }

    OptionalInt rotate(int steps, Observation live) {
        if (!matches(live)) return OptionalInt.empty();
        index = (int) Math.max(0L, Math.min(options.length - 1L, (long) index + steps));
        return OptionalInt.of(options[index]);
    }

    OptionalInt tap(int breakMinutes, Observation live) {
        if (!matches(live)) return OptionalInt.empty();
        for (int i = 0; i < options.length; i++) {
            if (options[i] == breakMinutes) {
                index = i;
                return OptionalInt.of(options[index]);
            }
        }
        return OptionalInt.empty();
    }

    /** The only method that returns a proposed preference, and only once. Never starts a timer. */
    OptionalInt confirm(Observation live) {
        if (!matches(live)) return OptionalInt.empty();
        open = false;
        return index == initialIndex ? OptionalInt.empty() : OptionalInt.of(options[index]);
    }

    void cancel() {
        open = false;
    }

    private boolean matches(Observation live) {
        if (open && Objects.equals(anchor, live)) return true;
        // Never revive an older draft on a later return to an apparently identical preference.
        open = false;
        return false;
    }
}
