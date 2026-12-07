package app.kiloquest.nav

import org.junit.Assert.*
import org.junit.Test

/**
 * QA-only policy model, not wired to either renderer or the Android scheduler.
 * Time is the Android boot's elapsed realtime in nanoseconds.
 */
class LaneExpiryPolicyTest {
    private val second = 1_000_000_000L

    @Test fun expiryWithoutAnotherFixRemovesOnlyOptionalLanePublication() {
        val gate = LeaseModel(5 * second)
        val lane = Lane("A")
        val owner = gate.publishAcceptedFix(lane, 100 * second, 103 * second)!!
        assertSame(lane, gate.visibleAt(105 * second - 1))
        assertEquals(LeaseModel.Wakeup.RecheckAfter(1), gate.onWake(owner, 105 * second - 1))
        // Scheduler may be blocked; a fresh draw must still fail closed at the deadline.
        assertNull(gate.visibleAt(105 * second))
        assertEquals(LeaseModel.Wakeup.Cleared, gate.onWake(owner, 107 * second))
        assertEquals(LeaseModel.Wakeup.Ignored, gate.onWake(owner, 108 * second))
        // This is an optional presentation policy; no maneuver, route, or audio mutation exists.
    }

    @Test fun oldCallbackCannotClearRenewedOrReplacementLane() {
        val gate = LeaseModel(5 * second)
        val a = Lane("A")
        val first = gate.publishAcceptedFix(a, 100 * second, 100 * second)!!
        val refreshed = gate.publishAcceptedFix(a, 104 * second, 104 * second)!!
        assertNotSame(first, refreshed)
        assertEquals(LeaseModel.Wakeup.Ignored, gate.onWake(first, 105 * second))
        assertSame(a, gate.visibleAt(105 * second))
        gate.invalidate()
        assertNull(gate.visibleAt(106 * second))
        val b = Lane("B")
        val replacement = gate.publishAcceptedFix(b, 106 * second, 106 * second)!!
        assertEquals(LeaseModel.Wakeup.Ignored, gate.onWake(refreshed, 109 * second))
        assertSame(b, gate.visibleAt(109 * second))
        assertEquals(LeaseModel.Wakeup.Cleared, gate.onWake(replacement, 111 * second))
    }

    @Test fun invalidObservationsDoNotExtendLeaseAndUnavailableLaneClearsIt() {
        val gate = LeaseModel(5 * second)
        val a = Lane("A")
        val first = gate.publishAcceptedFix(a, 100 * second, 100 * second)!!
        assertNull(gate.publishAcceptedFix(a, 0, 101 * second))
        assertNull(gate.publishAcceptedFix(a, 101 * second + 1, 101 * second))
        assertNull(gate.publishAcceptedFix(a, 100 * second, 101 * second))
        assertNull(gate.publishAcceptedFix(a, 99 * second, 101 * second))
        assertSame(a, gate.visibleAt(101 * second))
        assertNull(gate.visibleAt(Long.MAX_VALUE))
        assertEquals(LeaseModel.Wakeup.Cleared, gate.onWake(first, 105 * second))
        // A newly accepted observation with no usable lane (off-route, toggle, etc).
        val next = gate.publishAcceptedFix(a, 106 * second, 106 * second)!!
        assertNull(gate.publishAcceptedFix(null, 107 * second, 107 * second))
        assertNull(gate.visibleAt(107 * second))
        assertEquals(LeaseModel.Wakeup.Ignored, gate.onWake(next, 111 * second))
    }

    @Test fun tentativeFiveSecondBoundaryAndBootClockFailureFailClosed() {
        val gate = LeaseModel(5 * second)
        val a = Lane("A")
        assertNull(gate.publishAcceptedFix(a, 100 * second, 105 * second))
        val owner = gate.publishAcceptedFix(a, 100 * second + 1, 105 * second)!!
        assertSame(a, gate.visibleAt(105 * second))
        assertNull(gate.visibleAt(100 * second))
        assertEquals(LeaseModel.Wakeup.Cleared, gate.onWake(owner, 100 * second))
        assertNull(gate.visibleAt(105 * second))
    }

    private data class Lane(val id: String)

    private class LeaseModel(private val maxAgeNanos: Long) {
        class Token
        sealed interface Wakeup {
            data object Ignored : Wakeup
            data object Cleared : Wakeup
            data class RecheckAfter(val remainingNanos: Long) : Wakeup
        }
        private data class Lease(val token: Token, val lane: Lane, val observedAt: Long)
        private var lease: Lease? = null
        private var lastAcceptedAt = 0L

        // The real controller has its own acceptance guard. No ordinary guidance is redefined here.
        fun publishAcceptedFix(lane: Lane?, observedAt: Long, now: Long): Token? {
            if (observedAt <= lastAcceptedAt || observedAt > now) return null
            val age = now - observedAt
            if (age > maxAgeNanos) return null
            lastAcceptedAt = observedAt
            lease = if (lane != null && age < maxAgeNanos) Lease(Token(), lane, observedAt) else null
            return lease?.token
        }

        // Explicit route replacement, stop, lost access or lane setting disabled.
        fun invalidate() { lease = null }

        fun visibleAt(now: Long): Lane? = lease?.takeIf {
            now >= it.observedAt && now - it.observedAt < maxAgeNanos
        }?.lane

        // Production would call this from the same main-thread owner that publishes a new token.
        fun onWake(token: Token, now: Long): Wakeup {
            val current = lease ?: return Wakeup.Ignored
            if (current.token !== token) return Wakeup.Ignored
            if (now >= current.observedAt) {
                val age = now - current.observedAt
                if (age < maxAgeNanos) return Wakeup.RecheckAfter(maxAgeNanos - age)
            }
            lease = null
            return Wakeup.Cleared
        }
    }
}
