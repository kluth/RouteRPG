package app.kiloquest.pilot

import app.kiloquest.pilot.PilotRemoteRollout.LocalAccess
import app.kiloquest.pilot.PilotRemoteRollout.RemoteValue
import org.junit.Assert.*
import org.junit.Test

class PilotRemoteRolloutTest {
    private var now = 100L
    private val adult = LocalAccess(true, 1)
    private val renewed = LocalAccess(true, 2)
    private val child = LocalAccess(false, 1)
    private val revoked = LocalAccess(true, null)
    private fun gate(build: Int = 17, allowed: Set<Int> = setOf(17)) =
        PilotRemoteRollout(build, allowed) { now }

    private fun turnOn(gate: PilotRemoteRollout, access: LocalAccess = adult) {
        gate.complete(checkNotNull(gate.begin(access)), RemoteValue.VERIFIED_NETWORK_ON, access)
    }

    @Test fun startupAndRestartDoNotTrustStoredOnOrPersistedConsent() {
        val previous = gate()
        turnOn(previous)
        assertTrue(previous.allowsExperiment(adult))
        assertFalse(gate().allowsExperiment(adult))
    }

    @Test fun refreshInFlightClosesPreviousLeaseAndUnverifiedResultDoesNotOpenIt() {
        val gate = gate()
        turnOn(gate)
        val refresh = checkNotNull(gate.begin(adult))
        assertFalse(gate.allowsExperiment(adult))
        gate.complete(refresh, RemoteValue.OFF_OR_UNVERIFIED, adult)
        assertFalse(gate.allowsExperiment(adult))
    }

    @Test fun eligibleFreshNetworkResultAllowsOnlyUntilExactExpiry() {
        val gate = gate()
        turnOn(gate)
        now += PilotRemoteRollout.MAX_AGE_MS - 1
        assertTrue(gate.allowsExperiment(adult))
        ++now
        assertFalse(gate.allowsExperiment(adult))
        --now
        assertFalse(gate.allowsExperiment(adult))
    }

    @Test fun consentAndRoleAreRecheckedAndDenialDestroysTheOnLease() {
        for (ineligible in listOf(revoked, child, renewed, LocalAccess(true, 0))) {
            val gate = gate()
            turnOn(gate)
            assertFalse(gate.allowsExperiment(ineligible))
            assertFalse(gate.allowsExperiment(adult))
        }
    }

    @Test fun unknownBuildCannotStartAndAllowlistIsSnapshot() {
        val allowed = mutableSetOf(17)
        val gate = gate(build = 18, allowed = allowed)
        allowed += 18
        assertNull(gate.begin(adult))
        assertNull(gate().begin(child))
        assertNull(gate().begin(revoked))
        assertNull(gate(build = 0, allowed = setOf(0)).begin(adult))
    }

    @Test fun olderOnResultCannotOverrideLaterDenialAndResultIsSingleUse() {
        val gate = gate()
        val older = checkNotNull(gate.begin(adult))
        val newer = checkNotNull(gate.begin(adult))
        gate.complete(newer, RemoteValue.OFF_OR_UNVERIFIED, adult)
        gate.complete(older, RemoteValue.VERIFIED_NETWORK_ON, adult)
        gate.complete(newer, RemoteValue.VERIFIED_NETWORK_ON, adult)
        assertFalse(gate.allowsExperiment(adult))
    }

    @Test fun tooSlowResponsesAndConsentChangedDuringRefreshFailClosed() {
        val gate = gate()
        val first = checkNotNull(gate.begin(adult))
        now += PilotRemoteRollout.MAX_AGE_MS
        gate.complete(first, RemoteValue.VERIFIED_NETWORK_ON, adult)
        assertFalse(gate.allowsExperiment(adult))
        val second = checkNotNull(gate.begin(adult))
        gate.complete(second, RemoteValue.VERIFIED_NETWORK_ON, renewed)
        assertFalse(gate.allowsExperiment(renewed))
    }

    @Test fun rollbackCannotRestoreLeaseAndExplicitInvalidationCancelsPendingResult() {
        val gate = gate()
        turnOn(gate)
        now = 200
        assertTrue(gate.allowsExperiment(adult))
        now = 199
        assertFalse(gate.allowsExperiment(adult))
        now = 200
        assertFalse(gate.allowsExperiment(adult))
        val refresh = checkNotNull(gate.begin(adult))
        gate.invalidate()
        gate.complete(refresh, RemoteValue.VERIFIED_NETWORK_ON, adult)
        assertFalse(gate.allowsExperiment(adult))
    }

    @Test fun refreshFromAnotherProcessInstanceCannotReopenLocalGate() {
        val gate = gate()
        val foreign = checkNotNull(gate().begin(adult))
        val own = checkNotNull(gate.begin(adult))
        gate.complete(foreign, RemoteValue.VERIFIED_NETWORK_ON, adult)
        assertFalse(gate.allowsExperiment(adult))
        gate.complete(own, RemoteValue.VERIFIED_NETWORK_ON, adult)
        assertTrue(gate.allowsExperiment(adult))
    }
}
