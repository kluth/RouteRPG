package app.kiloquest.link

enum class PauseDelivery { IDLE, WAITING, RECEIVED, UNCONFIRMED, UNAVAILABLE }

/** Monotonic, expiring receipt on the original connection only; never retry implicitly. */
class PauseAttempt<P : Any>(val peer: P, val id: String, startedAt: Long) {
    private val expires = startedAt + TIMEOUT_MS

    fun receipt(from: P, message: HostMsg.PauseReceipt, now: Long): PauseDelivery? =
        if (from !== peer || message.id != id) null
        else if (now >= expires) PauseDelivery.UNCONFIRMED
        else if (message.received) PauseDelivery.RECEIVED else PauseDelivery.UNAVAILABLE

    fun isPending(now: Long) = now < expires

    companion object { const val TIMEOUT_MS = 10_000L }
}

/** A volatile trip inbox. An ACK means the receiving process recorded the wish, not that anyone accepts or saw it. */
class PauseInbox<P : Any> {
    private val receivedIds = java.util.IdentityHashMap<P, String>()

    fun receive(peer: P, welcomed: P?, role: Role?, tripActive: Boolean, msg: ClientMsg.PauseWish): HostMsg.PauseReceipt? {
        // The adapter derives role and welcomed peer from the receiver's current authenticated connection, not the frame.
        if (peer !== welcomed || role != Role.COPILOT) return null
        if (msg.id.length != 36 || !idFormat.matches(msg.id)) return null
        if (!tripActive) return HostMsg.PauseReceipt(msg.id, false)
        receivedIds[peer] = msg.id
        return HostMsg.PauseReceipt(msg.id, true)
    }

    val count get() = receivedIds.size
    fun forget(peer: P) { receivedIds.remove(peer) }
    fun forgetWhere(matches: (P) -> Boolean) { receivedIds.keys.removeAll(matches) }
    fun clear() { receivedIds.clear() }

    private companion object {
        val idFormat = Regex("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")
    }
}
