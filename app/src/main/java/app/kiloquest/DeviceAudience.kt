package app.kiloquest

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class DeviceAudience { UNKNOWN, CHILD, ADULT }

internal data class DeviceAccess(
    val audience: DeviceAudience = DeviceAudience.UNKNOWN,
    val onlineOptIn: Boolean = false,
) {
    val allowsNetwork: Boolean get() = audience == DeviceAudience.ADULT && onlineOptIn
}

/** Separate from game age bands, paired-device roles, and legacy network preferences. */
internal class DeviceAudienceStore(
    prefs: SharedPreferences,
    private val writeAccess: (DeviceAccess) -> Boolean = { access ->
        prefs.edit().putString("audience", access.audience.name)
            .putBoolean("online_opt_in", access.onlineOptIn).commit()
    },
) {
    private var persisted = DeviceAccess(
        DeviceAudience.entries.firstOrNull { it.name == prefs.getString("audience", null) } ?: DeviceAudience.UNKNOWN,
        prefs.getBoolean("online_opt_in", false),
    )
    private val current = MutableStateFlow(persisted)
    val state = current.asStateFlow()
    val allowsNetwork: Boolean get() = current.value.allowsNetwork

    @Synchronized fun choose(audience: DeviceAudience) {
        if (current.value.audience == DeviceAudience.CHILD) return
        persist(DeviceAccess(audience))
    }

    /** Do not acknowledge a child link until its restricted role is durable. */
    @Synchronized fun onChildLink(): Boolean = persist(DeviceAccess(DeviceAudience.CHILD))

    @Synchronized fun enableOnline() {
        if (current.value.audience == DeviceAudience.ADULT) persist(DeviceAccess(DeviceAudience.ADULT, true))
    }

    private fun persist(access: DeviceAccess): Boolean {
        // Restrict the running process first, even if persistence fails. A retry still needs
        // a real write; the in-memory state alone is not proof of durable child pairing.
        if (!access.allowsNetwork) current.value = access
        if (access != persisted && !runCatching { writeAccess(access) }.getOrDefault(false)) return false
        persisted = access
        current.value = access
        return true
    }
}

/**
 * A disabled device cannot register a transport; a role change invalidates every registered request.
 * Disconnects happen outside the monitor, since the connection implementation may block.
 */
internal class OnlineRequests(private val allowed: () -> Boolean) {
    private val lock = Any()
    private val live = mutableSetOf<() -> Unit>()

    fun register(cancel: () -> Unit): Boolean = synchronized(lock) {
        if (!allowed()) false else live.add(cancel)
    }

    fun finish(cancel: () -> Unit): Boolean = synchronized(lock) {
        live.remove(cancel) && allowed()
    }

    fun revoke() {
        val cancelled = synchronized(lock) { live.toList().also { live.clear() } }
        cancelled.forEach { runCatching { it() } }
    }
}

internal object AppNetwork {
    @Volatile private var enabled: () -> Boolean = { false }
    val allowed: Boolean get() = enabled()
    val requests = OnlineRequests { allowed }
    fun configure(isAllowed: () -> Boolean) { enabled = isAllowed }
}
