package app.kiloquest

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.link.ClientStatus
import app.kiloquest.link.Role
import app.kiloquest.link.hasLiveChildSnapshot
import app.kiloquest.link.LinkClientCard
import app.kiloquest.link.RemoteActions
import app.kiloquest.link.toUiState as toUiStateFor

@Composable
internal fun LocalDeviceScreen(app: KiloQuestApp, ui: UiState, access: DeviceAccess, nav: NavController) {
    var later by rememberSaveable { mutableStateOf(false) }
    var pairing by rememberSaveable { mutableStateOf(false) }
    val client by app.linkClient.state.collectAsState()
    val child = access.audience == DeviceAudience.CHILD
    val isLinkedChild = client.role == Role.KID
    val closedKids = child || later
    val snapshot = client.snapshot.takeIf { client.hasLiveChildSnapshot }
    val lost = child && isLinkedChild && client.status != ClientStatus.CONNECTED
    val insets = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

    BackHandler(pairing) { pairing = false }
    if (!closedKids || pairing) {
        Box(insets, contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (pairing) {
                    TextButton(onClick = { pairing = false }) { Text(stringResource(R.string.device_audience_back)) }
                    LinkClientCard(ui.ageBand)
                } else if (access.audience == DeviceAudience.ADULT) {
                    ChoiceHeading(R.string.device_online_title, R.string.device_online_body)
                    PhonePaperBingoEntry(access.audience, ui,
                        { app.audience.state.value.audience }, { nav.state.value })
                    AudienceButton(R.string.device_online_enable) { app.audience.enableOnline() }
                    AudienceButton(R.string.device_audience_later) { later = true }
                } else {
                    ChoiceHeading(R.string.device_audience_title, R.string.device_audience_body)
                    AudienceButton(R.string.device_audience_child) { app.audience.choose(DeviceAudience.CHILD) }
                    AudienceButton(R.string.device_audience_adult) { app.audience.choose(DeviceAudience.ADULT) }
                    AudienceButton(R.string.device_audience_later) { later = true }
                }
            }
        }
    } else {
        val base = snapshot?.toUiStateFor(ui.ageBand, ui.avatar, false, client.route, client.pos) ?: ui.copy(
            position = null, bearing = null, route = null, guidance = null, quest = null, feedback = null,
        )
        val target = if (snapshot != null) RemoteActions(app.linkClient, nav) else nav
        val actions = remember(target, child) {
            object : KidsActions by target {
                override fun showKids(show: Boolean) {
                    if (!show && !child) later = false
                }
                override fun requestToilet() {
                    if (app.linkClient.state.value.hasLiveChildSnapshot) target.requestToilet()
                }
            }
        }
        Column(insets) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { pairing = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.device_audience_pair))
                }
                if (!child) {
                    TextButton(onClick = { later = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.device_audience_back))
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                KidsScreen(base.copy(
                    realMap = false, settings = ui.settings, linkLost = lost, localDevice = true,
                    canRequestLocalToilet = client.hasLiveChildSnapshot,
                    canLeaveLocalKids = !child,
                ), actions)
            }
        }
    }
}

@Composable
private fun ChoiceHeading(title: Int, body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun AudienceButton(label: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(label))
    }
}
