package app.kiloquest

import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.IncidentType
import app.kiloquest.nav.Route
import app.kiloquest.nav.RouteIncident
import app.kiloquest.nav.TrafficIncident
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

/** Existing tests now acquire the production-issued acceptance context, rather than fabricating one. */
internal fun publishSyntheticReroute(
    nav: NavController,
    state: MutableStateFlow<UiState>,
    id: String,
    alternate: Route,
): RerouteProposal {
    val old = state.value
    val route = checkNotNull(old.route)
    val length = route.line.lengthMeters
    val g = old.guidance ?: GuidanceState(100.0, 0.0, false, 0, 0.0, length - 100, false)
    val along = (g.alongMeters + 400.0).coerceAtMost(length - 100.0)
    val raw = TrafficIncident(id, IncidentType.CLOSURE, "synthetic", id, "", null, true,
        listOf(route.line.points.first()), false)
    val ri = RouteIncident(raw, along, 50.0, along - g.alongMeters)
    state.value = old.copy(
        position = old.position ?: route.line.points.first(),
        destination = old.destination ?: Place("synthetic goal", route.line.points.last()),
        guidance = g,
        incidents = old.incidents.filterNot { it.incident.id == id } + ri,
        settings = old.settings.copy(detourSuggestions = true, naviVoice = false, weatherHints = false),
    )
    runBlocking { nav.considerReroute(ri) { _, _, _ -> alternate to emptyList() } }
    return checkNotNull(state.value.proposal).also {
        check(it.route === alternate)
        check(it.source != null)
    }
}
