package app.kiloquest

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.kiloquest.game.AgeBand
import app.kiloquest.game.Quest
import app.kiloquest.game.QuestKind
import app.kiloquest.game.QuestType
import app.kiloquest.nav.GuidanceState
import app.kiloquest.nav.Lane
import app.kiloquest.nav.LaneGuidance
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Maneuver
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.Place
import app.kiloquest.ui.KiloQuestTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Layout-Pruefung ohne Geraet: rendert die Oberflaeche in verschiedenen Fenstergroessen und schreibt PNGs nach
 * `app/build/layout-shots/` (nur Ansicht, keine Pruefung der Pixel). Karte wird durch eine graue Flaeche ersetzt.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class LayoutShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val route = Route(
        Polyline(listOf(LatLon(51.43, 6.76), LatLon(51.44, 6.77), LatLon(51.5, 6.9))),
        listOf(Maneuver(10, "Rechts abbiegen", null, null, listOf("Hauptstraße"), 800.0, 100.0)),
        lengthMeters = 143_000.0, durationSeconds = 6720.0,
    )
    private val quest = Quest("quiz", "quest_quiz_reindeer", QuestType.QUIZ, 0.0, QuestKind.CHOICE, listOf("quest_quiz_reindeer_opt1", "quest_quiz_reindeer_opt2", "quest_quiz_reindeer_opt3"), 0)

    private val driving = UiState(
        route = route, navigating = true, speedLimit = 80, speedKmh = 92, overspeed = true,
        guidance = GuidanceState(0.0, 0.0, false, 0, 800.0, 143_000.0, false),
        lanes = LaneGuidance(800.0, listOf(Lane(listOf("straight"), false, false), Lane(listOf("right"), true, true), Lane(listOf("right"), true, true))),
    )
    private val preview = UiState(route = route, navigating = false)
    private val kids = UiState(quest = quest, route = route, kidsScreen = true, ageBand = AgeBand.EXPLORER, points = 40, stickers = 1, questsDone = 3, questsTotal = 25, album = setOf("fox", "owl"), plan = listOf(quest, quest.copy(textKey = "quest_windmill", kind = QuestKind.CHECK, optionKeys = emptyList())))

    private val mini = UiState(
        quest = Quest("windmill", "quest_windmill", QuestType.SPOTTING, 0.0), route = route, kidsScreen = true, ageBand = AgeBand.MINI,
        questsDone = 3, questsTotal = 5, album = setOf("fox", "owl", "moose"),
    )
    private val miniChoice = mini.copy(quest = quest)
    private val toiletDrive = driving.copy(
        toilet = ToiletState(ToiletPhase.HEADING, "Raststätte Hünxe", 240.0, 3200.0),
    )

    private val driveNoToilet = driving
    private val miniAlarm = mini.copy(toilet = ToiletState(ToiletPhase.HEADING, "Raststätte", 240.0, 3200.0))

    // Kurvige Test-Route (ca. 9 km) fuer die Karte der Kinder
    private val curvy: List<LatLon> = (0..60).map { i ->
        val t = i / 60.0
        LatLon(51.43 + t * 0.07, 6.76 + t * 0.09 + 0.012 * Math.sin(t * 9))
    }
    private val mapRoute = Route(Polyline(curvy), emptyList(), lengthMeters = Polyline(curvy).lengthMeters, durationSeconds = 900.0)
    private val withMap = kids.copy(
        route = mapRoute, position = curvy[24], bearing = 50f, avatar = "🚀", realMap = false,
        guidance = GuidanceState(Polyline(curvy).cumulative[24], 0.0, false, 0, 0.0, mapRoute.lengthMeters - Polyline(curvy).cumulative[24], false),
        destination = Place("Ziel", curvy.last()),
    )

    private fun shot(name: String, w: Int, h: Int, dark: Boolean = false, state: () -> UiState, screen: Boolean = false, custom: (@androidx.compose.runtime.Composable (UiState) -> Unit)? = null, customVm: (@androidx.compose.runtime.Composable (UiState, NavController) -> Unit)? = null) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fake = object : KidsActions {
            override fun answerQuest(choice: Int?) {}
            override fun skipQuest() {}
            override fun dismissFeedback() {}
            override fun showKids(show: Boolean) {}
            override fun requestToilet() {}
            override fun setAvatar(emoji: String) {}
            override fun setRealMap(on: Boolean) {}
        }
        val vm by lazy { NavController(app) }
        rule.setContent {
            KiloQuestTheme(dark = dark) {
                Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF2B3036) else Color(0xFFE5E1D6))) {
                    if (customVm != null) customVm(state(), vm) else if (custom != null) custom(state()) else if (screen) KidsScreen(state(), fake) else AppOverlays(state(), vm)
                }
            }
        }
        rule.waitForIdle()
        // Direkt zeichnen statt PixelCopy (in Robolectric nicht verfuegbar)
        val decor = rule.activity.window.decorView
        val dm = rule.activity.resources.displayMetrics
        decor.measure(android.view.View.MeasureSpec.makeMeasureSpec(dm.widthPixels, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(dm.heightPixels, android.view.View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val bmp = android.graphics.Bitmap.createBitmap(dm.widthPixels, dm.heightPixels, android.graphics.Bitmap.Config.ARGB_8888)
        decor.draw(android.graphics.Canvas(bmp))
        val dir = File("build/layout-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val noKids = object : KidsActions {
        override fun answerQuest(choice: Int?) {}
        override fun skipQuest() {}
        override fun dismissFeedback() {}
        override fun showKids(show: Boolean) {}
        override fun requestToilet() {}
        override fun setAvatar(emoji: String) {}
        override fun setRealMap(on: Boolean) {}
    }
    private val miniDone = mini.copy(quest = null, feedback = app.kiloquest.QuestFeedback(true, 10, null), newSticker = app.kiloquest.game.StickerBook.ALL[2], points = 30)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniDoneShot() = shot("mini-done-390x844", 390, 844, state = { miniDone }, screen = true)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniIdleShot() = shot("mini-idle-390x844", 390, 844, state = { mini.copy(quest = null) }, screen = true)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniCalmShot() = shot("mini-calm-390x844", 390, 844, state = { mini.copy(navigating = true, curvy = true) }, screen = true)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniMoreShot() = shot("mini-more-390x844", 390, 844, state = { mini }, custom = { s ->
        androidx.compose.material3.Surface(color = app.kiloquest.ui.kids.KidsPalette.style(AgeBand.MINI, false).bg) {
            app.kiloquest.ui.kids.KidsMore(s, noKids, app.kiloquest.ui.kids.KidsPalette.style(AgeBand.MINI, false), {}, {}, {})
        }
    })
    @Config(qualifiers = "w390dp-h844dp-port-night-xxhdpi")
    @Test fun miniLinkLostShot() = shot("mini-linklost-390x844", 390, 844, state = { mini.copy(linkLost = true, remote = true) }, screen = true)

    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun explorerPlatesShot() = shot("explorer-plates-390x844", 390, 844, state = { mini }, custom = { _ ->
        val st = app.kiloquest.ui.kids.KidsPalette.style(AgeBand.EXPLORER, false)
        androidx.compose.material3.Surface(color = st.bg) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                app.kiloquest.ui.kids.PlatesSection(st)
            }
        }
    })

    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun albumShot() = shot("album-390x500", 390, 500, state = { mini }, custom = { _ ->
        androidx.compose.material3.Surface(color = app.kiloquest.ui.kids.KidsPalette.style(AgeBand.MINI, false).bg) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp)) {
                app.kiloquest.ui.StickerGrid(app.kiloquest.game.StickerBook.ALL, app.kiloquest.game.StickerBook.ALL.map { it.id }.toSet(), size = 72.dp)
            }
        }
    })

    @Config(qualifiers = "w390dp-h400dp-port-notnight-xxhdpi")
    @Test fun stopDataShot() = shot("stopdata-390x400", 390, 400, state = { mini }, custom = { _ ->
        androidx.compose.material3.Surface {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp)) {
                androidx.compose.material3.Text("Rastplatz Eifelblick (mit Spielplatz)", style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                app.kiloquest.ui.StopDataLines(3, false, 1_700_000_000_000, 1_699_990_000_000, false, "2026-11-02", nowMs = 1_700_000_300_000)
            }
        }
    })

    @Test fun miniDarkShot() = shot("mini-dark-390x844", 390, 844, dark = true, state = { mini }, screen = true)

    @Config(qualifiers = "w360dp-h780dp-port-notnight-xxhdpi")
    @Test fun driveSmallPortrait() = shot("drive-360x780", 360, 780, state = { driving })
    @Config(qualifiers = "w360dp-h780dp-port-night-xxhdpi")
    @Test fun driveSmallPortraitDark() = shot("drive-360x780-dark", 360, 780, dark = true, state = { driving })
    @Config(qualifiers = "w780dp-h360dp-land-notnight-xxhdpi")
    @Test fun driveLandscapePhone() = shot("drive-780x360", 780, 360, state = { driving })
    @Config(qualifiers = "w1000dp-h640dp-land-notnight-xxhdpi")
    @Test fun driveTablet() = shot("drive-1000x640", 1000, 640, state = { driving })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun previewPortrait() = shot("preview-390x844", 390, 844, state = { preview })
    @Config(qualifiers = "w1000dp-h640dp-land-notnight-xxhdpi")
    @Test fun previewTablet() = shot("preview-1000x640", 1000, 640, state = { preview })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun searchPortrait() = shot("search-390x844", 390, 844, state = { UiState() })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun kidsPortrait() = shot("kids-390x844", 390, 844, state = { kids }, screen = true)
    @Config(qualifiers = "w1000dp-h640dp-land-notnight-xxhdpi")
    @Test fun kidsTablet() = shot("kids-1000x640", 1000, 640, state = { kids }, screen = true)

    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniYes() = shot("mini-yes-390x844", 390, 844, state = { mini }, screen = true)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniChoiceShot() = shot("mini-choice-390x844", 390, 844, state = { miniChoice }, screen = true)
    @Config(qualifiers = "w1000dp-h640dp-land-notnight-xxhdpi")
    @Test fun miniTablet() = shot("mini-1000x640", 1000, 640, state = { mini }, screen = true)
    @Config(qualifiers = "w360dp-h780dp-port-notnight-xxhdpi")
    @Test fun toiletPortrait() = shot("toilet-360x780", 360, 780, state = { toiletDrive })
    @Config(qualifiers = "w780dp-h360dp-land-notnight-xxhdpi")
    @Test fun toiletLandscape() = shot("toilet-780x360", 780, 360, state = { toiletDrive })

    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniAlarmShot() = shot("mini-alarm-390x844", 390, 844, state = { miniAlarm }, screen = true)

    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun kidsWithMap() = shot("kids-map-390x844", 390, 844, state = { withMap }, screen = true)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun miniWithMap() = shot("mini-map-390x844", 390, 844, state = { withMap.copy(ageBand = AgeBand.MINI, quest = mini.quest) }, screen = true)
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun mapFullShot() = shot("map-full-390x844", 390, 844, state = { withMap }, custom = { s -> app.kiloquest.ui.KidMapFull(s, {}, {}) })
    @Config(qualifiers = "w1000dp-h640dp-land-notnight-xxhdpi")
    @Test fun mapFullTablet() = shot("map-full-1000x640", 1000, 640, state = { withMap }, custom = { s -> app.kiloquest.ui.KidMapFull(s, {}, {}) })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun avatarPickerShot() = shot("avatar-390x844", 390, 844, state = { withMap }, custom = { s -> app.kiloquest.ui.AvatarPicker(s.avatar, {}, {}) })

    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun poseCarEast() = shot("pose-car-east", 390, 500, state = { withMap.copy(avatar = "🚗", bearing = 90f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun poseCarWest() = shot("pose-car-west", 390, 500, state = { withMap.copy(avatar = "🚗", bearing = 270f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun poseRocketNorth() = shot("pose-rocket-north", 390, 500, state = { withMap.copy(avatar = "🚀", bearing = 0f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun poseRocketSouthEast() = shot("pose-rocket-se", 390, 500, state = { withMap.copy(avatar = "🚀", bearing = 135f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })

    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun fig3dSedanEast() = shot("fig-sedan-east", 390, 500, state = { withMap.copy(avatar = "🚗", bearing = 90f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun fig3dFiretruckNorth() = shot("fig-firetruck-north", 390, 500, state = { withMap.copy(avatar = "🚒", bearing = 0f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun fig3dBoatSouthWest() = shot("fig-sailboat-sw", 390, 500, state = { withMap.copy(avatar = "⛵", bearing = 225f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun fig3dRocketNE() = shot("fig-rocket-ne", 390, 500, state = { withMap.copy(avatar = "🚀", bearing = 45f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun avatarPickerVehicles() = shot("avatar-vehicles-390x844", 390, 844, state = { withMap.copy(avatar = "🚜") }, custom = { s -> app.kiloquest.ui.AvatarPicker(s.avatar, {}, {}) })

    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun walkerCatEast() = shot("walk-cat-east", 390, 500, state = { withMap.copy(avatar = "🐱", bearing = 90f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun walkerRobotNorth() = shot("walk-robot-north", 390, 500, state = { withMap.copy(avatar = "🤖", bearing = 0f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun walkerKnightWest() = shot("walk-knight-west", 390, 500, state = { withMap.copy(avatar = "🤴", bearing = 270f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi")
    @Test fun walkerElephantSE() = shot("walk-elephant-se", 390, 500, state = { withMap.copy(avatar = "🐘", bearing = 135f) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun avatarPickerHeroes() = shot("avatar-heroes-390x844", 390, 844, state = { withMap.copy(avatar = "🦸") }, custom = { s ->
        // Kategorie Helden vorwaehlen: der Picker waehlt die Kategorie der aktuellen Figur
        app.kiloquest.ui.AvatarPicker(s.avatar, {}, {})
    })
    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun avatarPickerAnimals() = shot("avatar-animals-390x844", 390, 844, state = { withMap.copy(avatar = "🐱") }, custom = { s -> app.kiloquest.ui.AvatarPicker(s.avatar, {}, {}) })

    @Config(qualifiers = "w390dp-h1400dp-port-notnight-xxhdpi")
    @Test fun settingsLong() = shot("settings-390", 390, 1400, state = { UiState(ageBand = AgeBand.EXPLORER, players = 2, avatar = "🚜") }, customVm = { s, vm -> SettingsScreen(s, vm) })
    @Config(qualifiers = "w390dp-h1400dp-port-night-xxhdpi")
    @Test fun settingsDark() = shot("settings-390-dark", 390, 1400, dark = true, state = { UiState(ageBand = AgeBand.MINI, players = 1) }, customVm = { s, vm -> SettingsScreen(s, vm) })
    @Config(qualifiers = "w1000dp-h640dp-land-notnight-xxhdpi")
    @Test fun settingsTablet() = shot("settings-1000x640", 1000, 640, state = { UiState() }, customVm = { s, vm -> SettingsScreen(s, vm) })

    private fun mapOf(name: String, avatar: String, bearing: Float) = shot(name, 390, 500, state = { withMap.copy(avatar = avatar, bearing = bearing) }, custom = { s -> app.kiloquest.ui.KidMap(s, app.kiloquest.ui.MapMode.FOLLOW, Modifier.fillMaxSize()) })
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi") @Test fun an2East() = mapOf("new-an2-east", "✈️", 90f)
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi") @Test fun an2North() = mapOf("new-an2-north", "✈️", 0f)
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi") @Test fun toyEast() = mapOf("new-toy-east", "🛩️", 90f)
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi") @Test fun toyNorth() = mapOf("new-toy-north", "🛩️", 0f)
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi") @Test fun heroEast() = mapOf("new-hero-east", "🦸", 90f)
    @Config(qualifiers = "w390dp-h500dp-port-notnight-xxhdpi") @Test fun ninjaSouth() = mapOf("new-ninja-south", "🥷", 180f)

    // Beifahrer-Geraet (Status-Karten; der Bildschirm selbst braucht die echte App-Klasse)
    private val driveDto = app.kiloquest.link.DriveDto("Rovaniemi", 3_000_000.0, 1_234_500.0, 41_300.0, 85, 80, "DK", "Rechts abbiegen auf Hauptstraße", 450.0)

    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun copilotDashboard() = shot("copilot-390x844", 390, 844, state = { UiState() }, custom = { _ ->
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxSize().padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        ) {
            androidx.compose.material3.Text("Beifahrer-Menü", style = androidx.compose.material3.MaterialTheme.typography.headlineMedium)
            app.kiloquest.link.DriveCard(driveDto)
            app.kiloquest.link.KidsStatusCard(40, 2, 3, 25, "Welches Tier zieht in Lappland den Schlitten?")
        }
    })

    @Config(qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
    @Test fun copilotNoTrip() = shot("copilot-notrip-390x844", 390, 844, state = { UiState() }, custom = { _ ->
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            app.kiloquest.link.DriveCard(null)
            app.kiloquest.link.KidsStatusCard(0, 0, 0, 0, null)
        }
    })
}
