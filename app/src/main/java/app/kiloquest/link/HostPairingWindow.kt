package app.kiloquest.link

/** New guests require an explicit, time-limited system discoverability grant. */
internal class HostPairingWindow(private val monotonicMillis: () -> Long) {
    private var closesAt = 0L

    fun grant(seconds: Int) {
        if (seconds > 0) closesAt = monotonicMillis() + seconds.coerceAtMost(300) * 1_000L
    }

    fun clear() { closesAt = 0 }

    fun permitsNewGuest(): Boolean = monotonicMillis() < closesAt
}

/** Do not send live data until this particular socket got its role welcome. */
internal fun maySendToUnwelcomedGuest(message: HostMsg): Boolean =
    message is HostMsg.Welcome || message is HostMsg.Denied || message == HostMsg.Bye

/** A new socket may introduce itself but cannot use any of the paired-device capabilities yet. */
internal fun mayReceiveFromUnwelcomedGuest(message: ClientMsg): Boolean = message is ClientMsg.Hello
