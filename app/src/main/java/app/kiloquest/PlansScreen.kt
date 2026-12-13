package app.kiloquest

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.kiloquest.game.AgeBand
import app.kiloquest.nav.IcsExport
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackContext
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingQuantity
import app.kiloquest.nav.PackingRole
import app.kiloquest.nav.MAX_PACKING_QUANTITY
import app.kiloquest.nav.PackingList
import app.kiloquest.nav.TripReminders
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.IssueKind
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.ui.screenColumn
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun dateText(day: Int): String =
    LocalDate.ofEpochDay(day.toLong()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

private fun daysUntil(day: Int): Int = (day - LocalDate.now().toEpochDay()).toInt()

@Composable
private fun kmText(meters: Double) = stringResource(R.string.unit_km, meters / 1000.0)

@Composable
private fun hoursText(seconds: Double): String {
    val minutes = (seconds / 60).toInt()
    return if (minutes >= 60) stringResource(R.string.unit_h_min, minutes / 60, minutes % 60) else stringResource(R.string.unit_min, minutes)
}

/** Datumsfeld: zeigt das Datum und oeffnet bei Tipp eine Kalenderauswahl. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(label: String, day: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) { Text("$label: ${dateText(day)}", maxLines = 1) }
    if (open) {
        val st = rememberDatePickerState(initialSelectedDateMillis = day * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { onPick((it / 86_400_000L).toInt()) }
                    open = false
                }) { Text(stringResource(R.string.dlg_ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.dlg_cancel)) } },
        ) { DatePicker(state = st) }
    }
}

/** Fest geplante Reisen: Liste und Editor mit Buchungen, Terminplanung und Uebernachtungsvorschlaegen. */
@Composable
fun PlansScreen(state: UiState, nav: NavController) {
    val open = state.plans.firstOrNull { it.id == state.planOpenId }
    androidx.activity.compose.BackHandler(enabled = !state.navigating) {
        if (open == null) nav.showPlans(false) else nav.openPlan(null)
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.screenColumn().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (open == null) PlanList(state, nav) else PlanEditor(state, nav, open)
        }
    }
    state.lodging?.takeIf { it.planDay != null }?.let { ui ->
        AlertDialog(
            onDismissRequest = nav::closeLodging,
            title = { Text(stringResource(R.string.lodging_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        ui.loading -> Text(stringResource(R.string.lodging_loading))
                        ui.failed -> Text(stringResource(R.string.lodging_failed))
                        ui.options.isEmpty() -> Text(stringResource(R.string.lodging_none))
                    }
                    if (!ui.loading && !ui.failed && ui.options.isNotEmpty()) {
                        Text(stringResource(R.string.plan_lodging_local_only), style = MaterialTheme.typography.bodySmall)
                    }
                    ui.options.take(6).forEach { o ->
                        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                                Text(o.name, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { nav.chooseLodging(o) }) { Text(stringResource(R.string.plan_book)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = nav::closeLodging) { Text(stringResource(R.string.dlg_close_short)) } },
        )
    }
}

@Composable
private fun PlanList(state: UiState, nav: NavController) {
    val today = LocalDate.now().toEpochDay().toInt()
    val next = TripReminders.next(state.plans, today)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.plans_family_eyebrow), style = MaterialTheme.typography.labelMedium)
            Text(
                stringResource(R.string.plans_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
            if (next != null) {
                NextPlannedTripCard(next, today, onOpen = { nav.openPlan(next.id) })
            } else {
                Text(stringResource(R.string.plans_hint), style = MaterialTheme.typography.bodyMedium)
                if (state.plans.isEmpty()) {
                    Text(stringResource(R.string.plans_empty), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    if (!state.navigating) {
        OutlinedButton(onClick = { nav.showTrip(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.home_active_trip))
        }
    }
    val otherPlans = state.plans.filterNot { it.id == next?.id }.sortedBy { it.startDay }
    if (next != null && otherPlans.isNotEmpty()) {
        Text(
            stringResource(R.string.plans_other_trips),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
    }
    otherPlans.forEach { p ->
        Surface(tonalElevation = 3.dp, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PlanDetails(p)
                Button(onClick = { nav.openPlan(p.id) }) { Text(stringResource(R.string.plan_open)) }
            }
        }
    }
    val ctx = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    Button(
        onClick = {
            nav.newPlan()
            // Erinnerungen brauchen unter Android 13+ die Benachrichtigungs-Erlaubnis
            if (android.os.Build.VERSION.SDK_INT >= 33 && state.settings.tripReminders &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.plan_new)) }
    OutlinedButton(onClick = { nav.showPlans(false) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.kids_back)) }
}

@Composable
internal fun NextPlannedTripCard(plan: PlannedTrip, today: Int, onOpen: () -> Unit) {
    val remaining = plan.startDay - today
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = if (remaining == 0) colors.tertiaryContainer else colors.secondaryContainer,
                contentColor = if (remaining == 0) colors.onTertiaryContainer else colors.onSecondaryContainer,
            ) {
                Text(
                    if (remaining == 0) stringResource(R.string.plans_leaving_today) else
                        stringResource(R.string.plans_next_status, pluralStringResource(R.plurals.plan_in_days, remaining, remaining)),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            PlanDetails(plan, showCountdown = false, titleAsHeading = true)
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.plans_open_next))
            }
        }
    }
}

@Composable
private fun PlanDetails(plan: PlannedTrip, showCountdown: Boolean = true, titleAsHeading: Boolean = false) {
    Text(
        plan.name.ifBlank { plan.destination?.name ?: stringResource(R.string.plan_unnamed) },
        modifier = if (titleAsHeading) Modifier.semantics { heading() } else Modifier,
        style = MaterialTheme.typography.titleMedium,
    )
    Text(
        stringResource(
            R.string.plans_route,
            plan.origin?.name ?: stringResource(R.string.plan_not_set),
            plan.destination?.name ?: stringResource(R.string.plan_not_set),
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(dateText(plan.startDay), style = MaterialTheme.typography.bodyMedium)
    if (showCountdown) {
        val remaining = daysUntil(plan.startDay)
        if (remaining >= 0) Text(pluralStringResource(R.plurals.plan_in_days, remaining, remaining), style = MaterialTheme.typography.bodySmall)
    }
    if (plan.stays.isNotEmpty()) Text(stringResource(R.string.plan_stays_count, plan.stays.size), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun PlanEditor(state: UiState, nav: NavController, plan: PlannedTrip) {
    var query by remember { mutableStateOf("") }
    val checklist = planPackingChecklist(state, plan)
    Text(
        stringResource(R.string.plan_edit_title),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.semantics { heading() },
    )
    PackingOverview(checklist)
    OutlinedTextField(
        value = plan.name, onValueChange = { v -> nav.updatePlan { it.copy(name = v) } },
        label = { Text(stringResource(R.string.plan_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    DateField(stringResource(R.string.plan_start_date), plan.startDay, { d -> nav.updatePlan { it.copy(startDay = d) } }, Modifier.fillMaxWidth())

    Text(stringResource(R.string.plan_from) + ": " + (plan.origin?.name ?: stringResource(R.string.plan_not_set)))
    Text(stringResource(R.string.plan_to) + ": " + (plan.destination?.name ?: stringResource(R.string.plan_not_set)))
    if (state.position != null) {
        OutlinedButton(onClick = nav::setPlanOriginHere) { Text(stringResource(R.string.plan_use_position)) }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.plan_search_hint)) }, singleLine = true, modifier = Modifier.weight(1f),
        )
        Button(onClick = { nav.search(query) }, modifier = Modifier.padding(start = 8.dp), enabled = !state.busy) { Text(stringResource(R.string.search_action)) }
    }
    state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    (state.results + state.favorites.filter { query.isBlank() }).distinctBy { it.name to it.position }.forEach { place ->
        Column(Modifier.fillMaxWidth()) {
            Text(place.name, style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(onClick = { nav.setPlanPlace(place, true) }) { Text(stringResource(R.string.plan_from)) }
                TextButton(onClick = { nav.setPlanPlace(place, false) }) { Text(stringResource(R.string.plan_to)) }
                TextButton(onClick = { nav.addPlanStay(place); nav.clearResults() }) { Text(stringResource(R.string.booked_add)) }
                if (state.favorites.none { it.name == place.name }) TextButton(onClick = { nav.addFavorite(place) }) { Text(stringResource(R.string.fav_save)) }
            }
        }
    }

    Text(stringResource(R.string.booked_title), style = MaterialTheme.typography.titleMedium)
    if (plan.stays.isEmpty()) Text(stringResource(R.string.booked_empty))
    plan.stays.forEachIndexed { i, s ->
        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s.name, style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = s.note, onValueChange = { v -> nav.changePlanStay(i) { it.copy(note = v.take(300)) } },
                    label = { Text(stringResource(R.string.plan_note)) }, modifier = Modifier.fillMaxWidth(),
                )
                DateField(stringResource(R.string.plan_check_in), s.checkInDay, { d -> nav.changePlanStay(i) { it.copy(checkInDay = d) } }, Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { nav.changePlanStay(i) { it.copy(nights = (it.nights - 1).coerceAtLeast(1)) } }) { Text("−") }
                    Text(pluralStringResource(R.plurals.plan_nights, s.nights, s.nights))
                    OutlinedButton(onClick = { nav.changePlanStay(i) { it.copy(nights = (it.nights + 1).coerceAtMost(60)) } }) { Text("+") }
                    TextButton(onClick = { nav.clearPlanStay(i) }) { Text(stringResource(R.string.trip_remove)) }
                }
            }
        }
    }

    Button(onClick = nav::calculatePlan, modifier = Modifier.fillMaxWidth(), enabled = state.planResult?.loading != true) { Text(stringResource(R.string.plan_calculate)) }
    state.planResult?.let { PlanResultView(it, state.pkg, nav) }

    PackingSection(nav, plan, checklist, allowPinEdit = !state.navigating)
    val ctx = LocalContext.current
    OutlinedButton(onClick = { shareCalendar(ctx, plan, state.planResult?.itinerary?.arrivalDay, ctx.getString(R.string.plan_export_title)) }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.plan_export))
    }
    val returnPrefix = stringResource(R.string.plan_return_prefix)
    val copySuffix = stringResource(R.string.plan_copy_suffix)
    OutlinedButton(onClick = { nav.createReturnTrip(returnPrefix) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.plan_return)) }
    OutlinedButton(onClick = { nav.duplicatePlan(copySuffix) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.plan_duplicate)) }
    OutlinedButton(onClick = { nav.deletePlan(plan.id) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.plan_delete)) }
    OutlinedButton(onClick = { nav.openPlan(null) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.kids_back)) }
}

@Composable
private fun PlanResultView(res: PlanResult, pkg: PackageState, nav: NavController) {
    if (res.loading) { Text(stringResource(R.string.plan_loading)); return }
    res.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error); return }
    val it = res.itinerary ?: return
    Text(stringResource(R.string.plan_result_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.plan_arrival, dateText(it.arrivalDay)), style = MaterialTheme.typography.bodyMedium)
    res.extraMinutes?.let { m ->
        Text(
            stringResource(if (m <= 10) R.string.plan_detour_none else R.string.plan_detour, m),
            color = if (m <= 10) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        )
    }
    res.offRouteKm.filter { (_, km) -> km >= 15 }.forEach { (name, km) -> Text(stringResource(R.string.trip_note_far, name, km), color = MaterialTheme.colorScheme.error) }
    it.issues.forEach { issue ->
        val leg = it.legs[issue.legIndex]
        Text(
            when (issue.kind) {
                IssueKind.OVERLAP -> stringResource(R.string.plan_issue_overlap, leg.toName)
                IssueKind.TOO_FEW_DAYS -> pluralStringResource(R.plurals.plan_issue_days, issue.missingDays, leg.fromName, leg.toName, issue.missingDays)
            },
            color = MaterialTheme.colorScheme.error,
        )
    }
    it.legs.forEach { l ->
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(l.fromName + " → " + l.toName, style = MaterialTheme.typography.titleSmall)
                Text(kmText(l.lengthMeters) + " · " + hoursText(l.durationSeconds) + " · " + pluralStringResource(R.plurals.plan_drive_days, l.driveDays, l.driveDays))
                Text(dateText(l.departDay) + " – " + dateText(l.arriveDay), style = MaterialTheme.typography.bodySmall)
                if (l.spareDays > 0) Text(pluralStringResource(R.plurals.plan_spare_days, l.spareDays, l.spareDays), style = MaterialTheme.typography.bodySmall)
                res.nights.filter { n -> n.legIndex == l.index }.forEach { n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.plan_night_open, dateText(n.day), n.name.ifBlank { stringResource(R.string.plan_on_route) }),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { nav.findPlanLodging(n) }) { Text(stringResource(R.string.lodging_find)) }
                    }
                }
            }
        }
    }
    if (it.ok) Button(onClick = nav::usePlanAsTrip, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.plan_use_as_trip)) }
    if (res.legRoutes.isNotEmpty()) {
        Text(stringResource(R.string.plan_save_offline_hint), style = MaterialTheme.typography.bodySmall)
        if (pkg.phase == PackagePhase.IDLE) {
            OutlinedButton(onClick = nav::downloadPlanPackages, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.plan_save_offline, res.packMb)) }
        } else PackageLine(pkg, nav)
    }
}

@StringRes
private fun packLabel(i: PackItem): Int = when (i) {
    PackItem.ID_PAPERS -> R.string.pack_id_papers
    PackItem.BOOKINGS -> R.string.pack_bookings
    PackItem.INSURANCE_CARD -> R.string.pack_insurance_card
    PackItem.CASH_CARDS -> R.string.pack_cash_cards
    PackItem.RAIN_JACKET -> R.string.pack_rain_jacket
    PackItem.SPARE_CLOTHES -> R.string.pack_spare_clothes
    PackItem.WARM_LAYERS -> R.string.pack_warm_layers
    PackItem.WINTER_GEAR -> R.string.pack_winter_gear
    PackItem.SUN_PROTECTION -> R.string.pack_sun_protection
    PackItem.SWIMWEAR -> R.string.pack_swimwear
    PackItem.FIRST_AID -> R.string.pack_first_aid
    PackItem.MEDICINE -> R.string.pack_medicine
    PackItem.TRAVEL_SICKNESS -> R.string.pack_travel_sickness
    PackItem.MOSQUITO -> R.string.pack_mosquito
    PackItem.CHARGERS -> R.string.pack_chargers
    PackItem.SNACKS_WATER -> R.string.pack_snacks_water
    PackItem.WARNING_TRIANGLE -> R.string.pack_warning_triangle
    PackItem.TRASH_BAGS -> R.string.pack_trash_bags
    PackItem.PILLOWS_BLANKETS -> R.string.pack_pillows_blankets
    PackItem.CUDDLY_TOY -> R.string.pack_cuddly_toy
    PackItem.AUDIO_BOOKS -> R.string.pack_audio_books
    PackItem.DIAPERS -> R.string.pack_diapers
    PackItem.GAMES_BOOKS -> R.string.pack_games_books
    PackItem.TENT_GEAR -> R.string.pack_tent_gear
    PackItem.SLEEPING_BAGS -> R.string.pack_sleeping_bags
    PackItem.HEADLAMP -> R.string.pack_headlamp
}

@StringRes
private fun packCategoryLabel(c: PackCategory): Int = when (c) {
    PackCategory.DOCUMENTS -> R.string.packcat_documents
    PackCategory.CLOTHES -> R.string.packcat_clothes
    PackCategory.HEALTH -> R.string.packcat_health
    PackCategory.CAR -> R.string.packcat_car
    PackCategory.KIDS -> R.string.packcat_kids
    PackCategory.CAMPING -> R.string.packcat_camping
}

internal fun planPackingChecklist(state: UiState, plan: PlannedTrip): PackingChecklist {
    val result = state.planResult
    val context = PackContext(
        destinationLat = plan.destination?.lat,
        month = LocalDate.ofEpochDay(plan.startDay.toLong()).monthValue,
        nights = plan.stays.sumOf { it.nights } + (result?.nights?.size ?: 0),
        drivingDays = result?.itinerary?.legs?.sumOf { it.driveDays } ?: 0,
        smallKids = state.ageBand == AgeBand.MINI,
        camping = plan.camping,
    )
    return PackingChecklist(
        PackingList.build(context), plan.packed, plan.packingOrder, plan.packingToBuy,
        plan.packingQuantities, plan.packingNotNeeded,
    )
}

@Composable
private fun PackingOverview(checklist: PackingChecklist) {
    if (checklist.availableCount == 0) return
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.plans_packing_overview),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            if (checklist.totalCount > 0) Text(
                stringResource(R.string.plan_pack_progress, checklist.packedCount, checklist.totalCount),
                style = MaterialTheme.typography.bodyMedium,
            ) else Text(stringResource(R.string.packing_not_needed_none_required), style = MaterialTheme.typography.bodyMedium)
            if (checklist.notNeededCount > 0) Text(
                pluralStringResource(R.plurals.packing_not_needed_summary, checklist.notNeededCount, checklist.notNeededCount),
                style = MaterialTheme.typography.bodyMedium,
            )
            val toBuy = checklist.visibleItems(PackingFilter.TO_BUY).size
            if (toBuy > 0) Text(
                stringResource(R.string.packing_purchase_departure, toBuy, checklist.visibleItems(PackingFilter.OPEN).size),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (checklist.totalCount > 0) LinearProgressIndicator(
                progress = { checklist.progress },
                modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics {},
                color = colors.onSecondaryContainer,
                trackColor = colors.onSecondaryContainer.copy(alpha = 0.22f),
            )
            if (checklist.allPacked) {
                Text(stringResource(R.string.pack_checklist_complete), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Packliste passend zur Reise mit denselben Items wie in der Statuskarte. */
@Composable
internal fun PackingSection(nav: NavController, plan: PlannedTrip, checklist: PackingChecklist, allowPinEdit: Boolean = true) {
    // The old slot stored a Boolean. Keep an older saved state out of the enum slot.
    var filter by key("packing-filter-v2", plan.id) {
        rememberSaveable { mutableStateOf(PackingFilter.ALL) }
    }
    var packingUndo by remember(plan.id) { mutableStateOf<PackingUndo?>(null) }
    var bag by rememberSaveable(plan.id) { mutableStateOf(ALL_PACKING_BAGS) }
    var selectedRole by rememberSaveable(plan.id) { mutableStateOf<PackingRole?>(null) }
    val visibleBag = bag.takeIf { it == UNASSIGNED_PACKING_BAG || plan.packingBags.any { b -> b.id == it } }
        ?.takeIf { plan.packingBags.isNotEmpty() } ?: ALL_PACKING_BAGS
    val allItems = checklist.visibleItems(PackingFilter.ALL)
    val bagScope = packingBagScope(visibleBag, plan.packingBags, allItems)
    val availableRoles = packingRolesInList(allItems, plan.packingRoles)
    val visibleRole = selectedRole?.takeIf { it in availableRoles }
    LaunchedEffect(selectedRole, availableRoles) {
        if (selectedRole != null && visibleRole == null) selectedRole = null
    }
    val itemScope = packingRoleScope(visibleRole, allItems, plan.packingRoles, bagScope)
    val sections = checklist.sections(filter, plan.pinnedPacking, itemScope)
    Text(
        stringResource(R.string.plan_pack_title),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    CampingOptionRow(checked = plan.camping, onCheckedChange = nav::setPlanCamping)
    if (allowPinEdit) key(plan.id) {
        val all = checklist.visibleItems(PackingFilter.ALL)
        ManagePackingPins(all, plan.pinnedPacking, ::packLabel) { before, after ->
            nav.savePackingPins(plan.id, before, after)
        }
        ManagePackingOrder(all, plan.packingOrder, ::packLabel, ::packCategoryLabel) { before, keys, after ->
            nav.savePackingOrder(plan.id, before, keys, after)
        }
        ManagePackingBags(all, plan.packingBags, ::packLabel) { before, after ->
            if (!nav.savePackingBags(plan.id, before, after)) false
            else {
                if (bag != ALL_PACKING_BAGS && bag != UNASSIGNED_PACKING_BAG && after.none { it.id == bag }) bag = ALL_PACKING_BAGS
                true
            }
        }
    }
    packingUndo?.takeIf { it.restoreIfCurrent(plan.id, plan.packed) != null }?.let { undo ->
        PackingUndoButton(stringResource(packLabel(undo.item))) {
            if (packingUndo === undo) {
                packingUndo = null
                nav.undoPacked(plan.id, undo)
            }
        }
    }
    if (checklist.availableCount == 0 && checklist.recordedNotNeededCount == 0) {
        PackingListNotice(text = stringResource(R.string.pack_checklist_empty))
        return
    }

    val remaining = checklist.visibleItems(PackingFilter.OPEN).count { itemScope == null || it.name in itemScope }
    Text(
        pluralStringResource(R.plurals.pack_checklist_remaining, remaining, remaining),
        style = MaterialTheme.typography.bodyMedium,
    )
    val toBuy = checklist.visibleItems(PackingFilter.TO_BUY).count { itemScope == null || it.name in itemScope }
    if (toBuy > 0) Text(
        stringResource(R.string.packing_purchase_departure, toBuy, remaining),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (remaining > 0 && itemScope == null) {
        CopyOpenPackingButton(checklist)
    }
    PackingFilterChips(selected = filter, onSelect = { filter = it },
        showNotNeeded = checklist.recordedNotNeededCount > 0 || filter == PackingFilter.NOT_NEEDED)
    if (plan.packingBags.isNotEmpty()) PackingBagFilters(plan.packingBags, visibleBag) { bag = it }
    if (availableRoles.isNotEmpty()) PackingRoleFilters(availableRoles, visibleRole) { selectedRole = it }

    if (sections.pinned.isEmpty() && sections.grouped.isEmpty() && sections.notNeeded.isEmpty()) {
        val complete = itemScope == null && filter == PackingFilter.OPEN && checklist.allPacked
        PackingListNotice(
            text = stringResource(when {
                visibleRole != null -> R.string.packing_role_filter_empty
                bagScope != null -> R.string.packing_bags_filter_empty
                complete -> R.string.pack_checklist_complete
                filter == PackingFilter.OPEN -> R.string.packing_purchase_no_open
                filter == PackingFilter.TO_BUY -> R.string.packing_purchase_empty
                filter == PackingFilter.NOT_NEEDED -> R.string.packing_not_needed_filter_empty
                else -> R.string.pack_checklist_no_packed
            }),
            complete = complete,
            onShowAll = { filter = PackingFilter.ALL; bag = ALL_PACKING_BAGS; selectedRole = null },
        )
        return
    }

    val toggle: (PackItem) -> Unit = { item ->
        nav.togglePacked(plan.id, item, checklist.isPacked(item))?.let { packingUndo = it }
    }
    val row: @Composable (PackItem) -> Unit = { item ->
        val label = stringResource(packLabel(item))
        val rowRole = packingRoleFor(plan.packingRoles, item)
        key(plan.id, item) {
            PackingPurchaseRow(
                label = label,
                quantity = checklist.quantity(item),
                toBuy = checklist.needsPurchase(item),
                allowQuantityEdit = allowPinEdit,
                updateQuantity = { target, count ->
                    if (nav.setPackingQuantity(plan.id, item, checklist.quantity(item), target, count)) packingUndo = null
                },
                dailyPreview = { nav.previewPackingDailyAmount(plan.id, item, checklist.quantity(item), it) },
                dailyApply = {
                    nav.applyPackingDailyAmount(it).also { applied -> if (applied) packingUndo = null }
                },
                dailyDiscard = nav::discardPackingDailyAmount,
                onToggle = { toggle(item) },
                updatePurchase = { buy ->
                    if (nav.setPackingPurchase(plan.id, item, buy)) packingUndo = null
                },
            )
        }
        if (allowPinEdit) PackingNotNeededAction(label, marked = false) {
            if (nav.setPackingNotNeeded(plan.id, item, expected = false, notNeeded = true)) packingUndo = null
        }
        PackingRoleEditor(label, rowRole, editable = allowPinEdit) { proposed ->
            if (nav.setPackingRole(plan.id, item, rowRole, proposed) &&
                selectedRole == rowRole && allItems.none {
                    it != item && packingRoleFor(plan.packingRoles, it) == rowRole
                }
            ) selectedRole = null
        }
    }
    if (sections.pinned.isNotEmpty()) {
        Text(
            stringResource(R.string.pack_pins_title),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        sections.pinned.forEach { item ->
            key(item) { row(item) }
        }
    }
    PackCategory.entries.forEach { cat ->
        val inCat = sections.grouped[cat].orEmpty()
        if (inCat.isNotEmpty()) {
            key(cat) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PackingCategoryHeader(cat, checklist.categoryProgress(cat, itemScope))
                    inCat.forEach { item ->
                        key(item) {
                            row(item)
                        }
                    }
                }
            }
        }
    }
    if (sections.notNeeded.isNotEmpty()) {
        val excludedStatus = stringResource(R.string.packing_not_needed_section)
        Text(
            excludedStatus, modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
        sections.notNeeded.forEach { item ->
            key(item) {
                val label = stringResource(packLabel(item))
                Surface(
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Column(Modifier.semantics(mergeDescendants = true) { stateDescription = excludedStatus }) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            if (!checklist.isSuggested(item)) Text(
                                stringResource(R.string.packing_not_needed_not_suggested),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (allowPinEdit) PackingNotNeededAction(label, marked = true) {
                            if (nav.setPackingNotNeeded(plan.id, item, expected = true, notNeeded = false)) packingUndo = null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackingNotNeededAction(itemLabel: String, marked: Boolean, onClick: () -> Unit) {
    val action = stringResource(if (marked) R.string.packing_not_needed_restore else R.string.packing_not_needed_mark)
    val a11y = stringResource(R.string.packing_not_needed_action_item, action, itemLabel)
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y }) {
        Text(action, modifier = Modifier.clearAndSetSemantics { })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackingFilterChips(
    selected: PackingFilter, onSelect: (PackingFilter) -> Unit, showNotNeeded: Boolean = false,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (filter in PackingFilter.entries) {
            if (filter == PackingFilter.NOT_NEEDED && !showNotNeeded) continue
            val label = when (filter) {
                PackingFilter.ALL -> R.string.pack_checklist_filter_all
                PackingFilter.OPEN -> R.string.pack_checklist_unpacked_only
                PackingFilter.PACKED -> R.string.pack_checklist_packed_only
                PackingFilter.TO_BUY -> R.string.packing_purchase_filter
                PackingFilter.NOT_NEEDED -> R.string.packing_not_needed_filter
            }
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
internal fun PackingUndoButton(label: String, onUndo: () -> Unit) {
    OutlinedButton(onClick = onUndo, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.pack_checklist_undo, label))
    }
}

@Composable
internal fun PackingCategoryHeader(category: PackCategory, progress: PackingCategoryProgress) {
    Text(
        stringResource(
            R.string.pack_checklist_category_progress,
            stringResource(packCategoryLabel(category)),
            progress.packedCount,
            progress.totalCount,
        ),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
internal fun CampingOptionRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics {})
        Text(stringResource(R.string.plan_camping))
    }
}

/** The row owns the only click and toggle semantic; the checkbox is a visual indicator. */
@Composable
internal fun PackingItemRow(label: String, packed: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val status = stringResource(if (packed) R.string.pack_checklist_packed else R.string.pack_checklist_open)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (packed) colors.secondaryContainer else colors.surfaceVariant,
        contentColor = if (packed) colors.onSecondaryContainer else colors.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = packed, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics(mergeDescendants = true) { stateDescription = status }
                .padding(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = packed, onCheckedChange = null)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    status,
                    modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackingPurchaseRow(
    label: String, quantity: PackingQuantity, toBuy: Boolean, allowQuantityEdit: Boolean,
    onToggle: () -> Unit, updatePurchase: (Boolean) -> Unit, updateQuantity: (Int, Int) -> Unit,
    dailyPreview: (PackingDailyAmount) -> PackingDailyPreview?,
    dailyApply: (PackingDailyPreview) -> Boolean,
    dailyDiscard: (PackingDailyPreview) -> Unit,
) {
    var editTarget by remember { mutableStateOf(false) }
    var dailyOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (toBuy || quantity.target > 1) {
            val colors = MaterialTheme.colorScheme
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = if (quantity.complete) colors.secondaryContainer else colors.surfaceVariant,
                contentColor = if (quantity.complete) colors.onSecondaryContainer else colors.onSurfaceVariant,
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (toBuy) stringResource(R.string.packing_purchase_status)
                        else stringResource(R.string.packing_quantity_progress, quantity.count, quantity.target),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    if (!toBuy && allowQuantityEdit) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            PackingQuantityAction(R.string.packing_quantity_less_packed, label, quantity.count > 0) {
                                updateQuantity(quantity.target, quantity.count - 1)
                            }
                            PackingQuantityAction(R.string.packing_quantity_more_packed, label, !quantity.complete) {
                                updateQuantity(quantity.target, quantity.count + 1)
                            }
                        }
                    }
                }
            }
        } else {
            PackingItemRow(label, quantity.complete, onToggle)
        }
        if (allowQuantityEdit && !toBuy) {
            PackingQuantityAction(if (editTarget) R.string.packing_quantity_done else R.string.packing_quantity_edit, label, true) {
                editTarget = !editTarget
                dailyOpen = false
            }
            if (editTarget) {
                Text(stringResource(R.string.packing_quantity_target, quantity.target), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PackingQuantityAction(R.string.packing_quantity_less_target, label, quantity.target > 1) {
                        val target = quantity.target - 1
                        updateQuantity(target, quantity.count.coerceAtMost(target))
                    }
                    PackingQuantityAction(R.string.packing_quantity_more_target, label, quantity.target < MAX_PACKING_QUANTITY) {
                        updateQuantity(quantity.target + 1, quantity.count)
                    }
                }
                if (dailyOpen) PackingDailyAmountEditor(
                    label, quantity.count, dailyPreview, dailyApply, dailyDiscard,
                    dismiss = { dailyOpen = false },
                )
                else PackingQuantityAction(R.string.packing_daily_open, label, true) { dailyOpen = true }
            }
        }
        if (toBuy || quantity.count == 0) {
            val a11y = stringResource(
                if (toBuy) R.string.packing_purchase_done_item else R.string.packing_purchase_mark_item, label,
            )
            TextButton(
                onClick = { updatePurchase(!toBuy) },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y },
            ) {
                Text(
                    stringResource(if (toBuy) R.string.packing_purchase_done else R.string.packing_purchase_mark),
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}

@Composable
private fun PackingQuantityAction(@StringRes action: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    val title = stringResource(action)
    val a11y = stringResource(R.string.packing_quantity_action_item, title, label)
    TextButton(onClick = onClick, enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y }) {
        Text(title, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun PackingListNotice(text: String, complete: Boolean = false, onShowAll: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (complete) colors.secondaryContainer else colors.surfaceVariant,
        contentColor = if (complete) colors.onSecondaryContainer else colors.onSurfaceVariant,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (complete) {
                    Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null)
                }
                Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            }
            if (onShowAll != null) {
                TextButton(onClick = onShowAll) { Text(stringResource(R.string.pack_checklist_show_all)) }
            }
        }
    }
}

/** Copy only localized labels from the open packing list, never trip details. */
@Composable
private fun CopyOpenPackingButton(checklist: PackingChecklist) {
    val context = LocalContext.current
    val label = stringResource(R.string.pack_checklist_copy_open)
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        onClick = {
            val text = checklist.openItemsText { context.getString(packLabel(it)) } ?: return@OutlinedButton
            val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@OutlinedButton
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                Toast.makeText(context, R.string.pack_checklist_copied, Toast.LENGTH_SHORT).show()
            }
        },
    ) { Text(label) }
}

/** Kalenderdatei (.ics) erzeugen und ueber das Teilen-Menue anbieten (Kalender-App, Mail, Messenger). */
private fun shareCalendar(ctx: Context, trip: PlannedTrip, arrivalDay: Int?, title: String) {
    val stamp = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"))
    val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
    val file = File(dir, "trip.ics")
    file.writeText(IcsExport.build(trip, arrivalDay, stamp), Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/calendar").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Hinweiskarte auf dem Startbildschirm: naechste Reise in hoechstens 30 Tagen, am Abreisetag hervorgehoben. */
@Composable
fun UpcomingTripCard(state: UiState, nav: NavController, modifier: Modifier = Modifier) {
    val today = LocalDate.now().toEpochDay().toInt()
    val t = TripReminders.next(state.plans, today) ?: return
    val left = t.startDay - today
    if (left > 30) return
    val name = t.name.ifBlank { t.destination?.name ?: stringResource(R.string.plan_unnamed) }
    Surface(tonalElevation = 4.dp, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (left == 0) stringResource(R.string.plan_upcoming_today, name) else pluralStringResource(R.plurals.plan_upcoming, left, left, name),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
            )
            TextButton(onClick = { nav.showPlans(true); nav.openPlan(t.id) }) { Text(stringResource(R.string.plan_open)) }
        }
    }
}

/** Countdown fuer die Kinder, nur wenn eine Reise ansteht (hoechstens 60 Tage). */
@Composable
fun KidsCountdown(plans: List<PlannedTrip>, modifier: Modifier = Modifier) {
    val today = LocalDate.now().toEpochDay().toInt()
    val t = TripReminders.next(plans, today) ?: return
    val left = t.startDay - today
    if (left > 60) return
    val dest = t.destination?.name ?: t.name
    Text(
        if (left == 0) stringResource(R.string.kids_countdown_today, dest) else pluralStringResource(R.plurals.kids_countdown, left, left, dest),
        style = MaterialTheme.typography.titleMedium, modifier = modifier,
    )
}
