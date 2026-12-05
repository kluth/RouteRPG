package app.kiloquest

import org.junit.Assert.*
import org.junit.Test

class OnlineRequestsTest {
    @Test fun deniedBeforeTransportStarts() {
        val requests = OnlineRequests { false }
        assertFalse(requests.register {})
    }

    @Test fun revokingCancelsAllActiveButNotCompletedRequests() {
        var online = true
        var cancellations = 0
        val requests = OnlineRequests { online }
        val completed = { cancellations += 100 }
        val active = { cancellations += 1 }
        assertTrue(requests.register(completed))
        assertTrue(requests.register(active))
        assertTrue(requests.finish(completed))
        online = false
        requests.revoke()
        requests.revoke()
        assertEquals(1, cancellations)
        assertFalse(requests.finish(active))
    }

    @Test fun anOldRequestCannotFinishWhenAccessReturns() {
        var online = true
        val requests = OnlineRequests { online }
        val previous = {}
        assertTrue(requests.register(previous))
        online = false
        requests.revoke()
        online = true
        assertFalse(requests.finish(previous))
        val next = { Unit }
        assertTrue(requests.register(next))
        assertTrue(requests.finish(next))
    }
}
