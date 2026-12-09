package app.kiloquest

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kiloquest.nav.LatLon
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PhoneZoomNativeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val first = LatLon(51.0, 7.0)
    private val second = LatLon(51.0007, 7.001)

    @Test fun delayedFirstPositionSetsCloseZoomAndLaterFramesPreserveZoom() = fixture { a ->
        onMain { a.following = true }
        inst.waitForIdleSync()
        assertTrue("No-fix start should leave initial wide zoom", onMain { zoom(a) < 10.0 })
        onMain { a.position = first }
        await("first position must set zoom 16") { near(zoom(a), 16.0) && targets(a, first) }
        onMain {
            a.nativeMap!!.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(first.lat, first.lon), 13.0))
            a.position = second
        }
        await("later positions must move the map without resetting user-selected zoom") {
            near(zoom(a), 13.0) && targets(a, second)
        }
    }

    @Test fun positionAvailableBeforeNavigationStillGetsCloseZoom() = fixture { a ->
        onMain { a.position = first }
        inst.waitForIdleSync()
        assertTrue("Position alone should not start navigation zoom", onMain { zoom(a) < 10.0 })
        onMain { a.following = true }
        await("start with known position must set zoom 16") { near(zoom(a), 16.0) && targets(a, first) }
    }

    @Test fun realGestureBeforeDelayedPositionSuppressesInitialZoom() = fixture { a ->
        val gesture = AtomicReference(false)
        val listener = MapLibreMap.OnCameraMoveStartedListener {
            if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) gesture.set(true)
        }
        onMain {
            a.following = true
            a.nativeMap!!.moveCamera(CameraUpdateFactory.zoomTo(12.0))
            a.nativeMap!!.addOnCameraMoveStartedListener(listener)
        }
        inst.waitForIdleSync()
        try {
            val (w, h) = onMain { a.window.decorView.width to a.window.decorView.height }
            assertTrue(w > 200 && h > 200)
            inst.uiAutomation.executeShellCommand("input swipe ${w * 2 / 3} ${h / 2} ${w / 3} ${h / 2} 450").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
            }
            await("MapLibre must report a real gesture") { gesture.get() }
            onMain { a.position = first }
            await("position callback must not re-enable initial zoom after gesture") {
                targets(a, first) && near(zoom(a), 12.0)
            }
        } finally {
            onMain { a.nativeMap!!.removeOnCameraMoveStartedListener(listener) }
        }
    }

    private fun fixture(block: (PhoneZoomFixtureActivity) -> Unit) {
        assertTrue("Only the isolated debug package is allowed", BuildConfig.DEBUG && inst.targetContext.packageName == "app.kiloquest")
        val activity = inst.startActivitySync(Intent(inst.targetContext, PhoneZoomFixtureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as PhoneZoomFixtureActivity
        try {
            await("native map style must load from local JSON") {
                activity.nativeMap?.style?.getSource("route-source") != null && activity.window.decorView.width > 0
            }
            block(activity)
        } finally {
            onMain { activity.finish() }
            inst.waitForIdleSync()
        }
    }

    private fun zoom(a: PhoneZoomFixtureActivity) = a.nativeMap!!.cameraPosition.zoom
    private fun targets(a: PhoneZoomFixtureActivity, p: LatLon) = a.nativeMap!!.cameraPosition.target?.let {
        abs(it.latitude - p.lat) < 0.00006 && abs(it.longitude - p.lon) < 0.00006
    } ?: false
    private fun near(a: Double, b: Double) = abs(a - b) < 0.07

    private fun await(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            if (onMain(condition)) return
            SystemClock.sleep(30)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail(label)
    }

    private fun <T> onMain(block: () -> T): T {
        val ref = AtomicReference<Result<T>>()
        inst.runOnMainSync { ref.set(runCatching(block)) }
        return ref.get().getOrThrow()
    }
}
