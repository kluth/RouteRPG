package app.kiloquest.link

import java.util.Locale
import java.util.UUID

/** An association is permission to attempt the existing secure RFCOMM connection, not a connection. */
internal data class CompanionPeer(val address: String, val associationId: Int? = null)

internal fun companionMac(raw: String?): String? =
    raw?.uppercase(Locale.ROOT)?.takeIf {
        it.matches(Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}")) &&
            it != "00:00:00:00:00:00" && it != "02:00:00:00:00:00" &&
            it != "FF:FF:FF:FF:FF:FF"
    }

/** Main thread only. Matching attempt IDs are kept by the UI that launched the chooser. */
internal class CompanionAttempt(private val newId: () -> Long = { UUID.randomUUID().mostSignificantBits }) {
    private data class Active(val token: Long, var chooserIssued: Boolean = false, var created: CompanionPeer? = null)
    private var active: Active? = null

    fun begin(): Long? {
        if (active != null) return null
        return newId().also { active = Active(it) }
    }

    fun issueChooser(token: Long): Boolean {
        val current = active ?: return false
        if (current.token != token || current.chooserIssued) return false
        current.chooserIssued = true
        return true
    }

    fun recordCreated(token: Long, peer: CompanionPeer) {
        val current = active ?: return
        if (current.token == token && current.chooserIssued) current.created = peer
    }

    fun cancel(token: Long? = null): Boolean {
        if (active == null || (token != null && active?.token != token)) return false
        active = null
        return true
    }

    fun canFinish(token: Long): Boolean = active?.let { it.token == token && it.chooserIssued } == true

    fun finish(token: Long, approved: Boolean, result: CompanionPeer?, readLive: () -> List<CompanionPeer>): String? {
        val current = active ?: return null
        if (!canFinish(token)) return null
        active = null
        if (!approved) return null
        val candidate = result ?: return null
        // Newer Android versions may deliver the callback before the Activity result.
        // If both identify a device, neither may contradict the other.
        if (current.created?.let {
                it.address != candidate.address ||
                    (it.associationId != null && candidate.associationId != null && it.associationId != candidate.associationId)
            } == true) return null
        val expectedAssociationId = candidate.associationId ?: current.created?.associationId
        return candidate.address.takeIf { address ->
            readLive().any { it.address == address &&
                (expectedAssociationId == null || expectedAssociationId == it.associationId) }
        }
    }
}
