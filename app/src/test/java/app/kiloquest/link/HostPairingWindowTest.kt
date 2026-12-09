package app.kiloquest.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostPairingWindowTest {
    @Test fun noNewGuestsBeforeGrantOrAfterExpiry() {
        var clock = 1_000L
        val window = HostPairingWindow { clock }
        assertFalse(window.permitsNewGuest())
        window.grant(0)
        assertFalse(window.permitsNewGuest())
        window.grant(120)
        clock = 120_999L
        assertTrue(window.permitsNewGuest())
        clock = 121_000L
        assertFalse(window.permitsNewGuest())
    }

    @Test fun stoppingHostingRevokesWindowAndGrantIsCapped() {
        var clock = 1_000L
        val window = HostPairingWindow { clock }
        window.grant(Int.MAX_VALUE)
        clock = 301_000L
        assertFalse(window.permitsNewGuest())
        window.grant(300)
        assertTrue(window.permitsNewGuest())
        window.clear()
        assertFalse(window.permitsNewGuest())
    }

    @Test fun unwelcomedSocketsOnlyGetHandshakeMessages() {
        assertTrue(mayReceiveFromUnwelcomedGuest(ClientMsg.Hello("Test", "MID")))
        assertFalse(mayReceiveFromUnwelcomedGuest(ClientMsg.ToiletRequest))
        assertTrue(maySendToUnwelcomedGuest(HostMsg.Welcome(Role.KID, 1)))
        assertTrue(maySendToUnwelcomedGuest(HostMsg.Denied(DenyReason.REFUSED)))
        assertFalse(maySendToUnwelcomedGuest(HostMsg.PositionMsg(null)))
    }
}
