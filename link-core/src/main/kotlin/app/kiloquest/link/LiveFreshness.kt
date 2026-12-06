package app.kiloquest.link

/**
 * Wann gelten Fahrtdaten auf einem gekoppelten Geraet nicht mehr als aktuell (Issue #5)? Reine Logik, Zeiten monoton (z. B. elapsedRealtime).
 * Nur waehrend einer Navigation: Steht das Hauptgeraet ohne Fahrt, sendet es zu Recht lange nichts.
 */
object LiveFreshness {
    const val MAX_AGE_MS = 15_000L

    /** [lastLiveAtMs] = Zeit der letzten Live-Meldung (<= 0: noch keine), [nowMs] jetzt. */
    fun isStale(lastLiveAtMs: Long, nowMs: Long, navigating: Boolean, maxAgeMs: Long = MAX_AGE_MS): Boolean {
        if (!navigating) return false
        if (lastLiveAtMs <= 0) return true
        return nowMs - lastLiveAtMs > maxAgeMs
    }
}
