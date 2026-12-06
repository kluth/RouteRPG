package app.kiloquest.link

import org.junit.Assert.*
import org.junit.Test

class ChildAgeDisclosureGateTest {
    private fun child(gate: ChildAgeDisclosureGate, player: Int = 0) =
        gate.welcome(PROTOCOL_VERSION, Role.KID, player, offlineConfirmed = true)

    @Test fun matchingSnapshotAfterOfflineChildWelcomeCanBeClaimedOnce() {
        val gate = ChildAgeDisclosureGate()
        assertNull(gate.snapshot(0))
        child(gate)
        assertNull(gate.snapshot(1))
        val ticket = requireNotNull(gate.snapshot(0))
        child(gate)
        assertNull(gate.snapshot(0))
        assertTrue(gate.claim(ticket, currentlyAuthorized = true))
        child(gate)
        assertFalse(gate.claim(ticket, currentlyAuthorized = true))
        assertNull(gate.snapshot(0))
    }

    @Test fun invalidWelcomeNeverAuthorizesDisclosure() {
        for ((version, role, player, offline) in listOf(
            Welcome(99, Role.KID, 0, true), Welcome(PROTOCOL_VERSION, Role.COPILOT, -1, true),
            Welcome(PROTOCOL_VERSION, Role.KID, 0, false), Welcome(PROTOCOL_VERSION, Role.KID, 4, true),
        )) {
            val gate = ChildAgeDisclosureGate()
            gate.welcome(version, role, player, offline)
            child(gate)
            assertNull(gate.snapshot(0))
        }
    }

    @Test fun revocationAndConflictingWelcomeInvalidateOutstandingTicket() {
        val revoked = ChildAgeDisclosureGate()
        child(revoked)
        val revokedTicket = requireNotNull(revoked.snapshot(0))
        revoked.invalidate()
        assertFalse(revoked.claim(revokedTicket, currentlyAuthorized = true))

        val conflict = ChildAgeDisclosureGate()
        child(conflict)
        val conflictTicket = requireNotNull(conflict.snapshot(0))
        child(conflict, player = 1)
        assertFalse(conflict.claim(conflictTicket, currentlyAuthorized = true))
        assertNull(conflict.snapshot(1))
    }

    @Test fun staleSocketTicketCannotConsumeNewSocketTicketAndFailedCheckCannotRetry() {
        val stale = ChildAgeDisclosureGate()
        child(stale)
        val staleTicket = requireNotNull(stale.snapshot(0))
        val fresh = ChildAgeDisclosureGate()
        child(fresh)
        val freshTicket = requireNotNull(fresh.snapshot(0))
        assertFalse(fresh.claim(staleTicket, currentlyAuthorized = true))
        assertFalse(fresh.claim(freshTicket, currentlyAuthorized = false))
        assertFalse(fresh.claim(freshTicket, currentlyAuthorized = true))
        assertNull(fresh.snapshot(0))
    }

    private data class Welcome(val version: Int, val role: Role, val player: Int, val offline: Boolean)
}
