package app.kiloquest

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.ChoiceDialog
import app.kiloquest.ui.ConfirmDialog
import app.kiloquest.ui.InfoDialog
import app.kiloquest.ui.SettingDivider
import app.kiloquest.ui.SettingRow
import app.kiloquest.ui.SettingSwitch
import app.kiloquest.ui.SettingsSection
import app.kiloquest.ui.screenColumn

private enum class SettingsPage(val title: Int, val summary: Int = 0) {
    OVERVIEW(R.string.settings_title),
    ROUTE(R.string.settings_page_route, R.string.settings_summary_route),
    VOICE(R.string.settings_page_voice, R.string.settings_summary_voice),
    FAMILY(R.string.settings_page_family, R.string.settings_summary_family),
    DEVICES(R.string.settings_page_devices, R.string.settings_summary_devices),
    APPEARANCE(R.string.settings_page_appearance, R.string.settings_summary_appearance),
    DATA(R.string.settings_page_data, R.string.settings_summary_data),
    HELP(R.string.settings_page_help, R.string.settings_summary_help),
}

@Composable
private fun SettingsOverview(onSelect: (SettingsPage) -> Unit) {
    val items = SettingsPage.entries.filter { it != SettingsPage.OVERVIEW && it != SettingsPage.HELP }
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (page in items) SettingsDestination(page, onSelect)
    }
    SettingsDestination(SettingsPage.HELP, onSelect)
}

@Composable
private fun SettingsDestination(page: SettingsPage, onSelect: (SettingsPage) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().testTag("settings-menu-${page.name}")
                .clickable(role = Role.Button) { onSelect(page) }
                .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(page.title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(page.summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                painterResource(R.drawable.ic_arrow_back),
                contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(180f),
            )
        }
    }
}

internal const val PRIVACY_POLICY_URL = "https://kluth.github.io/RouteRPG/datenschutz/"

private enum class Dlg { NONE, CAMERAS, CORRIDOR, DAILY, THEME, AGE, PLAYERS, OFFLINE, RECENTS, MEMORY, RESET, PRIVACY, LICENSES, SERVER, POWER, STORAGE, VOICE_HELP, APP_ICON, NAMES, SELFTEST, DIAGNOSTIC_SESSION, VOICE_SERVER, VOICE_WARN }

/** Einstellungen: alles, was sich dauerhaft einstellen laesst, mit Abfragen vor dem Loeschen. */
@Composable
fun SettingsScreen(state: UiState, nav: NavController) {
    val ctx = LocalContext.current
    val s = state.settings
    val voiceProvider by VoiceCloudConfig.profiles.collectAsState()
    var dialog by rememberSaveable { mutableStateOf(Dlg.NONE) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(SettingsPage.OVERVIEW) }
    val pageState = rememberSaveableStateHolder()
    val sampleEligible = canOpenSampleTravel(state)
    var sampleOpen by remember(sampleEligible) { mutableStateOf(false) }
    fun goBack() {
        when {
            sampleOpen -> sampleOpen = false
            picker -> picker = false
            dialog != Dlg.NONE -> dialog = Dlg.NONE
            page != SettingsPage.OVERVIEW -> page = SettingsPage.OVERVIEW
            else -> nav.showSettings(false)
        }
    }
    BackHandler { goBack() }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) nav.setVoiceMode(true) }
    var voiceStatus by rememberSaveable { mutableStateOf(VoiceAnswers.Status.OK) }
    val micForCommands = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            voiceStatus = VoiceAnswers.status(ctx)
            if (voiceStatus == VoiceAnswers.Status.OK) nav.setVoiceCommands(true) else dialog = Dlg.VOICE_HELP
        } else { voiceStatus = VoiceAnswers.Status.NO_MIC; dialog = Dlg.VOICE_HELP }
    }
    val ctxForMic = androidx.compose.ui.platform.LocalContext.current

    if (sampleOpen && sampleEligible) {
        SampleTravelHelp { sampleOpen = false }
        return
    }

    if (picker) {
        app.kiloquest.ui.AvatarPicker(state.avatar, nav::setAvatar) { picker = false }
        return
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        pageState.SaveableStateProvider(page.name) {
            Column(
                Modifier.screenColumn().padding(16.dp).testTag("settings-page-${page.name}"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = ::goBack) {
                        val backLabel = if (page == SettingsPage.OVERVIEW) R.string.kids_back else R.string.settings_back_to_overview
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(backLabel))
                    }
                    Text(
                        stringResource(page.title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                }

                when (page) {
                    SettingsPage.OVERVIEW -> {
                        SettingsOverview(onSelect = { page = it })
                    }
                    SettingsPage.ROUTE -> {
                        SettingsSection(stringResource(R.string.settings_route_preferences)) {
                            SettingSwitch(stringResource(R.string.set_avoid_tolls), null, s.avoidTolls) { v -> nav.updateSettings { it.copy(avoidTolls = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_avoid_highways), null, s.avoidHighways) { v -> nav.updateSettings { it.copy(avoidHighways = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_avoid_ferries), null, s.avoidFerries) { v -> nav.updateSettings { it.copy(avoidFerries = v) } }
                        }
                        SettingsSection(stringResource(R.string.settings_driving_hints)) {
                            SettingSwitch(stringResource(R.string.set_lane_hints), null, s.laneHints) { v -> nav.updateSettings { it.copy(laneHints = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_speed_limit), null, s.showSpeedLimit) { v -> nav.updateSettings { it.copy(showSpeedLimit = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_overspeed), stringResource(R.string.set_overspeed_hint), s.overspeedWarning) { v -> nav.updateSettings { it.copy(overspeedWarning = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_detours), stringResource(R.string.set_detours_hint), s.detourSuggestions) { v -> nav.updateSettings { it.copy(detourSuggestions = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_weather), stringResource(R.string.set_weather_hint), s.weatherHints) { v -> nav.updateSettings { it.copy(weatherHints = v) } }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_cameras), stringResource(R.string.set_cameras_hint), value = stringResource(R.string.cameras_off)) { dialog = Dlg.CAMERAS }
                        }
                        SettingsSection(stringResource(R.string.settings_breaks_reminders)) {
                            SettingSwitch(stringResource(R.string.set_breaks), stringResource(R.string.set_breaks_hint), s.breakSuggestions) { v -> nav.updateSettings { it.copy(breakSuggestions = v) } }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_toilet_corridor), stringResource(R.string.set_toilet_corridor_hint), value = stringResource(R.string.corridor_km, s.toiletCorridorKm)) { dialog = Dlg.CORRIDOR }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_daily_hours), stringResource(R.string.set_daily_hours_hint), value = stringResource(R.string.daily_hours_value, s.dailyDriveHours)) { dialog = Dlg.DAILY }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_trip_reminders), stringResource(R.string.set_trip_reminders_hint), s.tripReminders) { v -> nav.updateSettings { it.copy(tripReminders = v) } }
                        }
                        SettingsSection(stringResource(R.string.settings_advanced)) {
                            SettingRow(stringResource(R.string.set_server), stringResource(if (ServerConfig.token.isBlank()) R.string.set_server_hint_missing else R.string.set_server_hint_ok)) { dialog = Dlg.SERVER }
                        }
                    }
                    SettingsPage.VOICE -> {
                        SettingsSection(stringResource(R.string.settings_voice_output)) {
                            SettingSwitch(stringResource(R.string.set_navi_voice), stringResource(R.string.set_navi_voice_hint), s.naviVoice) { v -> nav.updateSettings { it.copy(naviVoice = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_composed_nav), stringResource(R.string.set_composed_nav_hint), s.composedNavVoice) { v -> nav.updateSettings { it.copy(composedNavVoice = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_kilo_voice), stringResource(R.string.set_kilo_voice_hint), s.kiloVoice) { v -> nav.updateSettings { it.copy(kiloVoice = v) } }
                            if (FamilyVoicePolicy.allowCloud) {
                                SettingDivider()
                                val status = stringResource(if (voiceProvider.configured) R.string.set_server_hint_ok else R.string.set_server_hint_missing)
                                val note = if (voiceProvider.selected == VoiceProvider.ELEVENLABS) voiceProvider.elevenDescription
                                    else voiceProvider.customDescription
                                SettingRow(
                                    stringResource(R.string.set_voice_server),
                                    listOf(status, note).filter(String::isNotBlank).joinToString(" · "),
                                    value = stringResource(voiceProviderLabel(voiceProvider.selected)),
                                ) { if (!state.navigating) dialog = Dlg.VOICE_SERVER }
                                SettingDivider()
                                SettingSwitch(
                                    stringResource(R.string.set_cloud_voice), stringResource(R.string.set_cloud_voice_hint),
                                    s.cloudVoice, enabled = !state.navigating && (s.cloudVoice || voiceProvider.configured),
                                ) { v ->
                                    if (v) dialog = Dlg.VOICE_WARN else nav.updateSettings { it.copy(cloudVoice = false) }
                                }
                            } else {
                                SettingDivider()
                                Text(stringResource(R.string.voice_output_local_only), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        SettingsSection(stringResource(R.string.settings_voice_input)) {
                            SettingSwitch(stringResource(R.string.set_voice_commands), stringResource(R.string.set_voice_commands_hint), s.voiceCommands) { v ->
                                if (!v) nav.setVoiceCommands(false)
                                else {
                                    // Erst pruefen, warum es nicht gehen koennte, und das erklaeren (statt den Schalter stumm zurueckspringen zu lassen)
                                    voiceStatus = VoiceAnswers.status(ctxForMic)
                                    when (voiceStatus) {
                                        VoiceAnswers.Status.OK -> nav.setVoiceCommands(true)
                                        VoiceAnswers.Status.NO_MIC -> micForCommands.launch(android.Manifest.permission.RECORD_AUDIO)
                                        else -> dialog = Dlg.VOICE_HELP
                                    }
                                }
                            }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.voice_mode), stringResource(if (state.voiceAvailable) R.string.set_voice_hint else R.string.voice_unavailable), state.voiceMode, state.voiceAvailable) { on ->
                                if (!on) nav.setVoiceMode(false)
                                else if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) nav.setVoiceMode(true)
                                else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    }
                    SettingsPage.FAMILY -> {
                        SettingsSection(stringResource(R.string.settings_players_group)) {
                            SettingRow(stringResource(R.string.kids_age), value = stringResource(ageLabel(state.ageBand))) { dialog = Dlg.AGE }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_players), value = state.players.toString()) { dialog = Dlg.PLAYERS }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_names), value = s.playerNames.filter { it.isNotBlank() }.joinToString(", ").ifBlank { stringResource(R.string.set_names_none) }) { dialog = Dlg.NAMES }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_avatar), value = state.avatar) { picker = true }
                        }
                        SettingsSection(stringResource(R.string.settings_kids_view)) {
                            SettingSwitch(stringResource(R.string.set_live_quests), stringResource(R.string.set_live_quests_hint), s.liveQuests) { v -> nav.updateSettings { it.copy(liveQuests = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_calm_view), stringResource(R.string.set_calm_view_hint), s.calmView) { v -> nav.updateSettings { it.copy(calmView = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.kids_sickness_mode), stringResource(R.string.set_sickness_hint), state.sicknessMode, onChange = nav::setSicknessMode)
                        }
                        SettingsSection(stringResource(R.string.settings_photos_group)) {
                            SettingSwitch(stringResource(R.string.set_photo_prompts), stringResource(R.string.set_photo_prompts_hint), s.photoPrompts) { v -> nav.updateSettings { it.copy(photoPrompts = v) } }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_photos_gallery), stringResource(R.string.set_photos_gallery_hint), s.photosToGallery) { v -> nav.updateSettings { it.copy(photosToGallery = v) } }
                        }
                    }
                    SettingsPage.DEVICES -> {
                        SettingsSection(stringResource(R.string.sec_devices)) {
                            SettingRow(stringResource(R.string.set_pair), stringResource(R.string.set_pair_hint)) { nav.showSettings(false); nav.showParent(true) }
                        }
                        SettingsSection(stringResource(R.string.settings_android_auto)) {
                            SettingSwitch(stringResource(R.string.car_simple_map), stringResource(R.string.car_simple_map_hint), state.carSimpleMap, onChange = nav::setCarSimpleMap)
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_car_games), stringResource(R.string.set_car_games_hint), s.carParkedGames) { v -> nav.updateSettings { it.copy(carParkedGames = v) } }
                        }
                    }
                    SettingsPage.APPEARANCE -> {
                        SettingsSection(stringResource(R.string.sec_display)) {
                            SettingRow(
                                stringResource(R.string.set_theme),
                                value = stringResource(themeLabel(s.theme)),
                            ) { dialog = Dlg.THEME }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_app_icon), stringResource(R.string.set_app_icon_hint), value = stringResource(AppIcon.current(ctx).labelRes)) { dialog = Dlg.APP_ICON }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_dyn_icons), stringResource(R.string.set_dyn_icons_hint), s.dynamicNotifIcons) { v -> nav.updateSettings { it.copy(dynamicNotifIcons = v) } }
                        }
                        SettingsSection(stringResource(R.string.settings_power_group)) {
                            SettingRow(stringResource(R.string.set_power), stringResource(R.string.set_power_hint), value = stringResource(powerLabel(s.powerSaver))) { dialog = Dlg.POWER }
                            SettingDivider()
                            SettingSwitch(stringResource(R.string.set_keep_screen), null, s.keepScreenOn) { v -> nav.updateSettings { it.copy(keepScreenOn = v) } }
                        }
                    }
                    SettingsPage.DATA -> {
                        SettingsSection(stringResource(R.string.settings_storage_group)) {
                            SettingRow(stringResource(R.string.set_storage), stringResource(R.string.set_storage_hint)) { dialog = Dlg.STORAGE }
                            SettingDivider()
                            SettingRow(stringResource(R.string.pkg_clear), stringResource(R.string.set_offline_hint), destructive = true) { dialog = Dlg.OFFLINE }
                        }
                        SettingsSection(stringResource(R.string.settings_privacy_export)) {
                            SettingRow(stringResource(R.string.set_privacy)) { dialog = Dlg.PRIVACY }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_export), stringResource(R.string.set_export_hint)) {
                                val zip = DataExport.build(ctx, state.diary)
                                val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", zip)
                                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip")
                                    .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                ctx.startActivity(android.content.Intent.createChooser(send, ctx.getString(R.string.set_export)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                        SettingsSection(stringResource(R.string.settings_reset_group)) {
                            SettingRow(stringResource(R.string.set_clear_recents), destructive = true) { dialog = Dlg.RECENTS }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_reset_memory), stringResource(R.string.set_reset_memory_hint), destructive = true) { dialog = Dlg.MEMORY }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_reset_all), destructive = true) { dialog = Dlg.RESET }
                        }
                    }
                    SettingsPage.HELP -> {
                        if (sampleEligible) {
                            SettingsSection(stringResource(R.string.sample_trip_section)) {
                                SettingRow(stringResource(R.string.sample_trip_title), stringResource(R.string.sample_trip_hint)) {
                                    if (canOpenSampleTravel(nav.state.value)) sampleOpen = true
                                }
                            }
                        }
                        SettingsSection(stringResource(R.string.settings_diagnostics)) {
                            SettingRow(stringResource(R.string.set_selftest), stringResource(R.string.set_selftest_hint)) { dialog = Dlg.SELFTEST }
                            if (isDiagnosticBuild && !state.navigating &&
                                (ctx.applicationContext as? KiloQuestApp)?.canRecordDiagnostics() == true) {
                                SettingDivider()
                                SettingRow(stringResource(R.string.diag_title)) { dialog = Dlg.DIAGNOSTIC_SESSION }
                            }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_version), value = versionName(ctx)) { }
                            SettingDivider()
                            SettingRow(stringResource(R.string.set_licenses), stringResource(R.string.set_licenses_hint)) { dialog = Dlg.LICENSES }
                        }
                    }
                }
            }
        }
    }

    val cancel = stringResource(R.string.dlg_cancel)
    val close = stringResource(R.string.dlg_close)
    when (dialog) {
        Dlg.NONE -> Unit
        Dlg.DIAGNOSTIC_SESSION -> (ctx.applicationContext as? KiloQuestApp)?.let {
            DiagnosticDialog(it, !state.navigating) { dialog = Dlg.NONE }
        }.let { Unit }
        Dlg.CORRIDOR -> ChoiceDialog(
            stringResource(R.string.set_toilet_corridor),
            listOf(
                Triple(1, stringResource(R.string.corridor_km, 1), stringResource(R.string.corridor_1_hint)),
                Triple(2, stringResource(R.string.corridor_km, 2), stringResource(R.string.corridor_2_hint)),
                Triple(4, stringResource(R.string.corridor_km, 4), stringResource(R.string.corridor_4_hint)),
            ),
            s.toiletCorridorKm, { v -> nav.updateSettings { it.copy(toiletCorridorKm = v) } }, { dialog = Dlg.NONE }, close,
        )
        Dlg.DAILY -> ChoiceDialog(
            stringResource(R.string.set_daily_hours),
            listOf(
                Triple(4, stringResource(R.string.daily_hours_value, 4), stringResource(R.string.daily_4_hint)),
                Triple(6, stringResource(R.string.daily_hours_value, 6), stringResource(R.string.daily_6_hint)),
                Triple(8, stringResource(R.string.daily_hours_value, 8), stringResource(R.string.daily_8_hint)),
                Triple(10, stringResource(R.string.daily_hours_value, 10), stringResource(R.string.daily_10_hint)),
            ),
            s.dailyDriveHours, { v -> nav.updateSettings { it.copy(dailyDriveHours = v) } }, { dialog = Dlg.NONE }, close,
        )
        Dlg.THEME -> ChoiceDialog(
            stringResource(R.string.set_theme),
            ThemeMode.entries.map { Triple(it, stringResource(themeLabel(it)), null) },
            s.theme, { v -> nav.updateSettings { it.copy(theme = v) } }, { dialog = Dlg.NONE }, close,
        )
        Dlg.AGE -> ChoiceDialog(
            stringResource(R.string.kids_age),
            AgeBand.entries.map { Triple(it, stringResource(ageLabel(it)), stringResource(ageHint(it))) },
            state.ageBand, nav::setAgeBand, { dialog = Dlg.NONE }, close,
        )
        Dlg.PLAYERS -> ChoiceDialog(
            stringResource(R.string.set_players),
            (1..4).map { Triple(it, it.toString(), if (it == 1) stringResource(R.string.set_players_hint) else null) },
            state.players, nav::setPlayers, { dialog = Dlg.NONE }, close,
        )
        Dlg.OFFLINE -> ConfirmDialog(stringResource(R.string.pkg_clear), stringResource(R.string.dlg_offline_msg), stringResource(R.string.dlg_delete), cancel, onConfirm = nav::clearOfflineMaps, onDismiss = { dialog = Dlg.NONE })
        Dlg.RECENTS -> ConfirmDialog(stringResource(R.string.set_clear_recents), stringResource(R.string.dlg_recents_msg), stringResource(R.string.dlg_delete), cancel, onConfirm = nav::clearRecents, onDismiss = { dialog = Dlg.NONE })
        Dlg.MEMORY -> ConfirmDialog(stringResource(R.string.set_reset_memory), stringResource(R.string.dlg_memory_msg), stringResource(R.string.dlg_reset), cancel, onConfirm = nav::resetQuestMemory, onDismiss = { dialog = Dlg.NONE })
        Dlg.RESET -> ConfirmDialog(stringResource(R.string.set_reset_all), stringResource(R.string.dlg_reset_msg), stringResource(R.string.dlg_reset), cancel, onConfirm = nav::resetSettings, onDismiss = { dialog = Dlg.NONE })
        Dlg.CAMERAS -> {
            val banned = stringResource(R.string.cameras_status_banned)
            val restricted = stringResource(R.string.cameras_status_restricted)
            val unclear = stringResource(R.string.cameras_status_unclear)
            val rules = app.kiloquest.nav.CameraPolicy.rules.joinToString("\n") { r ->
                java.util.Locale("", r.country).getDisplayCountry(java.util.Locale.getDefault()) + ": " + when (r.status) {
                    app.kiloquest.nav.LegalStatus.BANNED -> banned
                    app.kiloquest.nav.LegalStatus.RESTRICTED -> restricted
                    app.kiloquest.nav.LegalStatus.UNCLEAR -> unclear
                }
            }
            InfoDialog(stringResource(R.string.set_cameras), stringResource(R.string.cameras_info) + "\n\n" + rules, close) { dialog = Dlg.NONE }
        }
        Dlg.VOICE_HELP -> {
            val st = voiceStatus
            val msg = when (st) {
                VoiceAnswers.Status.OLD_ANDROID -> R.string.voice_help_old
                VoiceAnswers.Status.NO_ON_DEVICE -> R.string.voice_help_pack
                VoiceAnswers.Status.NO_MIC -> R.string.voice_help_mic
                VoiceAnswers.Status.OK -> R.string.voice_help_ok
            }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = Dlg.NONE },
                title = { Text(stringResource(R.string.set_voice_commands)) },
                text = { Text(stringResource(msg), style = MaterialTheme.typography.bodyMedium) },
                confirmButton = {
                    if (st == VoiceAnswers.Status.NO_ON_DEVICE || st == VoiceAnswers.Status.NO_MIC) {
                        androidx.compose.material3.TextButton(onClick = {
                            dialog = Dlg.NONE
                            val i = if (st == VoiceAnswers.Status.NO_MIC) android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null))
                            else android.content.Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)
                            runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { Text(stringResource(if (st == VoiceAnswers.Status.NO_MIC) R.string.voice_help_open_app else R.string.voice_help_open_voice)) }
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(close) }
                },
            )
        }
        Dlg.APP_ICON -> {
            var chosen by rememberSaveable { mutableStateOf(AppIcon.current(ctx).name) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = Dlg.NONE },
                title = { Text(stringResource(R.string.set_app_icon)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.app_icon_info), style = MaterialTheme.typography.bodySmall)
                        AppIcon.Variant.entries.forEach { v ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = androidx.compose.ui.semantics.Role.RadioButton) { chosen = v.name },
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                androidx.compose.material3.RadioButton(selected = chosen == v.name, onClick = null)
                                androidx.compose.foundation.Image(painterResource(v.previewRes), contentDescription = null, modifier = Modifier.size(48.dp))
                                Text(stringResource(v.labelRes), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { AppIcon.apply(ctx, AppIcon.Variant.valueOf(chosen)); dialog = Dlg.NONE }) { Text(stringResource(R.string.dlg_save)) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(cancel) } },
            )
        }
        Dlg.VOICE_WARN -> androidx.compose.material3.AlertDialog(
            onDismissRequest = { dialog = Dlg.NONE },
            title = { Text(stringResource(R.string.voice_warn_title)) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(if (VoiceCloudConfig.current.selected == VoiceProvider.ELEVENLABS)
                    R.string.voice_warn_eleven else R.string.voice_warn_text), style = MaterialTheme.typography.bodyMedium)
            } },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { if (!state.navigating && VoiceCloudConfig.configured) nav.updateSettings { it.copy(cloudVoice = true) }; dialog = Dlg.NONE }) { Text(stringResource(R.string.voice_warn_allow), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(cancel) } },
        )
        Dlg.VOICE_SERVER -> VoiceProviderDialog(
            initial = VoiceCloudConfig.current,
            save = { provider, address, secret, description ->
                if (state.navigating) VoiceSave.INVALID
                else {
                    val prefs = ctx.getSharedPreferences("kq", android.content.Context.MODE_PRIVATE)
                    val result = VoiceCloudConfig.save(prefs, provider, address, secret, description)
                    if (result == VoiceSave.RECONSENT) nav.updateSettings { it.copy(cloudVoice = false) }
                    result
                }
            },
            dismiss = { dialog = Dlg.NONE },
        )
        Dlg.POWER -> ChoiceDialog(
            stringResource(R.string.set_power),
            app.kiloquest.nav.PowerSaverMode.entries.map { Triple(it, stringResource(powerLabel(it)), stringResource(powerHint(it))) },
            s.powerSaver, { v -> nav.updateSettings { it.copy(powerSaver = v) } }, { dialog = Dlg.NONE }, close,
        )
        Dlg.STORAGE -> {
            var usage by rememberSaveable { mutableStateOf(0) }
            val u = remember(usage) { StorageScanner.measure(ctx) }
            val fmt = app.kiloquest.nav.StorageUsage.Companion::format
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = Dlg.NONE },
                title = { Text(stringResource(R.string.set_storage)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.storage_photos, fmt(u.photosBytes)))
                        Text(stringResource(R.string.storage_offline, fmt(u.offlineBytes)))
                        Text(stringResource(R.string.storage_cache, fmt(u.cacheBytes)))
                        if (u.warn) Text(stringResource(R.string.storage_warn), color = MaterialTheme.colorScheme.error)
                    }
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { StorageScanner.clearCache(ctx); usage++ }) { Text(stringResource(R.string.storage_clear_cache)) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(close) } },
            )
        }
        Dlg.SERVER -> {
            val prefs = ctx.getSharedPreferences("kq", android.content.Context.MODE_PRIVATE)
            var url by rememberSaveable { mutableStateOf(ServerConfig.url) }
            var token by rememberSaveable { mutableStateOf("") }
            var bad by rememberSaveable { mutableStateOf(false) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = Dlg.NONE },
                title = { Text(stringResource(R.string.set_server)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.set_server_info), style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.OutlinedTextField(url, { url = it; bad = false }, singleLine = true, label = { Text(stringResource(R.string.set_server_url)) }, isError = bad, supportingText = { if (bad) Text(stringResource(R.string.set_server_https)) })
                        androidx.compose.material3.OutlinedTextField(
                            token, { token = it }, singleLine = true, label = { Text(stringResource(R.string.set_server_token)) },
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                        )
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        // leeres Tokenfeld = bisherigen Token behalten
                        if (ServerConfig.save(prefs, url, token)) dialog = Dlg.NONE else bad = true
                    }) { Text(stringResource(R.string.dlg_save)) }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(cancel) } },
            )
        }
        Dlg.SELFTEST -> {
            val checks = remember { SelfTest.run(ctx, state) }
            val ok = stringResource(R.string.st_ok); val warn = stringResource(R.string.st_warn); val fail = stringResource(R.string.st_fail)
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = Dlg.NONE },
                title = { Text(stringResource(R.string.set_selftest)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        checks.forEach { c ->
                            // Nicht nur Farbe: Symbol und Wort
                            val mark = when (c.level) { CheckLevel.OK -> "✓ $ok"; CheckLevel.WARN -> "! $warn"; CheckLevel.FAIL -> "✗ $fail" }
                            Column {
                                Text(stringResource(c.titleRes) + " – " + mark, style = MaterialTheme.typography.titleSmall)
                                if (c.level != CheckLevel.OK) Text(stringResource(c.hintRes), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(close) } },
            )
        }
        Dlg.NAMES -> {
            val names = remember { mutableStateListOf(*Array(4) { s.playerNames.getOrNull(it).orEmpty() }) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { dialog = Dlg.NONE },
                title = { Text(stringResource(R.string.set_names)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.set_names_info), style = MaterialTheme.typography.bodyMedium)
                        for (i in 0 until 4) androidx.compose.material3.OutlinedTextField(
                            names[i], { names[i] = it.take(AppSettings.MAX_NAME) }, singleLine = true,
                            label = { Text(stringResource(R.string.kids_player, i + 1)) },
                        )
                    }
                },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { nav.updateSettings { it.copy(playerNames = AppSettings.cleanNames(names.toList())) }; dialog = Dlg.NONE }) { Text(stringResource(R.string.dlg_save)) } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { dialog = Dlg.NONE }) { Text(cancel) } },
            )
        }
        Dlg.PRIVACY -> {
            val uriHandler = LocalUriHandler.current
            InfoDialog(
                stringResource(R.string.set_privacy),
                stringResource(R.string.privacy_text),
                close,
                extraAction = {
                    androidx.compose.material3.TextButton(onClick = {
                        try {
                            uriHandler.openUri(PRIVACY_POLICY_URL)
                        } catch (_: IllegalArgumentException) {
                            android.widget.Toast.makeText(ctx, R.string.privacy_browser_unavailable, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }) { Text(stringResource(R.string.privacy_open_browser)) }
                },
            ) { dialog = Dlg.NONE }
        }
        Dlg.LICENSES -> InfoDialog(stringResource(R.string.set_licenses), stringResource(R.string.licenses_text), close) { dialog = Dlg.NONE }
    }
}

private fun powerLabel(m: app.kiloquest.nav.PowerSaverMode) = when (m) {
    app.kiloquest.nav.PowerSaverMode.AUTO -> R.string.power_auto
    app.kiloquest.nav.PowerSaverMode.ON -> R.string.power_on
    app.kiloquest.nav.PowerSaverMode.OFF -> R.string.power_off
}

private fun powerHint(m: app.kiloquest.nav.PowerSaverMode) = when (m) {
    app.kiloquest.nav.PowerSaverMode.AUTO -> R.string.power_auto_hint
    app.kiloquest.nav.PowerSaverMode.ON -> R.string.power_on_hint
    app.kiloquest.nav.PowerSaverMode.OFF -> R.string.power_off_hint
}

private fun themeLabel(t: ThemeMode) = when (t) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}

private fun ageLabel(a: AgeBand) = when (a) {
    AgeBand.MINI -> R.string.age_mini
    AgeBand.EXPLORER -> R.string.age_explorer
    AgeBand.PRO -> R.string.age_pro
}

private fun ageHint(a: AgeBand) = when (a) {
    AgeBand.MINI -> R.string.age_mini_hint
    AgeBand.EXPLORER -> R.string.age_explorer_hint
    AgeBand.PRO -> R.string.age_pro_hint
}

private fun versionName(ctx: android.content.Context): String =
    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
