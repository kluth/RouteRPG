package app.kiloquest.wear;

import java.util.UUID;
import org.junit.Test;

import static app.kiloquest.wear.PassengerPauseRequest.Status.*;
import static org.junit.Assert.*;

/** Gives the pure Java state checks a standard Android Gradle/JUnit entry point. */
public class PassengerPauseRequestJUnitTest {
    @Test public void acceptsOnlyCurrentAuthenticatedReceipt() {
        PassengerPauseRequestTest.main(new String[0]);
    }

    @Test public void acceptsTheLargestRepresentableDeadlineOnlyBeforeIt() {
        var current = observation(PassengerPauseRequest.Link.AUTHENTICATED);
        long maxStart = Long.MAX_VALUE - PassengerPauseRequest.TIMEOUT_MS;
        var accepted = new PassengerPauseRequest();
        var timely = receipt(accepted, current, maxStart);
        assertTrue(accepted.receive(timely, current, Long.MAX_VALUE - 1));
        assertEquals(DELIVERED, accepted.observe(current, Long.MAX_VALUE));

        var expired = new PassengerPauseRequest();
        var boundary = receipt(expired, current, maxStart);
        assertFalse(expired.receive(boundary, current, Long.MAX_VALUE));
        assertEquals(TIMED_OUT, expired.observe(current, Long.MAX_VALUE));

        var overflow = new PassengerPauseRequest();
        assertTrue(overflow.request(current, maxStart + 1).isEmpty());
        assertEquals(UNAVAILABLE, overflow.observe(current, maxStart + 1));
    }

    @Test public void deliveredReceiptRemainsTerminalAndCannotDeliverNewAttempt() {
        var current = observation(PassengerPauseRequest.Link.AUTHENTICATED);
        var first = new PassengerPauseRequest();
        var firstReceipt = receipt(first, current, 100);
        assertTrue(first.receive(firstReceipt, current, 101));
        first.close();
        assertEquals(DELIVERED, first.observe(observation(PassengerPauseRequest.Link.DISCONNECTED), 102));
        assertFalse(first.receive(firstReceipt, current, 103));

        var second = new PassengerPauseRequest();
        var secondReceipt = receipt(second, current, 104);
        assertFalse(second.receive(firstReceipt, current, 105));
        assertEquals(PENDING, second.observe(current, 105));
        assertTrue(second.receive(secondReceipt, current, 106));
    }

    private static PassengerPauseRequest.Observation observation(PassengerPauseRequest.Link link) {
        return new PassengerPauseRequest.Observation(
                PassengerPauseRequest.Role.PASSENGER, link, new UUID(0, 1));
    }

    private static PassengerPauseRequest.AuthenticatedReceipt receipt(PassengerPauseRequest attempt,
            PassengerPauseRequest.Observation current, long now) {
        return new PassengerPauseRequest.AuthenticatedReceipt(attempt.request(current, now).orElseThrow());
    }
}
