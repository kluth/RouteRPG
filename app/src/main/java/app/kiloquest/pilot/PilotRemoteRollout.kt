package app.kiloquest.pilot

/**
 * In-memory rollout fence for the optional, separately consented pilot. Never use as an
 * authentication check, a consent store, or a switch for core/offline functionality.
 *
 * The future adapter must attest a successful network response for this exact refresh;
 * cached/default/activated SDK values alone are not evidence of such a response.
 */
internal class PilotRemoteRollout(
    private val currentBuild: Int,
    allowedPilotBuilds: Set<Int>,
    private val nowElapsedMs: () -> Long,
) {
    private val allowedBuilds = allowedPilotBuilds.toSet()
    private var pending: Refresh? = null
    private var enabled: Lease? = null

    data class LocalAccess(val isAdult: Boolean, val consentEpoch: Long?)
    enum class RemoteValue { VERIFIED_NETWORK_ON, OFF_OR_UNVERIFIED }

    class Refresh internal constructor(internal val startedAtMs: Long, internal val consentEpoch: Long)
    private data class Lease(val refresh: Refresh, var lastObservedMs: Long)

    @Synchronized
    fun begin(local: LocalAccess): Refresh? {
        // A refresh in flight or an ineligible user cannot retain an earlier ON result.
        enabled = null
        pending = null
        val epoch = allowedEpoch(local) ?: return null
        val now = nowElapsedMs()
        if (now < 0L) return null
        return Refresh(now, epoch).also { pending = it }
    }

    @Synchronized
    fun complete(refresh: Refresh, value: RemoteValue, local: LocalAccess) {
        if (pending !== refresh) return
        pending = null
        val now = nowElapsedMs()
        if (value == RemoteValue.VERIFIED_NETWORK_ON &&
            allowedEpoch(local) == refresh.consentEpoch && isFresh(refresh, now)
        ) {
            enabled = Lease(refresh, now)
        }
    }

    @Synchronized
    fun allowsExperiment(local: LocalAccess): Boolean {
        val lease = enabled ?: return false
        val now = nowElapsedMs()
        if (allowedEpoch(local) != lease.refresh.consentEpoch ||
            now < lease.lastObservedMs || !isFresh(lease.refresh, now)
        ) {
            enabled = null
            return false
        }
        lease.lastObservedMs = now
        return true
    }

    @Synchronized
    fun invalidate() {
        pending = null
        enabled = null
    }

    private fun allowedEpoch(local: LocalAccess): Long? =
        local.consentEpoch?.takeIf { it > 0L && local.isAdult && currentBuild > 0 && currentBuild in allowedBuilds }

    private fun isFresh(refresh: Refresh, now: Long) =
        now >= refresh.startedAtMs && now - refresh.startedAtMs < MAX_AGE_MS

    companion object {
        const val MAX_AGE_MS = 5 * 60 * 1000L
    }
}
