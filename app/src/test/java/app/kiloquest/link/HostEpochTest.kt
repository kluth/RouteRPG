package app.kiloquest.link

import org.junit.Assert.*
import org.junit.Test

class HostEpochTest {
    @Test fun delayedAcceptAfterStopCannotRegisterOrResurrectOldPeer() {
        val host = HostEpoch<Any>()
        val old = checkNotNull(host.begin())
        val peer = Any()
        assertTrue(host.attach(old, "phone", peer) {})
        assertEquals(listOf(peer), host.invalidate())
        assertFalse(host.isCurrent("phone", peer))
        assertFalse(host.attach(old, "late", Any()) { error("Old accepts cannot write") })
        assertTrue(host.entries().isEmpty())
    }

    @Test fun stoppedEpochCannotAttachOrDrainNewListenerAtSameAddress() {
        val host = HostEpoch<Any>()
        val old = checkNotNull(host.begin())
        host.invalidate(old)
        val active = checkNotNull(host.begin())
        val next = Any()
        assertTrue(host.attach(active, "phone", next) {})
        assertNull(host.invalidate(old))
        assertFalse(host.attach(old, "phone", Any()) { error("Old peer cannot replace new peer") })
        assertSame(next, host.current("phone"))
    }

    @Test fun queuedCallbackAndCleanupFromReplacedPeerCannotAffectReplacement() {
        val host = HostEpoch<Any>()
        val epoch = checkNotNull(host.begin())
        val previous = Any()
        val replacement = Any()
        assertTrue(host.attach(epoch, "phone", previous) { assertNull(it) })
        assertTrue(host.attach(epoch, "phone", replacement) { assertSame(previous, it) })
        assertFalse(host.isCurrent("phone", previous))
        assertFalse(host.detach("phone", previous))
        assertTrue(host.isCurrent("phone", replacement))
    }
    @Test fun capturedConsentIsNotReusableForAReplacementOrChangedRequest() {
        val previous = BtHost.Peer("phone")
        val replacement = BtHost.Peer("phone")
        val roster = DeviceRoster()
        fun receive(ageBand: String): JoinRequest {
            roster.onHello("phone", ClientMsg.Hello("Test phone", ageBand))
            return roster.pendingRequests().single()
        }
        val request = receive("EXPLORER")
        val shown = PendingDeviceUi(request, previous)
        assertTrue(shown.matches(request, previous))
        assertFalse(shown.matches(request, replacement))
        assertTrue(shown.matches(receive("EXPLORER"), previous))
        assertFalse(shown.matches(receive("MINI"), previous))
        assertFalse(shown.matches(request, null))
        assertFalse(shown.matches(null, previous))
    }
}

