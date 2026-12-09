package app.kiloquest.link

/**
 * Lifetime of a Bluetooth listener and its accepted peers, independent of IO.
 *
 * The same monitor protects the active epoch and peer registration. Stop first makes
 * the epoch and its peers unreachable; the caller then closes the detached resources.
 */
internal class HostEpoch<T : Any> {
    class Token internal constructor()

    private var active: Token? = null
    private val peers = mutableMapOf<String, T>()

    @Synchronized fun begin(): Token? {
        if (active != null) return null
        return Token().also { active = it }
    }

    @Synchronized fun isActive(token: Token): Boolean = active === token
    @Synchronized fun isRunning(): Boolean = active != null

    /** Run only while this accept still belongs to the active listener. */
    @Synchronized fun attach(token: Token, address: String, peer: T, replace: (T?) -> Unit): Boolean {
        if (active !== token) return false
        replace(peers.put(address, peer))
        return true
    }

    @Synchronized fun current(address: String): T? = peers[address]
    @Synchronized fun isCurrent(address: String, peer: T): Boolean = peers[address] === peer
    @Synchronized fun entries(): Map<String, T> = peers.toMap()

    @Synchronized fun detach(address: String, peer: T): Boolean {
        if (peers[address] !== peer) return false
        peers.remove(address)
        return true
    }

    /** A terminated old listener must not drain a newer one. */
    @Synchronized fun invalidate(token: Token? = null): List<T>? {
        if (active == null || token != null && active !== token) return null
        active = null
        return peers.values.toList().also { peers.clear() }
    }
}
