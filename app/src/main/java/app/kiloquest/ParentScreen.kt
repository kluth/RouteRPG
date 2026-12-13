package app.kiloquest

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import app.kiloquest.link.toDriveDto
import app.kiloquest.link.toExtrasDto
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.kiloquest.ui.screenColumn
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Beifahrer-Menue: hier entscheidet der Beifahrer ueber Umfahrung und Pause und stellt die App ein.
 * Der Fahrer hoert dazu nur eine kurze Ansage. Erreichbar per langem Druck auf den Quests-Knopf.
 */
@Composable
fun ParentScreen(state: UiState, nav: NavController) {
    val ctx = LocalContext.current
    BackHandler { nav.showParent(false) }
    var shooting by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (shooting) {
        PhotoMomentScreen(null, state.position, state.settings.photosToGallery) { shooting = false }
        return
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) nav.setVoiceMode(true)
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.screenColumn().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.parent_title), style = MaterialTheme.typography.headlineMedium)
            app.kiloquest.link.DriveCard(if (state.navigating) state.toDriveDto() else null)

            // Klo-Alarm ganz oben: ein Tipp, dann sucht die App die naechste Toilette und steuert sie an
            app.kiloquest.ui.ToiletRequestCard(state.toiletRequest, nav::toiletAlarm, nav::dismissToiletRequest)
            if (state.toilet == null) {
                Button(
                    onClick = { nav.toiletAlarm(); nav.showParent(false) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) {
                    androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_wc), contentDescription = null)
                    Text(stringResource(R.string.toilet_alarm), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
            } else {
                app.kiloquest.ui.ToiletStatusCard(state.toilet, nav::resumeAfterToilet)
            }

            PassengerStopsCard(state, nav)

            if (state.navigating && state.breakProposal == null && state.toilet == null) {
                OutlinedButton(onClick = nav::suggestBreakNow, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.copilot_break_now)) }
            }
            if (state.navigating) {
                OutlinedButton(onClick = nav::listenForCommand, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.cmd_listen_now)) }
            }
            if (state.navigating) {
                OutlinedButton(onClick = { shooting = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.photo_now)) }
            }
            app.kiloquest.ui.ExtrasPanel(state.toExtrasDto(), app.kiloquest.link.HostExtrasActions(nav), state.navigating, micOnThisDevice = true)
            app.kiloquest.link.KidsStatusCard(
                state.points, state.stickers, state.questsDone, state.questsTotal,
                state.quest?.let { ctx.stringByKey(it.textKey, it.args).take(160) },
            )
            OutlinedButton(onClick = { nav.showDiary(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.diary_open))
            }

            val p = state.proposal
            if (p != null) {
                Card(MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        stringResource(if (p.blocked) R.string.reroute_blocked else R.string.reroute_title) +
                            if (p.savedMinutes > 0) " · " + stringResource(R.string.reroute_saves, p.savedMinutes) else "",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(stringResource(R.string.parent_driver_hears), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = nav::acceptReroute, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.reroute_accept)) }
                        OutlinedButton(onClick = nav::dismissReroute, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.reroute_dismiss)) }
                    }
                }
            }
            val bp = state.breakProposal
            if (bp != null) {
                Card(MaterialTheme.colorScheme.secondaryContainer) {
                    Text(stringResource(R.string.break_banner, formatKm(bp.aheadMeters), nav.stopText(bp.stop)), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = nav::acceptBreak, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.break_accept)) }
                        OutlinedButton(onClick = nav::laterBreak, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.break_later)) }
                    }
                }
            }

            OutlinedButton(onClick = { nav.showParent(false); nav.showSettings(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_settings), contentDescription = null)
                Text(stringResource(R.string.settings_open), Modifier.padding(start = 8.dp))
            }

            app.kiloquest.link.LinkHostCard()
            // Altersstufe dieses Geraets (gilt als Kinder-Geraet) und Verbindung zu einem Hauptgeraet
            app.kiloquest.link.LinkClientCard(state.ageBand)

            Card(MaterialTheme.colorScheme.surface) {
                if (state.route != null && !state.navigating) PackageLine(state.pkg, nav)
                OutlinedButton(onClick = { nav.showParent(false); nav.showRiddles(true) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.riddle_open))
                }
                OutlinedButton(onClick = nav::clearOfflineMaps, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pkg_clear), color = MaterialTheme.colorScheme.error)
                }
            }

            Text(stringResource(R.string.parent_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { nav.showParent(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.kids_back))
            }
        }
    }
}

@Composable
internal fun PassengerStopsCard(
    state: UiState,
    nav: NavController,
    lookup: suspend (app.kiloquest.nav.Route) -> PassengerStopResult = { nav.inspectPassengerRestStop(it) },
) {
    val route = state.route ?: return
    val along = state.guidance?.alongMeters ?: return
    if (!state.parentScreen || !state.navigating || state.guidance.isOffRoute || state.guidance.arrived || !AppNetwork.allowed) return
    key(nav.passengerStopViewKey(route)) {
        var pending by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<PassengerStopResult?>(null) }
        val screen = rememberCoroutineScope()
        Card(MaterialTheme.colorScheme.surfaceVariant) {
            Text(
                stringResource(R.string.passenger_stop_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(stringResource(R.string.passenger_stop_network_note), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = {
                    pending = true
                    result = null
                    screen.launch {
                        try {
                            result = lookup(route)
                        } finally {
                            pending = false
                        }
                    }
                },
                enabled = !pending,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.passenger_stop_search)) }
            val item = result
            val stopAhead = (item as? PassengerStopResult.Found)?.takeIf { it.stop.alongMeters > along }
            val status = when {
                pending -> stringResource(R.string.passenger_stop_loading)
                stopAhead != null -> stringResource(
                    R.string.passenger_stop_ahead,
                    formatKm(stopAhead.stop.alongMeters - along),
                    nav.stopText(stopAhead.stop),
                )
                item is PassengerStopResult.None -> stringResource(R.string.passenger_stop_none)
                item != null -> stringResource(R.string.passenger_stop_unavailable)
                else -> null
            }
            if (status != null) {
                Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (stopAhead != null) {
                Text(stopAhead.extraMeters?.let { stringResource(R.string.passenger_stop_detour, formatKm(it)) }
                    ?: stringResource(R.string.passenger_stop_detour_unknown))
                Text(stringResource(if (stopAhead.stop.toiletsNearby) R.string.passenger_stop_wc_nearby else R.string.passenger_stop_wc_unknown))
                Text(stringResource(R.string.passenger_stop_access_unknown), style = MaterialTheme.typography.bodySmall)

                val locale = androidx.core.os.ConfigurationCompat.getLocales(
                    androidx.compose.ui.platform.LocalConfiguration.current
                )[0] ?: java.util.Locale.getDefault()
                val dates = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, locale)
                val stamp = stopAhead.osmBase?.let { dates.format(java.util.Date(it.toEpochMilli())) }
                // Read source age and lookup time together: a recent lookup does not make the map data live.
                Column(
                    modifier = Modifier.semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        if (stamp == null) stringResource(R.string.passenger_stop_source_unknown)
                        else stringResource(R.string.passenger_stop_source, stamp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        stringResource(R.string.passenger_stop_fetched, dates.format(java.util.Date(stopAhead.fetchedAt.toEpochMilli()))),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun Card(color: androidx.compose.ui.graphics.Color, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = color, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun SwitchRow(title: Int, subtitle: Int?, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
    }
}

@Composable
private fun formatKm(meters: Double): String =
    if (meters >= 1000) stringResource(R.string.unit_km, meters / 1000.0) else stringResource(R.string.unit_m, meters.toInt())
