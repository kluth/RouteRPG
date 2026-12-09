package app.kiloquest.car

/**
 * Never promote an existing restricted car session. This integration has no authoritative
 * parked signal, so online access enabled on the phone takes effect in a new host session.
 * The live check also rejects host callbacks in the interval before the observer runs.
 * Access is used on the Car App Library main thread.
 */
internal class CarSessionAccess(private val allowsNetwork: () -> Boolean) {
    private enum class State { NEW, ONLINE, RESTRICTED }
    private var state = State.NEW

    val isOnline: Boolean get() = state == State.ONLINE && allowsNetwork()

    fun begin() {
        if (state == State.NEW) state = if (allowsNetwork()) State.ONLINE else State.RESTRICTED
    }

    fun revoke(): Boolean {
        val wasOnline = state == State.ONLINE
        state = State.RESTRICTED
        return wasOnline
    }
}
