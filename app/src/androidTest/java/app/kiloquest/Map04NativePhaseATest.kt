package app.kiloquest

import android.content.Context
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kiloquest.nav.GeoBox
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Maneuver
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.nav.SpeedProfile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Run only with a fresh disposable debug installation and host loopback routing. */
@RunWith(AndroidJUnit4::class)
class Map04NativePhaseATest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as KiloQuestApp
    private val fixtureBase = Map04FixtureActivity.FIXTURE_STYLE_URL.removeSuffix("/style.json")

    @Test
    fun writeCompleteAThenCancelBlockedB() {
        assertTrue("Use an isolated debug installation", BuildConfig.DEBUG)
        assertFalse("Do not run with a persisted online opt-in", app.audience.allowsNetwork)
        val first = fixtureStatus()
        assertEquals(0, first.getInt("a_requested"))
        assertEquals(0, first.getInt("b_requested"))
        assertFalse(first.getBoolean("b_released"))

        val cancelOutstanding = AtomicReference<(() -> Unit)?>(null)
        try {
            onMain {
                MapLibre.getInstance(app)
                MapLibre.setConnected(true)
                AppNetwork.configure { true }
            }
            val manager = onMain { OfflineManager.getInstance(app) }
            assertTrue("Start with a clean native cache", regions(manager).isEmpty())
            val downloader = onMain { newMap04OfflinePackage(app) }
            val aFinished = CountDownLatch(1)
            val aOk = AtomicReference<Boolean>()
            onMain {
                downloader.download(listOf(A), ZOOM, ZOOM, {}, {
                    aOk.set(it)
                    aFinished.countDown()
                }, { cancelOutstanding.set(it) })
            }
            assertTrue("Native A never finished", aFinished.await(30, TimeUnit.SECONDS))
            assertEquals(true, aOk.get())
            assertTrue("A must request the expected z4 raster", fixtureStatus().getInt("a_requested") > 0)
            val original = regions(manager).single()
            assertTrue(nativeStatus(original).isComplete)

            val pack = fixturePack()
            assertRegionContains(original, OfflinePackCodec.route(pack))
            val store = OfflineStore(app)
            assertTrue("Fixture requires a fresh pack store", store.list().isEmpty())
            store.save(pack)
            assertEquals(OfflinePackCodec.meta(pack), store.list().single())
            val beforeHashes = fixturePackHashes()

            val bFinished = AtomicInteger()
            val bProgress = AtomicInteger()
            onMain {
                downloader.download(listOf(B), ZOOM, ZOOM, { bProgress.incrementAndGet() }, {
                    bFinished.incrementAndGet()
                }, { cancelOutstanding.set(it) })
            }
            val seen = awaitBlockedB()
            assertFalse(seen.getBoolean("b_released"))
            assertEquals(0, seen.getInt("b_served"))
            assertEquals(0, bFinished.get())

            // Retire through the real request registration, then let its owner queue drain.
            onMain { requireNotNull(cancelOutstanding.getAndSet(null)).invoke() }
            instrumentation.waitForIdleSync()
            val progressAtBarrier = bProgress.get()
            assertEquals(0, bFinished.get())
            assertFalse(fixtureStatus().getBoolean("b_released"))
            request("/fixture/release-b", "POST")
            assertTrue(fixtureStatus().getBoolean("b_released"))

            // A cancelled or in-flight connection can close in either order. The app must not finish B.
            val deadline = SystemClock.elapsedRealtime() + 1_000L
            do {
                instrumentation.waitForIdleSync()
                assertEquals("B completion leaked after cancellation", 0, bFinished.get())
                assertEquals("B progress leaked after cancellation", progressAtBarrier, bProgress.get())
                SystemClock.sleep(40L)
            } while (SystemClock.elapsedRealtime() < deadline)
            val after = regions(manager)
            assertTrue("Original region A must remain complete",
                nativeStatus(after.single { it.id == original.id }).isComplete)
            val bNativeComplete = after.singleOrNull { it.id != original.id }?.let(::nativeStatus)?.isComplete
            assertEquals("B changed established pack files", beforeHashes, fixturePackHashes())
            val wroteEvidence = app.getSharedPreferences(EVIDENCE, Context.MODE_PRIVATE).edit()
                .putLong("region_a_id", original.id).putInt("phase_a_pid", Process.myPid())
                .putString("pack_a_id", PACK_ID)
                .putString("pack_a_data_sha256", beforeHashes.first)
                .putString("pack_a_meta_sha256", beforeHashes.second)
                .putString("native_b_status", bNativeComplete?.toString() ?: "not listed").commit()
            assertTrue("Could not record fixture-only evidence", wroteEvidence)
        } finally {
            onMain {
                cancelOutstanding.getAndSet(null)?.invoke()
                AppNetwork.configure { app.audience.allowsNetwork }
                MapLibre.setConnected(false)
            }
        }
    }

    @Test
    fun reloadExistingRouteAfterOfflineRestart() {
        assertTrue("Use an isolated debug installation", BuildConfig.DEBUG)
        assertFalse("Offline test requires default-deny audience", app.audience.allowsNetwork)
        assertFalse("Application network gate must stay closed", AppNetwork.allowed)
        val evidence = app.getSharedPreferences(EVIDENCE, Context.MODE_PRIVATE)
        assertEquals(PACK_ID, evidence.getString("pack_a_id", null))
        val phaseAPid = evidence.getInt("phase_a_pid", -1)
        assertTrue("Run Phase A first", phaseAPid > 0)
        assertNotEquals("Expected a fresh process after force-stop", phaseAPid, Process.myPid())
        val regionId = evidence.getLong("region_a_id", -1L)
        assertTrue("Missing native region evidence", regionId >= 0L)
        val hashes = checkNotNull(evidence.getString("pack_a_data_sha256", null)) to
            checkNotNull(evidence.getString("pack_a_meta_sha256", null))
        assertEquals(hashes, fixturePackHashes())
        val manager = onMain {
            MapLibre.getInstance(app)
            MapLibre.setConnected(false)
            assertEquals(false, MapLibre.isConnected())
            OfflineManager.getInstance(app)
        }
        val pack = fixturePack()
        val expected = OfflinePackCodec.route(pack)
        val original = regions(manager).single { it.id == regionId }
        assertTrue("A must still be complete in the new process", nativeStatus(original).isComplete)
        assertRegionContains(original, expected)
        val nav = onMain { app.nav }
        assertNull("Route must reload from disk, not existing process state", nav.state.value.route)
        onMain { nav.loadPack(PACK_ID) }
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (nav.state.value.pkg.phase != PackagePhase.READY && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(25L)
        }
        val actual = nav.state.value
        assertEquals(PackagePhase.READY, actual.pkg.phase)
        assertEquals(pack.mapMb, actual.pkg.estimatedMb)
        assertEquals(pack.destinationName, actual.destination?.name)
        assertNull(actual.error)
        assertFalse(actual.navigating)
        val route = checkNotNull(actual.route)
        assertEquals(expected.line.points, route.line.points)
        assertEquals(expected.maneuvers, route.maneuvers)
        assertEquals(expected.lengthMeters, route.lengthMeters, 0.0)
        assertEquals(expected.durationSeconds, route.durationSeconds, 0.0)
        assertRegionContains(original, route)
        assertFalse(AppNetwork.allowed)
        assertEquals(hashes, fixturePackHashes())
    }

    private fun fixturePack(): OfflinePack {
        val line = Polyline(listOf(LatLon(33.0, -81.0), LatLon(33.02, -80.98)))
        val route = Route(line, listOf(Maneuver(1, "Synthetic MAP-04", null, null,
            emptyList(), 0.0, line.lengthMeters)), line.lengthMeters, 240.0)
        return OfflinePackCodec.build(PACK_ID, "Synthetic MAP-04 A", "Fixture destination A",
            20_000, route, SpeedProfile(), emptyList(), emptyList(), emptyList(), emptyList(), 1)
    }

    private fun fixturePackHashes(): Pair<String, String> {
        val dir = File(app.filesDir, "offline-packs")
        fun hash(name: String): String = MessageDigest.getInstance("SHA-256")
            .digest(File(dir, name).readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return hash("$PACK_ID.json") to hash("$PACK_ID.meta.json")
    }

    private fun assertRegionContains(region: OfflineRegion, route: Route) {
        val definition = region.definition as OfflineTilePyramidRegionDefinition
        assertEquals(Map04FixtureActivity.FIXTURE_STYLE_URL, definition.styleURL)
        assertEquals(ZOOM.toDouble(), definition.minZoom, 0.0)
        assertEquals(ZOOM.toDouble(), definition.maxZoom, 0.0)
        val bounds = checkNotNull(definition.bounds)
        assertTrue("Fixture route must fit entirely inside native A bounds",
            route.line.points.all { bounds.contains(LatLng(it.lat, it.lon)) })
    }

    private fun awaitBlockedB(): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        do {
            val status = fixtureStatus()
            if (status.getInt("b_requested") > 0) return status
            SystemClock.sleep(50L)
        } while (SystemClock.elapsedRealtime() < deadline)
        error("Native downloader never requested fixture raster B at z4/x11/y6")
    }

    private fun fixtureStatus() = JSONObject(request("/fixture/status"))

    private fun request(path: String, method: String = "GET"): String {
        val conn = URL(fixtureBase + path).openConnection() as HttpURLConnection
        return try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 2_000
            conn.readTimeout = 2_000
            conn.requestMethod = method
            val code = conn.responseCode
            check(code in 200..299) { "Fixture $method $path returned $code" }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun regions(manager: OfflineManager): List<OfflineRegion> {
        val done = CountDownLatch(1)
        val result = AtomicReference<Result<List<OfflineRegion>>>()
        onMain {
            manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                override fun onList(regions: Array<OfflineRegion>?) {
                    result.set(Result.success(regions.orEmpty().toList()))
                    done.countDown()
                }
                override fun onError(error: String) {
                    result.set(Result.failure(IllegalStateException(error)))
                    done.countDown()
                }
            })
        }
        check(done.await(5, TimeUnit.SECONDS)) { "OfflineManager.listOfflineRegions timed out" }
        return result.get().getOrThrow()
    }

    private fun nativeStatus(region: OfflineRegion): OfflineRegionStatus {
        val done = CountDownLatch(1)
        val result = AtomicReference<Result<OfflineRegionStatus>>()
        onMain {
            region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                override fun onStatus(status: OfflineRegionStatus?) {
                    result.set(runCatching { checkNotNull(status) { "Native status is missing" } })
                    done.countDown()
                }
                override fun onError(error: String?) {
                    result.set(Result.failure(IllegalStateException(error ?: "Native status lookup failed")))
                    done.countDown()
                }
            })
        }
        check(done.await(5, TimeUnit.SECONDS)) { "OfflineRegion.getStatus timed out" }
        return result.get().getOrThrow()
    }

    private fun <T> onMain(block: () -> T): T {
        val result = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { result.set(runCatching(block)) }
        return result.get().getOrThrow()
    }

    companion object {
        private const val PACK_ID = "map04-native-route-a"
        private const val ZOOM = 4
        private const val EVIDENCE = "map04_fixture_only"
        private val A = GeoBox(north = 38.822590976, east = -70.3125, south = 24.527134823, west = -87.1875)
        private val B = GeoBox(north = 38.822590976, east = 87.1875, south = 24.527134823, west = 70.3125)
    }
}
