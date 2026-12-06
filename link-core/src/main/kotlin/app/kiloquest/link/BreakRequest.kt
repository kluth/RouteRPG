package app.kiloquest.link

import kotlinx.serialization.Serializable

/** Antwort des Hauptgeraets auf eine Pausenanfrage. [ACCEPTED] heisst nur: genau diese Anfrage wurde angenommen. Kein Halt ist damit bestaetigt. */
@Serializable
enum class BreakStatus { ACCEPTED, BUSY, UNAVAILABLE }

enum class BreakPhase { IDLE, WAITING, DELIVERED, BUSY, UNAVAILABLE, TIMED_OUT }

/**
 * Zustand einer Pausenanfrage auf dem Beifahrer-Geraet (Issue #3). Reine Logik, Zeiten monoton.
 * - "Zugestellt" (DELIVERED) erst nach einer Antwort mit derselben Nummer; Antworten anderer Nummern oder nach der Zeitueberschreitung zaehlen nicht.
 * - Eine zweite Anfrage waehrend des Wartens wird nicht gesendet (kein stilles Ersetzen).
 * - Nach TIMED_OUT darf bewusst neu gesendet werden, dann mit neuer Nummer; es gibt keine automatische Wiederholung.
 */
data class BreakRequestState(val id: String? = null, val phase: BreakPhase = BreakPhase.IDLE, val sentAtMs: Long = 0) {
    val canSend: Boolean get() = phase != BreakPhase.WAITING

    /** Neue Anfrage; waehrend des Wartens bleibt der Zustand unveraendert (aufrufende Stelle sendet dann nichts). */
    fun send(newId: String, nowMs: Long): BreakRequestState =
        if (phase == BreakPhase.WAITING) this else BreakRequestState(newId, BreakPhase.WAITING, nowMs)

    fun reply(replyId: String, status: BreakStatus): BreakRequestState {
        if (phase != BreakPhase.WAITING || replyId != id) return this
        return copy(
            phase = when (status) {
                BreakStatus.ACCEPTED -> BreakPhase.DELIVERED
                BreakStatus.BUSY -> BreakPhase.BUSY
                BreakStatus.UNAVAILABLE -> BreakPhase.UNAVAILABLE
            },
        )
    }

    fun tick(nowMs: Long): BreakRequestState =
        if (phase == BreakPhase.WAITING && nowMs - sentAtMs >= TIMEOUT_MS) copy(phase = BreakPhase.TIMED_OUT) else this

    companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
