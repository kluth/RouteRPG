package app.kiloquest.wear;

import java.util.Optional;
import java.util.UUID;

/** One deliberate, in-memory passenger request. No transport, UI, timer action, or persistence. */
final class PassengerPauseRequest {
    static final long TIMEOUT_MS = 10_000;
    enum Role { PASSENGER, DRIVER, PARKED, UNKNOWN }
    enum Link { AUTHENTICATED, DISCONNECTED, UNKNOWN }
    enum Status { READY, PENDING, DELIVERED, TIMED_OUT, DISCONNECTED, UNAVAILABLE }
    record Observation(Role role, Link link, UUID sessionId) {
        boolean eligible() {
            return role == Role.PASSENGER && link == Link.AUTHENTICATED
                && sessionId != null && !sessionId.equals(new UUID(0, 0));
        }
    }

    /** Correlation identifiers only; never put text, identity or location in the request. */
    record Envelope(UUID sessionId, UUID requestId) {}
    /**
     * Construct only after authenticating the expected phone app and matching the live session.
     * This type does not authenticate wire data. A receipt means delivered, not a planned stop.
     */
    record AuthenticatedReceipt(Envelope binding) {}

    private Status status = Status.READY;
    private Envelope pending;
    private long deadline;
    private long lastTime;

    synchronized Optional<Envelope> request(Observation live, long elapsedMs) {
        if (status != Status.READY) return Optional.empty();
        if (live == null || !live.eligible() || elapsedMs < 0 || elapsedMs > Long.MAX_VALUE - TIMEOUT_MS) {
            status = live != null && live.link() == Link.DISCONNECTED ? Status.DISCONNECTED : Status.UNAVAILABLE;
            return Optional.empty();
        }
        pending = new Envelope(live.sessionId(), UUID.randomUUID());
        deadline = elapsedMs + TIMEOUT_MS;
        lastTime = elapsedMs;
        status = Status.PENDING;
        return Optional.of(pending);
    }

    synchronized Status observe(Observation live, long elapsedMs) {
        update(live, elapsedMs);
        return status;
    }

    synchronized boolean receive(AuthenticatedReceipt receipt, Observation live, long elapsedMs) {
        update(live, elapsedMs);
        if (status != Status.PENDING || receipt == null || !pending.equals(receipt.binding())) return false;
        finish(Status.DELIVERED);
        return true;
    }

    synchronized void close() {
        if (status == Status.READY || status == Status.PENDING) finish(Status.UNAVAILABLE);
    }

    private void update(Observation live, long elapsedMs) {
        if (status != Status.PENDING) return;
        if (elapsedMs < lastTime) { finish(Status.UNAVAILABLE); return; }
        lastTime = elapsedMs;
        if (elapsedMs >= deadline) { finish(Status.TIMED_OUT); return; }
        if (live != null && live.link() == Link.DISCONNECTED) { finish(Status.DISCONNECTED); return; }
        if (live == null || !live.eligible() || !pending.sessionId().equals(live.sessionId())) {
            finish(Status.UNAVAILABLE);
        }
    }

    private void finish(Status terminal) {
        pending = null;
        deadline = 0;
        status = terminal;
    }
}
