package app.kiloquest

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class Map04OfflineRasterTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val main = Handler(Looper.getMainLooper())

    @Test
    fun renderCachedAAndUncachedCAfterOfflineRestart() {
        // This is a runner attestation, not itself proof of isolation or zero C requests.
        assertEquals("Fixture must be stopped after a verified isolated Phase A with zero C requests",
            "yes", InstrumentationRegistry.getArguments().getString("map04_isolated_c_unrequested"))
        assertTrue(BuildConfig.DEBUG)
        assertFalse(AppNetwork.allowed)
        Socket().use { socket ->
            try {
                socket.connect(InetSocketAddress("127.0.0.1", 18404), 600)
                fail("Host fixture or reverse mapping is still reachable")
            } catch (_: ConnectException) { /* Refused: no listener on the fixture endpoint. */ }
        }
        // Real pack reload and complete native A in a fresh process, before opening a map.
        Map04NativePhaseATest().reloadExistingRouteAfterOfflineRestart()
        runArea(C)
        runArea(A)
    }

    internal fun verifyRouteOnlyStyledBackground() =
        runArea(A.copy(expected = List(4) { Color.rgb(38, 49, 61) }), routeOnly = true)

    private fun runArea(area: Area, routeOnly: Boolean = false) {
        val intent = Intent(instrumentation.targetContext, Map04FixtureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Map04FixtureActivity.EXTRA_PROBE_AREA, area.name)
        if (routeOnly) intent.putExtra(Map04FixtureActivity.EXTRA_ROUTE_ONLY_STYLE, true)
        val activity = instrumentation.startActivitySync(intent) as Map04FixtureActivity
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        var last = "waiting for cached style / surface layout"
        try {
            while (SystemClock.elapsedRealtime() < deadline) {
                val plan = onMain {
                    check(activity.fixtureError == null) { "Map load failed: ${activity.fixtureError}" }
                    val map = activity.fixtureMap ?: return@onMain null
                    val style = map.style ?: return@onMain null
                    check(style.getSource("fixture") != null && style.getLayer("fixture") != null &&
                        style.getLayer("fixture-background") != null) { "Fixture style/source is not the expected version" }
                    val surface = activity.view.renderView as? SurfaceView ?: error("Expected a native SurfaceView")
                    val width = surface.width
                    val height = surface.height
                    if (!activity.resumed || width < 1 || height < 1 || !surface.holder.surface.isValid) return@onMain null
                    check(!AppNetwork.allowed && MapLibre.isConnected() == false)
                    check(width == activity.view.width && height == activity.view.height)
                    if (!cameraMatches(activity, area)) return@onMain null
                    val points = area.points.map { target ->
                        val xy = map.projection.toScreenLocation(target)
                        xy.x.roundToInt() to xy.y.roundToInt()
                    }
                    check(points.toSet().size == 4 && points.all { (x, y) -> x in 2 until width - 2 && y in 2 until height - 2 }) {
                        "Fixture projection out of bounds: ${width}x$height $points"
                    }
                    CopyPlan(surface, width, height, activity.renderEpoch, points)
                }
                if (plan == null) { SystemClock.sleep(50); continue }
                val done = CountDownLatch(1)
                val result = AtomicReference<String>()
                val listener = AtomicReference<MapView.OnDidFinishRenderingFrameListener>()
                onMain {
                    val map = checkNotNull(activity.fixtureMap)
                    val selected = MapView.OnDidFinishRenderingFrameListener { _, _, _ ->
                        listener.getAndSet(null)?.let(activity.view::removeOnDidFinishRenderingFrameListener)
                        if (!stillCurrent(activity, area, plan)) {
                            result.set("layout or camera moved before capture")
                            done.countDown()
                        } else {
                            val bitmap = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
                            try {
                                PixelCopy.request(plan.surface, bitmap, { status ->
                                    try {
                                        result.set(when {
                                            !stillCurrent(activity, area, plan) -> "layout or camera moved during capture"
                                            status != PixelCopy.SUCCESS -> "PixelCopy status $status"
                                            else -> sample(bitmap, plan.points, area.expected)
                                        })
                                    } finally {
                                        bitmap.recycle()
                                        done.countDown()
                                    }
                                }, main)
                            } catch (e: IllegalArgumentException) {
                                bitmap.recycle()
                                result.set("Surface invalid for PixelCopy: ${e.message}")
                                done.countDown()
                            }
                        }
                    }
                    listener.set(selected)
                    activity.view.addOnDidFinishRenderingFrameListener(selected)
                    map.triggerRepaint()
                }
                // Do not issue another copy while an earlier one is unresolved.
                if (!done.await(3, TimeUnit.SECONDS)) {
                    onMain { listener.getAndSet(null)?.let(activity.view::removeOnDidFinishRenderingFrameListener) }
                    fail("No bounded post-arm frame/copy result for ${area.name}")
                }
                last = result.get()
                if (last == "pass") return
                SystemClock.sleep(60)
            }
            fail("No valid offline pixels at ${area.name}: $last")
        } finally {
            onMain { activity.finish() }
            instrumentation.waitForIdleSync()
        }
    }

    private fun stillCurrent(activity: Map04FixtureActivity, area: Area, plan: CopyPlan): Boolean =
        !activity.isDestroyed && activity.resumed && activity.renderEpoch == plan.epoch &&
            activity.view.renderView === plan.surface && plan.surface.width == plan.width && plan.surface.height == plan.height &&
            !AppNetwork.allowed && MapLibre.isConnected() == false && cameraMatches(activity, area)

    private fun cameraMatches(activity: Map04FixtureActivity, area: Area): Boolean {
        val camera = activity.fixtureMap?.cameraPosition ?: return false
        val target = camera.target ?: return false
        return abs(target.latitude - area.center.latitude) < 1e-4 &&
            abs(target.longitude - area.center.longitude) < 1e-4 && abs(camera.zoom - 4.0) < 1e-4 &&
            abs(camera.tilt) < 1e-4 && abs(camera.bearing) < 1e-4
    }

    private fun sample(bitmap: Bitmap, points: List<Pair<Int, Int>>, expected: List<Int>): String {
        val matches = points.zip(expected).map { (point, color) ->
            val (x, y) = point
            var count = 0
            for (dx in -2..2) for (dy in -2..2) {
                val px = bitmap.getPixel(x + dx, y + dy)
                if (Color.alpha(px) >= 250 && abs(Color.red(px) - Color.red(color)) <= 16 &&
                    abs(Color.green(px) - Color.green(color)) <= 16 &&
                    abs(Color.blue(px) - Color.blue(color)) <= 16) count++
            }
            count
        }
        if (matches.all { it >= 20 }) return "pass"
        val centers = points.map { (x, y) -> Integer.toHexString(bitmap.getPixel(x, y)) }
        return "matches=$matches centers=$centers"
    }

    private fun <T> onMain(block: () -> T): T {
        val out = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { out.set(runCatching(block)) }
        return out.get().getOrThrow()
    }

    private data class CopyPlan(val surface: SurfaceView, val width: Int, val height: Int, val epoch: Long,
        val points: List<Pair<Int, Int>>)
    private data class Area(val name: String, val center: LatLng, val points: List<LatLng>, val expected: List<Int>)

    companion object {
        private val A = Area("A", LatLng(31.952162238, -78.75), listOf(
            LatLng(36.597889133, -84.375), LatLng(36.597889133, -73.125),
            LatLng(27.059125784, -84.375), LatLng(27.059125784, -73.125)),
            listOf(Color.rgb(210, 40, 35), Color.rgb(70, 170, 45), Color.rgb(42, 75, 186), Color.rgb(235, 181, 35)))
        private val C = Area("C", LatLng(-70.612614238, -146.25), listOf(
            LatLng(-68.656554985, -151.875), LatLng(-68.656554985, -140.625),
            LatLng(-72.395705707, -151.875), LatLng(-72.395705707, -140.625)),
            List(4) { Color.rgb(38, 49, 61) })
    }
}
