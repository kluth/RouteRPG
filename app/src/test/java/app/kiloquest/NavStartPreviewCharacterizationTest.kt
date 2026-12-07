package app.kiloquest

import android.app.Application
import android.os.SystemClock
import app.kiloquest.nav.DiaryKind
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.nav.haversine
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowSystemClock

/** Characterization only: inject a published preview; exercise real start with transport disabled. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class NavStartPreviewCharacterizationTest {
    private val point = LatLon(12.0, 31.0)
    private val destination = LatLon(12.1, 31.1)

    @Test fun noRouteDoesNotRunStartEffectsEvenWithFreshFix() =
        verify(null, fix(point, 1), true, false)
    @Test fun freshNearFixStartsPublishedPreview() = verify(route(), fix(point, 1), true, true)
    @Test fun staleFixStillStartsPublishedPreview() = verify(route(), fix(point, 11), false, true)
    @Test fun absentFixStillStartsPublishedPreview() = verify(route(), null, null, true)
    @Test fun freshButDisplacedFixStillStartsPublishedPreview() {
        val moved = LatLon(12.007, 31.0)
        assertTrue(haversine(point, moved) > 500)
        verify(route(), fix(moved, 1), true, true)
    }

    private fun route(): Route {
        val line = Polyline(listOf(point, destination))
        return Route(line, emptyList(), line.lengthMeters, 900.0)
    }

    private fun fix(at: LatLon, ageSeconds: Long): (Long) -> CameraFix = { now ->
        CameraFix(at, null, null, now - Duration.ofSeconds(ageSeconds).toNanos(), 10f)
    }

    @Suppress("UNCHECKED_CAST")
    private fun verify(
        route: Route?, makeFix: ((Long) -> CameraFix)?, expectedUsable: Boolean?, expectedStart: Boolean,
    ) {
        AppNetwork.configure { false }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(3))
        val app = RuntimeEnvironment.getApplication()
        val nav = NavController(app)
        try {
            val state = NavController::class.java.getDeclaredField("_state").apply { isAccessible = true }
                .get(nav) as MutableStateFlow<UiState>
            val clock = SystemClock.elapsedRealtimeNanos()
            val fix = makeFix?.invoke(clock)
            assertEquals(expectedUsable, fix?.isUsable(clock))
            state.value = state.value.copy(
                destination = Place("Synthetic target", destination),
                route = route,
                position = fix?.position,
                cameraFix = fix,
                diary = emptyList(),
                settings = state.value.settings.copy(naviVoice = false, voiceCommands = false),
            )
            assertFalse(AppNetwork.allowed)
            assertFalse(state.value.navigating)
            assertNull(shadowOf(app).nextStartedService)
            nav.startNavigation()
            assertEquals(expectedStart, state.value.navigating)
            assertEquals(expectedStart, state.value.diary.any { it.kind == DiaryKind.TRIP_START.name })
            val intent = shadowOf(app).nextStartedService
            if (expectedStart) assertEquals(KeepAliveService::class.java.name, intent?.component?.className)
            else assertNull(intent)
            assertNull(shadowOf(app).nextStartedService)
        } finally {
            val scope = NavController::class.java.getDeclaredField("scope").apply { isAccessible = true }
            (scope.get(nav) as CoroutineScope).cancel()
            AppNetwork.configure { false }
        }
    }
}
