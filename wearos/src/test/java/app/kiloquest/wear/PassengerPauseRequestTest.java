package app.kiloquest.wear;

import java.util.UUID;
import static app.kiloquest.wear.PassengerPauseRequest.Link.*;
import static app.kiloquest.wear.PassengerPauseRequest.Role.*;
import static app.kiloquest.wear.PassengerPauseRequest.Status.*;

public final class PassengerPauseRequestTest {
    private static int checks;
    public static void main(String[] args) {
        var id = new UUID(0, 1);
        var other = new UUID(0, 2);
        var good = obs(PASSENGER, AUTHENTICATED, id);
        for (var role : new PassengerPauseRequest.Role[]{DRIVER, PARKED, PassengerPauseRequest.Role.UNKNOWN}) {
            var n = new PassengerPauseRequest();
            yes(n.request(obs(role, AUTHENTICATED, id), 0).isEmpty());
            yes(n.observe(good, 0) == UNAVAILABLE);
            yes(n.request(good, 1).isEmpty());
        }
        var offline = new PassengerPauseRequest();
        yes(offline.request(obs(PASSENGER, PassengerPauseRequest.Link.DISCONNECTED, id), 0).isEmpty());
        yes(offline.observe(good, 0) == PassengerPauseRequest.Status.DISCONNECTED);
        yes(new PassengerPauseRequest().request(null, 0).isEmpty());
        yes(new PassengerPauseRequest().request(obs(PASSENGER, AUTHENTICATED, new UUID(0,0)), 0).isEmpty());
        yes(new PassengerPauseRequest().request(good, -1).isEmpty());
        yes(new PassengerPauseRequest().request(good, Long.MAX_VALUE).isEmpty());

        var req = new PassengerPauseRequest();
        yes(req.observe(good, 100) == READY); // Observing a watch never sends.
        var envelope = req.request(good, 100).orElseThrow();
        yes(envelope.sessionId().equals(id));
        yes(req.request(good, 101).isEmpty()); // Double input yields no second envelope.
        var receipt = ack(envelope);
        yes(!req.receive(null, good, 102));
        yes(!req.receive(ack(null), good, 103));
        yes(!req.receive(ack(new PassengerPauseRequest.Envelope(other, envelope.requestId())), good, 104));
        var unrelated = new PassengerPauseRequest();
        var different = unrelated.request(good, 100).orElseThrow();
        yes(!different.requestId().equals(envelope.requestId()));
        yes(!req.receive(ack(different), good, 105));
        yes(req.observe(good, 10_099) == PENDING);
        yes(req.receive(receipt, good, 10_099));
        yes(req.observe(good, 10_100) == DELIVERED);
        yes(!req.receive(receipt, good, 10_101));

        var expiry = new PassengerPauseRequest();
        var old = ack(expiry.request(good, 100).orElseThrow());
        yes(!expiry.receive(old, good, 10_100)); // At exact limit the receipt is late.
        yes(expiry.observe(good, 10_100) == TIMED_OUT);
        yes(!expiry.receive(old, good, 10_101));
        yes(expiry.request(good, 10_102).isEmpty());
        var retry = new PassengerPauseRequest();
        var fresh = ack(retry.request(good, 10_103).orElseThrow());
        yes(!retry.receive(old, good, 10_104));
        yes(retry.receive(fresh, good, 10_105));

        var broken = new PassengerPauseRequest();
        var pending = ack(broken.request(good, 100).orElseThrow());
        yes(broken.observe(obs(PASSENGER, PassengerPauseRequest.Link.DISCONNECTED, id), 102)
            == PassengerPauseRequest.Status.DISCONNECTED);
        yes(!broken.receive(pending, good, 103));
        for (var stale : new PassengerPauseRequest.Observation[]{
                obs(PASSENGER, AUTHENTICATED, other), obs(DRIVER, AUTHENTICATED, id),
                obs(PASSENGER, PassengerPauseRequest.Link.UNKNOWN, id), null}) {
            var b = new PassengerPauseRequest();
            var token = ack(b.request(good, 2).orElseThrow());
            yes(!b.receive(token, stale, 3));
            yes(b.observe(good, 4) == UNAVAILABLE);
            yes(!b.receive(token, good, 5));
        }
        var backwards = new PassengerPauseRequest();
        var token = ack(backwards.request(good, 10).orElseThrow());
        yes(backwards.observe(good, 20) == PENDING);
        yes(!backwards.receive(token, good, 19));
        yes(backwards.observe(good, 21) == UNAVAILABLE);
        var closed = new PassengerPauseRequest();
        var stale = ack(closed.request(good, 10).orElseThrow());
        closed.close();
        yes(!closed.receive(stale, good, 11));
        yes(closed.observe(good, 11) == UNAVAILABLE);

        System.out.println("Passed " + checks + " passenger pause-request checks");
    }

    private static PassengerPauseRequest.Observation obs(
            PassengerPauseRequest.Role role, PassengerPauseRequest.Link link, UUID session) {
        return new PassengerPauseRequest.Observation(role, link, session);
    }
    private static PassengerPauseRequest.AuthenticatedReceipt ack(PassengerPauseRequest.Envelope envelope) {
        return new PassengerPauseRequest.AuthenticatedReceipt(envelope);
    }
    private static void yes(boolean pass) {
        if (!pass) throw new AssertionError("check " + (checks + 1));
        checks++;
    }
}
