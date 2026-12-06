package app.kiloquest.wear;

import java.util.List;
import java.util.Optional;

/** Finite, local selection of bundled spotting prompts. No I/O, audio, scoring, or persistence. */
final class LookOutsideSession {
    enum Role { PARKED, PASSENGER, DRIVER, UNKNOWN }
    // LOCAL means explicitly verified on this device, not a fallback from a lost link.
    enum Evidence { LOCAL, CONFIRMED_LINK, DISCONNECTED, STALE, UNKNOWN }
    enum Choice { FOUND, SKIP }
    enum Task {
        CLOUDS("day_clouds"), BRIDGE("bridge"), ANIMALS("cow"), BOAT("ship");
        private final String catalogId;
        Task(String catalogId) { this.catalogId = catalogId; }
        String catalogId() { return catalogId; }
    }

    /** Adapter generates a new revision on loss/reconnection, mode switch, or leaving foreground. */
    record Observation(Role role, Evidence evidence, long revision) {
        private boolean eligible() {
            return revision > 0 && ((role == Role.PARKED && evidence == Evidence.LOCAL)
                || (role == Role.PASSENGER && evidence == Evidence.CONFIRMED_LINK));
        }
    }

    static final class Card {
        private final Task task;
        private Card(Task task) { this.task = task; }
        Task task() { return task; }
    }

    record Resolution(Task task, Choice choice) {}

    private static final List<Task> TASKS = List.of(Task.values());
    private static final int CARDS_PER_SESSION = 3;
    private final Observation anchor;
    private final int start;
    private int completed;
    private Card current;
    private boolean open = true;

    private LookOutsideSession(Observation observation, int localVariation) {
        this.anchor = observation;
        this.start = Math.floorMod(localVariation, TASKS.size());
    }

    static Optional<LookOutsideSession> open(Observation live, int localVariation) {
        if (live == null || !live.eligible()) return Optional.empty();
        return Optional.of(new LookOutsideSession(live, localVariation));
    }

    /** Call only on a deliberate local request to show a card; never starts speech. */
    synchronized Optional<Card> next(Observation live) {
        if (!matches(live) || completed >= CARDS_PER_SESSION) return Optional.empty();
        if (current == null) current = new Card(TASKS.get((start + completed) % TASKS.size()));
        return Optional.of(current);
    }

    /** An opaque card can resolve once, and only in the session that issued it. */
    synchronized Optional<Resolution> respond(Card card, Choice choice, Observation live) {
        if (!matches(live) || card == null || card != current || choice == null) return Optional.empty();
        current = null;
        completed++;
        return Optional.of(new Resolution(card.task(), choice));
    }

    /** No state transition closes a real timer or writes session progress elsewhere. */
    synchronized void close() {
        open = false;
        current = null;
    }

    private boolean matches(Observation live) {
        if (open && anchor.equals(live)) return true;
        close();
        return false;
    }
}
