package app.kiloquest.nav

data class GuidanceState(
    val alongMeters: Double,
    val offRouteMeters: Double,
    val isOffRoute: Boolean,
    val nextManeuverIndex: Int,
    val metersToNextManeuver: Double,
    val remainingMeters: Double,
    val arrived: Boolean,
)

private const val NEAR_BEHIND_M = 300.0
private const val NEAR_AHEAD_M = 400.0
private const val JUMP_MARGIN_M = 15.0
private const val AMBIGUITY_M = 120.0
private const val JUMP_CONSISTENCY_M = 250.0
private const val JUMP_CONFIRM_FIXES = 3
private const val ANY_CHECK_EVERY = 5

/** Verfolgt den Fortschritt auf einer Route anhand von GPS-Positionen. */
class GuidanceEngine(
    private val route: Route,
    private val offRouteThresholdMeters: Double = 50.0,
    private val arrivalThresholdMeters: Double = 30.0,
) {
    private var lastSegment = 0
    private var progress = 0.0

    // Vorwaertssprung auf einen weit entfernten Streckenabschnitt wird erst nach mehreren zusammenpassenden Fixes uebernommen
    private var pendingAlong = -1.0
    private var pendingCount = 0
    private var fixCounter = 0

    /** Segmentindex, in dem die kumulierte Strecke [along] liegt. */
    private fun segmentAt(along: Double): Int {
        val c = route.line.cumulative
        var lo = 0
        var hi = c.size - 2
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (c[mid] <= along) lo = mid else hi = mid - 1
        }
        return lo
    }

    fun update(position: LatLon): GuidanceState {
        // Nahbereich: kurz hinter bis wenige hundert Meter vor dem bisherigen Fortschritt
        val from = segmentAt((progress - NEAR_BEHIND_M).coerceAtLeast(0.0))
        val to = segmentAt(progress + NEAR_AHEAD_M)
        val near = route.line.project(position, from, window = (to - from).coerceAtLeast(1))
        // Gesamtstrecke nur bei Bedarf (teuer): abseits der Spur, waehrend einer Bestaetigung und stichprobenartig
        val needAny = near.offsetMeters > offRouteThresholdMeters || pendingCount > 0 || fixCounter++ % ANY_CHECK_EVERY == 0
        val any = if (needAny) route.line.project(position) else null

        var proj = near
        var confirmedJump = false
        var heldJump = false
        if (any != null) {
            // Mehrdeutig: Die Position passt auch zu einem weit voraus liegenden Abschnitt (Hin-/Rueckfahrbahn, Schleife, Kreuz), und
            // dieser passt deutlich besser als der erwartete. Einen solchen Sprung nach vorn erst nach mehreren passenden Fixes uebernehmen.
            val ambiguous = any.offsetMeters <= offRouteThresholdMeters && any.alongMeters > progress + NEAR_AHEAD_M &&
                near.offsetMeters <= AMBIGUITY_M && any.offsetMeters + JUMP_MARGIN_M < near.offsetMeters
            if (ambiguous) {
                pendingCount = if (pendingAlong >= 0 && kotlin.math.abs(any.alongMeters - pendingAlong) <= JUMP_CONSISTENCY_M) pendingCount + 1 else 1
                pendingAlong = any.alongMeters
                if (pendingCount >= JUMP_CONFIRM_FIXES) { proj = any; confirmedJump = true } else heldJump = near.offsetMeters > offRouteThresholdMeters
            } else {
                pendingCount = 0; pendingAlong = -1.0
                // Weit weg vom erwarteten Abschnitt (z. B. nach Funkloch/Tunnel oder Abkuerzung): die naechste Stelle der Route gilt
                if (any.offsetMeters < near.offsetMeters && near.offsetMeters > offRouteThresholdMeters) proj = any
            }
        }
        if (confirmedJump) { pendingCount = 0; pendingAlong = -1.0 }
        // Haelt ein Sprung-Kandidat nur zurueck, liegt das Fahrzeug trotzdem auf der Route (nur nicht dort, wo wir es vermuten): kein Abweichen melden
        val off = if (heldJump) false else proj.offsetMeters > offRouteThresholdMeters
        if (!off && !heldJump) {
            lastSegment = proj.segmentIndex
            // Fortschritt nie rueckwaerts (GPS-Rauschen)
            progress = maxOf(progress, proj.alongMeters)
        }
        val total = route.line.lengthMeters
        // Naechstes Manoever: erstes, dessen Position noch vor uns liegt (das letzte = Ankunft)
        val next = route.maneuvers.indexOfFirst { it.atMeters > progress + 1.0 }
            .let { if (it < 0) route.maneuvers.lastIndex else it }
        val toNext = (route.maneuvers.getOrNull(next)?.atMeters ?: total) - progress
        val remaining = total - progress
        val arrived = remaining <= arrivalThresholdMeters && !off
        return GuidanceState(
            alongMeters = progress,
            offRouteMeters = if (heldJump) (any?.offsetMeters ?: proj.offsetMeters) else proj.offsetMeters,
            isOffRoute = off,
            nextManeuverIndex = next,
            metersToNextManeuver = toNext.coerceAtLeast(0.0),
            remainingMeters = remaining.coerceAtLeast(0.0),
            arrived = arrived,
        )
    }
}

/** Entscheidet, wann welche Sprachansage faellig ist (je Manoever hoechstens zwei). */
class AnnouncementPlanner(
    private val route: Route,
    private val preDistanceMeters: Double = 500.0,
    private val nowDistanceMeters: Double = 60.0,
    /** Sprache fuer zusammengesetzte Ansagen ([nextSpoken]); null = immer der Text von Valhalla. */
    private val spokenLang: SpokenLang? = null,
) {
    private val spokenPre = HashSet<Int>()
    private val spokenNow = HashSet<Int>()

    fun next(state: GuidanceState): String? = nextSpoken(state, composed = false)?.text

    /** Wie [next], aber mit Slots fuer aufgenommene Teilclips, wenn die Ansage aus Bausteinen gebaut werden kann ([composed] und Sprache gesetzt). */
    fun nextSpoken(state: GuidanceState, composed: Boolean = true): Spoken? {
        if (state.isOffRoute || state.arrived) return null
        val i = state.nextManeuverIndex
        val m = route.maneuvers.getOrNull(i) ?: return null
        val lang = if (composed) spokenLang else null
        if (state.metersToNextManeuver <= nowDistanceMeters && spokenNow.add(i)) {
            spokenPre.add(i)
            return lang?.let { SpokenPlan.now(m, it) } ?: m.instruction.ifBlank { null }?.let { Spoken(it) }
        }
        if (state.metersToNextManeuver <= preDistanceMeters && spokenPre.add(i)) {
            return lang?.let { SpokenPlan.pre(m, state.metersToNextManeuver, it) } ?: (m.verbalPre ?: m.instruction).ifBlank { null }?.let { Spoken(it) }
        }
        return null
    }
}
