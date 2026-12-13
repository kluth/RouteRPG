package app.kiloquest

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.kiloquest.ui.screenColumn
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.TripApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.annotation.StringRes
import app.kiloquest.nav.LodgingKind
import kotlinx.coroutines.launch

@StringRes
private fun lodgingKindLabel(k: LodgingKind): Int = when (k) {
    LodgingKind.HOTEL -> R.string.lodging_hotel
    LodgingKind.MOTEL -> R.string.lodging_motel
    LodgingKind.GUEST_HOUSE -> R.string.lodging_guest_house
    LodgingKind.APARTMENT -> R.string.lodging_apartment
    LodgingKind.HOSTEL -> R.string.lodging_hostel
    LodgingKind.CAMPING -> R.string.lodging_camping
}

@Composable
private fun distanceText(meters: Double): String =
    if (meters >= 1000) stringResource(R.string.unit_km, meters / 1000.0) else stringResource(R.string.unit_m, meters.toInt())

@Composable
private fun durationText(seconds: Double): String {
    val minutes = (seconds / 60).toInt()
    return if (minutes >= 60) stringResource(R.string.unit_h_min, minutes / 60, minutes % 60) else stringResource(R.string.unit_min, minutes)
}

/** Event-time audience check for print handoff; UI observes the same flow independently. */
private fun currentPaperBingoAudience(app: KiloQuestApp): DeviceAudience? = app.audience.state.value.audience

/**
 * Mehrtagesreise: Etappenziele setzen, Laenge/Dauer je Etappe sehen, Etappe starten.
 * Jede Etappe ist eine eigene Route mit eigenem Abenteuer (Punkte pro Tag).
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TripScreen(state: UiState, nav: NavController) {
    androidx.activity.compose.BackHandler(enabled = !state.navigating) {
        nav.showTrip(false)
        nav.clearResults()
    }
    var query by remember { mutableStateOf("") }
    var showCompleted by rememberSaveable { mutableStateOf(true) }
    val trip = state.trip
    val stageCount = trip?.stops?.size ?: 0
    val completedCount = (trip?.currentStage ?: 0).coerceIn(0, stageCount)
    val nextStageIndex = roadbookPlanningJumpIndex(
        stageCount, trip?.currentStage, state.navigating, state.speedKmh,
    )
    val stageRequester = remember(nextStageIndex) {
        nextStageIndex?.let { BringIntoViewRequester() }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.screenColumn().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val remainingRoute = trip?.legs?.takeIf { completedCount < stageCount && it.isNotEmpty() }
                ?.let { TripApi.totals(it) }
            TripPlanHeader(
                completed = completedCount,
                total = stageCount,
                stageRequester = stageRequester,
                remaining = remainingRoute?.let {
                    stringResource(R.string.trip_remaining, distanceText(it.lengthMeters), durationText(it.durationSeconds))
                },
            )

            TripOverviewCard(state, nav)
            (LocalContext.current.applicationContext as? KiloQuestApp)?.let { app ->
                val access by app.audience.state.collectAsState()
                PhonePaperBingoEntry(
                    audience = access.audience, state = state,
                    currentAudience = { currentPaperBingoAudience(app) }, currentState = { nav.state.value },
                )
            }

            if (stageCount == 0) {
                val colors = MaterialTheme.colorScheme
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = colors.surfaceVariant,
                    contentColor = colors.onSurfaceVariant,
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.roadbook_empty_title),
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(stringResource(R.string.roadbook_empty_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (completedCount > 0) {
                FilterChip(
                    selected = showCompleted,
                    onClick = { showCompleted = !showCompleted },
                    label = { Text(stringResource(R.string.trip_show_completed, completedCount)) },
                )
            }
            if (!showCompleted && stageCount > 0 && completedCount == stageCount) {
                Text(stringResource(R.string.trip_no_open_stages), style = MaterialTheme.typography.bodyMedium)
            }

            trip?.stops?.forEachIndexed { i, stop ->
                val stageStatus = when {
                    i < trip.currentStage -> RoadbookStageStatus.COMPLETED
                    i == trip.currentStage -> RoadbookStageStatus.NEXT
                    else -> RoadbookStageStatus.UPCOMING
                }
                val done = stageStatus == RoadbookStageStatus.COMPLETED
                if (done && !showCompleted) return@forEachIndexed
                val current = stageStatus == RoadbookStageStatus.NEXT
                // legs beginnen bei der aktuellen Etappe
                val leg = trip.legs.getOrNull(i - trip.currentStage)
                val colors = MaterialTheme.colorScheme
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = if (current) colors.secondaryContainer else colors.surfaceContainer,
                    contentColor = if (current) colors.onSecondaryContainer else colors.onSurface,
                    border = BorderStroke(1.dp, if (current) colors.secondary else colors.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoadbookStageHeading(
                            number = i + 1,
                            destination = stop.name,
                            status = stageStatus,
                            titleModifier = if (i == nextStageIndex && stageRequester != null) {
                                Modifier.bringIntoViewRequester(stageRequester)
                            } else Modifier,
                        )
                        when {
                            done -> {
                                val points = trip.stagePoints.getOrElse(i) { 0 }
                                Text(
                                    pluralStringResource(R.plurals.roadbook_stage_points, points, points),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            leg != null -> {
                                Text(stringResource(R.string.trip_stage_info, distanceText(leg.lengthMeters), durationText(leg.durationSeconds)))
                                if (TripApi.isLongStage(leg)) {
                                    Text(stringResource(R.string.trip_long_day), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                        if (!done) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (current) {
                                    Button(onClick = { nav.startStage(i) }) { Text(stringResource(R.string.trip_start_stage, i + 1)) }
                                }
                                OutlinedButton(onClick = { nav.removeTripStop(i) }) { Text(stringResource(R.string.trip_remove)) }
                                if (i < trip.stops.lastIndex) {
                                    OutlinedButton(onClick = { nav.findLodging(i) }) { Text(stringResource(R.string.lodging_find)) }
                                }
                            }
                        }
                    }
                }
            }

            RoadbookStageSearch(
                query = query,
                onQueryChange = { query = it },
                onSearch = { nav.search(query) },
                enabled = !state.busy,
            )
            state.results.forEach { place ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(place.name, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { nav.addTripStop(place); query = "" }) { Text(stringResource(R.string.stage_add)) }
                        TextButton(onClick = { nav.addBooked(place); query = "" }) { Text(stringResource(R.string.booked_add)) }
                        TextButton(onClick = { nav.addFavorite(place) }) { Text(stringResource(R.string.fav_save)) }
                    }
                }
            }
            state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }

            Text(stringResource(R.string.packs_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.packs_hint), style = MaterialTheme.typography.bodySmall)
            if (state.packs.isEmpty()) Text(stringResource(R.string.packs_empty), style = MaterialTheme.typography.bodyMedium)
            state.packs.forEach { p ->
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val displayName = state.packAliases[p.id] ?: p.name
                        val duplicate = state.packs.any {
                            it.id != p.id && (state.packAliases[it.id] ?: it.name) == displayName &&
                                it.destinationName == p.destinationName && it.createdDay == p.createdDay
                        }
                        Text(displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                        SavedPackProvenance(p, duplicate)
                        Text(
                            stringResource(R.string.packs_info, stringResource(R.string.unit_km, p.lengthMeters / 1000.0), p.mapMb, p.quests, p.toilets),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (!state.navigating) {
                            SavedPackReadiness(p, state.offlineMapRevision) { nav.checkSavedPack(it) }
                            SavedPackRename(p.id, displayName, nav::renameOfflinePack)
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(onClick = { nav.loadPack(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.packs_navigate))
                            }
                            TextButton(onClick = { nav.deletePack(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.packs_delete))
                            }
                        }
                    }
                }
            }
            Text(stringResource(R.string.booked_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.booked_hint), style = MaterialTheme.typography.bodySmall)
            if (state.booked.isEmpty()) Text(stringResource(R.string.booked_empty), style = MaterialTheme.typography.bodyMedium)
            state.booked.forEach { p ->
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, Modifier.weight(1f))
                        TextButton(onClick = { nav.removeBooked(p) }) { Text(stringResource(R.string.trip_remove)) }
                    }
                }
            }
            Text(stringResource(R.string.fav_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.fav_hint), style = MaterialTheme.typography.bodySmall)
            if (state.favorites.isEmpty()) Text(stringResource(R.string.fav_empty), style = MaterialTheme.typography.bodyMedium)
            state.favorites.forEach { p ->
                Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { nav.addTripStop(p) }) { Text(stringResource(R.string.stage_add)) }
                            TextButton(onClick = { nav.addBooked(p) }) { Text(stringResource(R.string.booked_add)) }
                            TextButton(onClick = { nav.removeFavorite(p) }) { Text(stringResource(R.string.fav_remove)) }
                        }
                    }
                }
            }
            state.tripNotes.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.route != null && state.destination != null && (trip == null || trip.stops.isEmpty())) {
                Text(stringResource(R.string.trip_split_hint), style = MaterialTheme.typography.bodyMedium)
                if (state.booked.isNotEmpty()) Text(stringResource(R.string.trip_split_booked_info, state.booked.size), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = nav::splitRouteIntoDays, modifier = Modifier.fillMaxWidth(), enabled = !state.busy) {
                    Text(stringResource(R.string.trip_split))
                }
            }
            if (trip != null) {
                OutlinedButton(onClick = nav::clearTrip, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.trip_clear)) }
            }
            OutlinedButton(onClick = nav::clearOfflineMaps, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.pkg_clear)) }
            OutlinedButton(onClick = { nav.showTrip(false); nav.clearResults() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.kids_back))
            }
        }
    }
    state.lodging?.let { ui ->
        AlertDialog(
            onDismissRequest = nav::closeLodging,
            title = { Text(stringResource(R.string.lodging_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        ui.loading -> Text(stringResource(R.string.lodging_loading))
                        ui.failed -> Text(stringResource(R.string.lodging_failed))
                        ui.options.isEmpty() -> Text(stringResource(R.string.lodging_none))
                    }
                    ui.options.forEach { o ->
                        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text(o.name, style = MaterialTheme.typography.titleSmall)
                                val kind = stringResource(lodgingKindLabel(o.kind))
                                Text(
                                    if (o.stars != null) kind + " · " + stringResource(R.string.lodging_stars, o.stars!!) else kind,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { nav.chooseLodging(o) }) { Text(stringResource(R.string.lodging_take)) }
                                    TextButton(onClick = { nav.addFavorite(app.kiloquest.Place(o.name, o.position)) }) { Text(stringResource(R.string.fav_save)) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = nav::closeLodging) { Text(stringResource(R.string.dlg_close_short)) } },
        )
    }
}

/** Decorative route motif, progress and remaining distance in a single planning landmark. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TripPlanHeader(
    completed: Int,
    total: Int,
    remaining: String?,
    stageRequester: BringIntoViewRequester?,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Box {
            Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
                val w = size.width
                val h = size.height
                val routeColor = colors.onPrimaryContainer.copy(alpha = 0.14f)
                val route = Path().apply {
                    moveTo(w * 0.68f, h)
                    cubicTo(w * 1.05f, h * 0.82f, w * 0.70f, h * 0.38f, w * 0.94f, h * 0.20f)
                }
                drawPath(
                    route, routeColor,
                    style = Stroke(width = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx()))),
                )
                drawCircle(routeColor, 7.dp.toPx(), Offset(w * 0.94f, h * 0.20f))
            }
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.trip_planner_eyebrow), style = MaterialTheme.typography.labelMedium)
                Text(
                    stringResource(R.string.trip_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (total == 0) {
                    Text(stringResource(R.string.trip_hint), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(stringResource(R.string.trip_completed_count, completed, total), style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(
                        progress = { completed.toFloat() / total },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {},
                        color = colors.onPrimaryContainer,
                        trackColor = colors.onPrimaryContainer.copy(alpha = 0.22f),
                    )
                    if (remaining != null) Text(remaining, style = MaterialTheme.typography.bodyMedium)
                    RoadbookNextStageButton(stageRequester)
                }
            }
        }
    }
}

/** A planning shortcut only; it never invokes route actions or changes trip state. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RoadbookNextStageButton(requester: BringIntoViewRequester?) {
    if (requester == null) return
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = { scope.launch { requester.bringIntoView() } }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.roadbook_jump_to_next_stage))
    }
}

// Keep the input and action independently usable at a large system font or on a compact window.
@Composable
internal fun RoadbookStageSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    enabled: Boolean,
) {
    val fontScale = LocalDensity.current.fontScale
    val label = stringResource(R.string.roadbook_search_label)
    val field: @Composable (Modifier) -> Unit = { modifier ->
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text(label) },
            singleLine = true,
            modifier = modifier,
        )
    }
    val action: @Composable (Modifier) -> Unit = { modifier ->
        Button(onClick = onSearch, modifier = modifier, enabled = enabled) {
            Text(stringResource(R.string.search_action))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 320.dp || fontScale >= 1.3f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field(Modifier.fillMaxWidth())
                action(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                field(Modifier.weight(1f))
                action(Modifier)
            }
        }
    }
}

internal enum class RoadbookStageStatus(@StringRes val label: Int) {
    COMPLETED(R.string.roadbook_stage_completed),
    NEXT(R.string.trip_current_stage),
    UPCOMING(R.string.roadbook_stage_upcoming),
}

@Composable
internal fun RoadbookStageHeading(
    number: Int,
    destination: String,
    status: RoadbookStageStatus,
    titleModifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (badgeColor, badgeContent) = when (status) {
        RoadbookStageStatus.COMPLETED -> colors.tertiaryContainer to colors.onTertiaryContainer
        RoadbookStageStatus.NEXT -> colors.secondary to colors.onSecondary
        RoadbookStageStatus.UPCOMING -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        StageMarker(number, status == RoadbookStageStatus.NEXT)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.trip_stage, number, destination),
                style = MaterialTheme.typography.titleMedium,
                modifier = titleModifier.semantics { heading() },
            )
            Surface(shape = MaterialTheme.shapes.small, color = badgeColor, contentColor = badgeContent) {
                Text(
                    stringResource(status.label),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StageMarker(number: Int, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.size(36.dp).clearAndSetSemantics {},
        shape = CircleShape,
        color = if (current) colors.secondary else colors.surfaceVariant,
        contentColor = if (current) colors.onSecondary else colors.onSurfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Tagesuebersicht der aktuellen Route: Etappen nach Tagesfahrzeit mit Ziel, Strecke, Quest-Vorschlag und Erinnerung am Vorabend. */
@Composable
private fun TripOverviewCard(state: UiState, nav: NavController) {
    val route = state.route ?: return
    val hours = state.settings.dailyDriveHours
    val days = remember(route, state.booked, hours) {
        val zone = java.util.TimeZone.getDefault()
        val today = (System.currentTimeMillis() / 86_400_000L).toInt()
        app.kiloquest.nav.TripOverview.build(route, today, state.booked.map { app.kiloquest.nav.BookedStay(it.name, it.position) }, hours * 3600.0, zone.rawOffset / 1000)
    }
    if (days.size <= 1) return
    val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.trip_overview_title, days.size), style = MaterialTheme.typography.titleMedium)
            days.forEach { d ->
                val end = when {
                    d.endKey == "destination" -> stringResource(R.string.trip_overview_end_dest)
                    d.endKey.startsWith("stay:") -> stringResource(R.string.trip_overview_end_stay, d.endKey.removePrefix("stay:"))
                    else -> stringResource(R.string.trip_overview_end_night)
                }
                Column {
                    Text(stringResource(R.string.trip_overview_day, d.day, end), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.trip_overview_info, distanceText(d.distanceMeters), durationText(d.driveSeconds), d.questSuggestion), style = MaterialTheme.typography.bodyMedium)
                    if (d.day > 1 && state.settings.tripReminders) Text(stringResource(R.string.trip_overview_reminder, fmt.format(java.util.Date(d.reminderAtMillis))), style = MaterialTheme.typography.bodySmall)
                    d.lodgingSearch?.takeIf { !d.endsAtBooking }?.let { area ->
                        OutlinedButton(onClick = { nav.findLodgingNear(area.center, d.day) }) { Text(stringResource(R.string.trip_overview_find)) }
                    }
                    if (d.overBudget) Text(stringResource(R.string.trip_overview_long), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SavedPackRename(id: String, currentName: String, rename: suspend (String, String) -> Boolean) {
    var editing by remember(id) { mutableStateOf(false) }
    var writing by remember(id) { mutableStateOf(false) }
    var failed by remember(id) { mutableStateOf(false) }
    var draft by remember(id) { mutableStateOf("") }
    val screen = rememberCoroutineScope()
    val inputMode = LocalInputModeManager.current
    val nameFocus = remember(id) { FocusRequester() }
    var renameFocused by remember(id) { mutableStateOf(false) }
    var handoffFocus by remember(id) { mutableStateOf(false) }
    if (!editing) {
        TextButton(
            onClick = {
                handoffFocus = renameFocused && inputMode.inputMode == InputMode.Keyboard
                draft = currentName
                failed = false
                editing = true
            },
            modifier = Modifier.heightIn(min = 48.dp)
                .onFocusChanged { renameFocused = it.isFocused },
        ) { Text(stringResource(R.string.pack_alias_change)) }
        return
    }

    // Only the explicit, keyboard-focused Rename action transfers focus; touch is unchanged.
    LaunchedEffect(nameFocus) {
        if (handoffFocus && inputMode.inputMode == InputMode.Keyboard) nameFocus.requestFocus()
        handoffFocus = false
    }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it; failed = false },
        enabled = !writing,
        label = { Text(stringResource(R.string.pack_alias_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
    )
    if (failed) Text(
        stringResource(R.string.pack_alias_save_failed),
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
    )
    OutlinedButton(
        onClick = {
            writing = true
            screen.launch {
                try {
                    failed = !rename(id, draft)
                    if (!failed) editing = false
                } finally {
                    writing = false
                }
            }
        },
        enabled = !writing && normalizedPackName(draft) != null,
        modifier = Modifier.heightIn(min = 48.dp),
    ) { Text(stringResource(R.string.pack_alias_save)) }
    TextButton(
        onClick = { editing = false },
        enabled = !writing,
        modifier = Modifier.heightIn(min = 48.dp),
    ) { Text(stringResource(R.string.pack_alias_cancel)) }
}
