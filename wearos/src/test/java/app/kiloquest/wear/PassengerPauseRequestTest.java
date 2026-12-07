package app.kiloquest.wear;

import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;
import static app.kiloquest.wear.PassengerPauseRequest.Link.*;
import static app.kiloquest.wear.PassengerPauseRequest.Role.*;
import static app.kiloquest.wear.PassengerPauseRequest.Status.*;

public final class PassengerPauseRequestTest {
    @Test public void gatesRequestsAndReceiptsToFreshAuthenticatedPassengerSession() {
        var id = new UUID(0, 1);
        var other = new UUID(0, 2);
        var good = obs(PASSENGER, AUTHENTICATED, id);
        for (var role : new PassengerPauseRequest.Role[]{DRIVER, PARKED, PassengerPauseRequest.Role.UNKNOWN}) {
            var n = new PassengerPauseRequest();
            assertTrue(n.request(obs(role, AUTHENTICATED, id), 0).isEmpty());
            assertTrue(n.observe(good, 0) == UNAVAILABLE);
            assertTrue(n.request(good, 1).isEmpty());
        }
        var offline = new PassengerPauseRequest();
        assertTrue(offline.request(obs(PASSENGER, PassengerPauseRequest.Link.DISCONNECTED, id), 0).isEmpty());
        assertTrue(offline.observe(good, 0) == PassengerPauseRequest.Status.DISCONNECTED);
        assertTrue(new PassengerPauseRequest().request(null, 0).isEmpty());
        assertTrue(new PassengerPauseRequest().request(obs(PASSENGER, AUTHENTICATED, new UUID(0,0)), 0).isEmpty());
        assertTrue(new PassengerPauseRequest().request(good, -1).isEmpty());
        assertTrue(new PassengerPauseRequest().request(good, Long.MAX_VALUE).isEmpty());

        var req = new PassengerPauseRequest();
        assertTrue(req.observe(good, 100) == READY); // Observing a watch never sends.
        var envelope = req.request(good, 100).orElseThrow();
        assertTrue(envelope.sessionId().equals(id));
        assertTrue(req.request(good, 101).isEmpty()); // Double input yields no second envelope.
        var receipt = ack(envelope);
        assertTrue(!req.receive(null, good, 102));
        assertTrue(!req.receive(ack(null), good, 103));
        assertTrue(!req.receive(ack(new PassengerPauseRequest.Envelope(other, envelope.requestId())), good, 104));
        var unrelated = new PassengerPauseRequest();
        var different = unrelated.request(good, 100).orElseThrow();
        assertTrue(!different.requestId().equals(envelope.requestId()));
        assertTrue(!req.receive(ack(different), good, 105));
        assertTrue(req.observe(good, 10_099) == PENDING);
        assertTrue(req.receive(receipt, good, 10_099));
        assertTrue(req.observe(good, 10_100) == DELIVERED);
        assertTrue(!req.receive(receipt, good, 10_101));

        var expiry = new PassengerPauseRequest();
        var old = ack(expiry.request(good, 100).orElseThrow());
        assertTrue(!expiry.receive(old, good, 10_100)); // At exact limit the receipt is late.
        assertTrue(expiry.observe(good, 10_100) == TIMED_OUT);
        assertTrue(!expiry.receive(old, good, 10_101));
        assertTrue(expiry.request(good, 10_102).isEmpty());
        var retry = new PassengerPauseRequest();
        var fresh = ack(retry.request(good, 10_103).orElseThrow());
        assertTrue(!retry.receive(old, good, 10_104));
        assertTrue(retry.receive(fresh, good, 10_105));

        var broken = new PassengerPauseRequest();
        var pending = ack(broken.request(good, 100).orElseThrow());
        assertTrue(broken.observe(obs(PASSENGER, PassengerPauseRequest.Link.DISCONNECTED, id), 102)
            == PassengerPauseRequest.Status.DISCONNECTED);
        assertTrue(!broken.receive(pending, good, 103));
        for (var stale : new PassengerPauseRequest.Observation[]{
                obs(PASSENGER, AUTHENTICATED, other), obs(DRIVER, AUTHENTICATED, id),
                obs(PASSENGER, PassengerPauseRequest.Link.UNKNOWN, id), null}) {
            var b = new PassengerPauseRequest();
            var token = ack(b.request(good, 2).orElseThrow());
            assertTrue(!b.receive(token, stale, 3));
            assertTrue(b.observe(good, 4) == UNAVAILABLE);
            assertTrue(!b.receive(token, good, 5));
        }
        var backwards = new PassengerPauseRequest();
        var token = ack(backwards.request(good, 10).orElseThrow());
        assertTrue(backwards.observe(good, 20) == PENDING);
        assertTrue(!backwards.receive(token, good, 19));
        assertTrue(backwards.observe(good, 21) == UNAVAILABLE);
        var closed = new PassengerPauseRequest();
        var stale = ack(closed.request(good, 10).orElseThrow());
        closed.close();
        assertTrue(!closed.receive(stale, good, 11));
        assertTrue(closed.observe(good, 11) == UNAVAILABLE);
    }

    @Test public void largestSupportedDeadlineAcceptsOnlyBeforeLongMaxValue() {
        var current = obs(PASSENGER, AUTHENTICATED, new UUID(0, 1));
        long lastValidStart = Long.MAX_VALUE - PassengerPauseRequest.TIMEOUT_MS;
        var accepted = new PassengerPauseRequest();
        var timely = ack(accepted.request(current, lastValidStart).orElseThrow());
        assertTrue(accepted.receive(timely, current, Long.MAX_VALUE - 1));
        assertEquals(DELIVERED, accepted.observe(current, Long.MAX_VALUE));

        var expired = new PassengerPauseRequest();
        var boundary = ack(expired.request(current, lastValidStart).orElseThrow());
        assertFalse(expired.receive(boundary, current, Long.MAX_VALUE));
        assertEquals(TIMED_OUT, expired.observe(current, Long.MAX_VALUE));

        var overflow = new PassengerPauseRequest();
        assertTrue(overflow.request(current, lastValidStart + 1).isEmpty());
        assertEquals(UNAVAILABLE, overflow.observe(current, lastValidStart + 1));
    }

    @Test public void acceptedReceiptIsTerminalForItsAttemptButCannotDeliverAnotherAttempt() {
        var current = obs(PASSENGER, AUTHENTICATED, new UUID(0, 1));
        var disconnected = obs(PASSENGER, PassengerPauseRequest.Link.DISCONNECTED, new UUID(0, 1));
        var first = new PassengerPauseRequest();
        var firstReceipt = ack(first.request(current, 100).orElseThrow());
        assertTrue(first.receive(firstReceipt, current, 101));
        first.close();
        assertEquals(DELIVERED, first.observe(disconnected, 102));
        assertFalse(first.receive(firstReceipt, current, 103));

        var second = new PassengerPauseRequest();
        var secondReceipt = ack(second.request(current, 104).orElseThrow());
        assertFalse(second.receive(firstReceipt, current, 105));
        assertEquals(PENDING, second.observe(current, 105));
        assertTrue(second.receive(secondReceipt, current, 106));
    }

    private static PassengerPauseRequest.Observation obs(
            PassengerPauseRequest.Role role, PassengerPauseRequest.Link link, UUID session) {
        return new PassengerPauseRequest.Observation(role, link, session);
    }
    private static PassengerPauseRequest.AuthenticatedReceipt ack(PassengerPauseRequest.Envelope envelope) {
        return new PassengerPauseRequest.AuthenticatedReceipt(envelope);
    }
}
