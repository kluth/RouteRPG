package app.kiloquest.link

/**
 * One instance per connected v1 socket. Caller still checks live socket identity, association,
 * permission, approved role and offline status at actual write. This class contains no IO.
 */
internal class ChildAgeDisclosureGate {
    internal class Ticket
    private enum class Phase { WAITING, CHILD, RESERVED, SPENT, CLOSED }
    private var phase = Phase.WAITING
    private var player: Int = -1
    private var ticket: Ticket? = null

    /** Call only with a decoded Welcome and the result of the local offline transition. */
    @Synchronized
    fun welcome(version: Int, role: Role, player: Int, offlineConfirmed: Boolean) {
        if (phase == Phase.CLOSED) return
        val validChild = version == PROTOCOL_VERSION && role == Role.KID &&
            player in 0..3 && offlineConfirmed
        if (phase != Phase.WAITING) {
            // An identical duplicate is harmless but must never re-arm an attempted disclosure.
            if (!validChild || player != this.player) invalidate()
            return
        }
        if (!validChild) {
            invalidate()
            return
        }
        this.player = player
        phase = Phase.CHILD
    }

    /** The matching first snapshot is the old host's ordering barrier. */
    @Synchronized
    fun snapshot(yourPlayer: Int): Ticket? {
        if (phase != Phase.CHILD || player != yourPlayer) return null
        return Ticket().also {
            ticket = it
            phase = Phase.RESERVED
        }
    }

    /** Claim once even on a failed live check: there is no timed fallback or retry. */
    @Synchronized
    fun claim(candidate: Ticket, currentlyAuthorized: Boolean): Boolean {
        if (phase != Phase.RESERVED || ticket !== candidate) return false
        ticket = null
        phase = Phase.SPENT
        return currentlyAuthorized
    }

    /** Denial, disconnection, revocation or conflicting welcome closes this socket's gate. */
    @Synchronized
    fun invalidate() {
        ticket = null
        phase = Phase.CLOSED
    }
}
