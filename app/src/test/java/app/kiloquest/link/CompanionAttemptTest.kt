package app.kiloquest.link

import org.junit.Assert.*
import org.junit.Test

class CompanionAttemptTest {
    private val a = CompanionPeer("00:11:22:33:44:55", 10)
    private val b = CompanionPeer("AA:BB:CC:DD:EE:FF", 20)

    @Test fun exactLiveAssociationIsConsumedOnce() {
        val gate = CompanionAttempt { 42L }
        val token = gate.begin()!!
        assertNull(gate.begin())
        assertNull(gate.finish(token, true, a) { error("chooser was never launched") })
        assertTrue(gate.issueChooser(token))
        assertFalse(gate.issueChooser(token))
        gate.recordCreated(token, a)
        assertEquals(a.address, gate.finish(token, true, a) { listOf(a, b) })
        assertNull(gate.finish(token, true, a) { error("one-shot") })
    }

    @Test fun rejectsCanceledUnknownRevokedAndContradictoryResults() {
        fun execute(result: CompanionPeer?, live: List<CompanionPeer>, created: CompanionPeer? = null) : String? {
            val gate = CompanionAttempt { 42L }
            val token = gate.begin()!!
            assertTrue(gate.issueChooser(token))
            created?.let { gate.recordCreated(token, it) }
            return gate.finish(token, true, result) { live }
        }
        assertNull(execute(null, listOf(a), a))
        assertNull(execute(a, emptyList()))
        assertNull(execute(a, listOf(a.copy(associationId = 99))))
        assertNull(execute(a, listOf(a, b), b))
        val gate = CompanionAttempt { 42L }
        val token = gate.begin()!!
        assertTrue(gate.issueChooser(token))
        assertNull(gate.finish(token, false, a) { error("cancellation must not query") })
    }

    @Test fun oldCallbackAndResultCannotSelectOrCancelReplacement() {
        var next = 0L
        val gate = CompanionAttempt { ++next }
        val lapsed = gate.begin()!!
        assertTrue(gate.issueChooser(lapsed))
        assertTrue(gate.cancel(lapsed))
        val active = gate.begin()!!
        assertFalse(gate.issueChooser(lapsed))
        assertFalse(gate.cancel(lapsed))
        assertTrue(gate.issueChooser(active))
        gate.recordCreated(lapsed, b)
        assertNull(gate.finish(lapsed, true, b) { error("ignore stale") })
        assertEquals(a.address, gate.finish(active, true, a) { listOf(a, b) })
    }

    @Test fun legacyAddressMustAlsoExistInAppAssociations() {
        val gate = CompanionAttempt { 9L }
        val token = gate.begin()!!
        assertTrue(gate.issueChooser(token))
        val legacy = a.copy(associationId = null)
        assertEquals(a.address, gate.finish(token, true, legacy) { listOf(a, b) })
    }

    @Test fun normalizesWithoutAcceptingRedactedMalformedOrBroadcastAddresses() {
        assertEquals(b.address, companionMac("aa:bb:cc:dd:ee:ff"))
        for (invalid in listOf(null, "02:00:00:00:00:00", "00:00:00:00:00:00", "ff:ff:ff:ff:ff:ff", "aa-bb-cc-dd-ee-ff", " AA:BB:CC:DD:EE:FF", "GG:BB:CC:DD:EE:FF")) {
            assertNull(companionMac(invalid))
        }
    }

    @Test fun addressOnlyResultMustMatchKnownCallbackAssociationId() {
        fun finishWith(live: CompanionPeer): String? {
            val gate = CompanionAttempt { 91L }
            val token = requireNotNull(gate.begin())
            assertTrue(gate.issueChooser(token))
            gate.recordCreated(token, a)
            return gate.finish(token, true, a.copy(associationId = null)) { listOf(live) }
        }
        assertNull(finishWith(a.copy(associationId = 99)))
        assertNull(finishWith(a.copy(associationId = null)))
        assertEquals(a.address, finishWith(a))
    }
}
