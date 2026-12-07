package app.kiloquest

import android.content.Context
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.Maneuver
import app.kiloquest.nav.OfflinePack
import app.kiloquest.nav.OfflinePackCodec
import app.kiloquest.nav.Polyline
import app.kiloquest.nav.Route
import app.kiloquest.nav.SpeedProfile
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.MapLibre
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import java.io.File
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Characterization, not desired behavior: a route-only pack is currently READY without raster.
 * Run individual methods on a fresh isolated debug installation; no loopback server or reverse
 * mapping is needed. The runner must enforce actual isolation, not merely pass the flag.
 */
@RunWith(AndroidJUnit4::class)
class Map04RouteOnlyPackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as KiloQuestApp
    private val evidence get() = app.getSharedPreferences(EVIDENCE, Context.MODE_PRIVATE)

    @Test
    fun saveRouteWithoutStartingMapOrDownloader() {
        val manager = offlineManager()
        assertTrue("No native region should exist in the fresh installation", regions(manager).isEmpty())
        val store = OfflineStore(app)
        assertTrue("Use a fresh disposable installation", store.list().isEmpty())
        assertFalse("Route-only seed must not already have run", evidence.contains("seed_pid"))
        val pack = fixturePack()
        store.save(pack)
        assertEquals(OfflinePackCodec.meta(pack), store.list().single())
        val hashes = fixturePackHashes()
        assertTrue(evidence.edit().putInt("seed_pid", Process.myPid())
            .putString("route_sha", hashes.first).putString("meta_sha", hashes.second).commit())
        assertTrue(regions(manager).isEmpty())
        assertOffline()
    }

    @Test
    fun characterizeReadyRouteWithNoDownloadedRaster() {
        val manager = offlineManager()
        val seeded = evidence.getInt("seed_pid", -1)
        assertTrue("Run the route-only seed first", seeded > 0)
        assertNotEquals("Force-stop the exact debug app after the seed", seeded, Process.myPid())
        assertTrue("No native region should exist after process restart", regions(manager).isEmpty())
        val beforeHashes = checkNotNull(evidence.getString("route_sha", null)) to
            checkNotNull(evidence.getString("meta_sha", null))
        assertEquals(beforeHashes, fixturePackHashes())
        val pack = fixturePack()
        val expected = OfflinePackCodec.route(pack)
        val nav = onMain { app.nav }
        assertNull("Load from saved JSON, not in-memory state", nav.state.value.route)
        onMain { nav.loadPack(PACK_ID) }
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (nav.state.value.pkg.phase != PackagePhase.READY && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(25)
        }
        val actual = nav.state.value
        assertEquals(PackagePhase.READY, actual.pkg.phase)
        assertEquals(pack.mapMb, actual.pkg.estimatedMb)
        assertEquals(pack.destinationName, actual.destination?.name)
        assertFalse(actual.navigating)
        assertNull(actual.error)
        val route = checkNotNull(actual.route)
        assertEquals(expected.line.points, route.line.points)
        assertEquals(expected.maneuvers, route.maneuvers)
        // The fresh Android SurfaceView must display the known styled background in the area
        // where the positive control showed four downloaded tile colors at the same camera.
        Map04OfflineRasterTest().verifyRouteOnlyStyledBackground()
        assertTrue(regions(manager).isEmpty())
        assertEquals(beforeHashes, fixturePackHashes())
        assertOffline()
    }

    private fun offlineManager(): OfflineManager {
        assertTrue(BuildConfig.DEBUG)
        assertEquals("yes", InstrumentationRegistry.getArguments().getString("map04_route_only_isolated"))
        assertFalse(app.audience.allowsNetwork)
        assertFalse(AppNetwork.allowed)
        Socket().use { socket ->
            try {
                socket.connect(InetSocketAddress("127.0.0.1", 18404), 600)
                fail("No test fixture endpoint should be listening")
            } catch (_: ConnectException) { /* Fresh, disconnected namespace. */ }
        }
        return onMain {
            MapLibre.getInstance(app)
            MapLibre.setConnected(false)
            assertOffline()
            OfflineManager.getInstance(app)
        }
    }

    private fun assertOffline() {
        assertFalse(AppNetwork.allowed)
        assertEquals(false, MapLibre.isConnected())
    }

    private fun fixturePack(): OfflinePack {
        val line = Polyline(listOf(LatLon(33.0, -81.0), LatLon(33.02, -80.98)))
        val route = Route(line, listOf(Maneuver(1, "Synthetic MAP-04", null, null,
            emptyList(), 0.0, line.lengthMeters)), line.lengthMeters, 240.0)
        return OfflinePackCodec.build(PACK_ID, "Synthetic MAP-04 route only", "Fixture route-only destination",
            20_000, route, SpeedProfile(), emptyList(), emptyList(), emptyList(), emptyList(), 1)
    }

    private fun fixturePackHashes(): Pair<String, String> {
        val dir = File(app.filesDir, "offline-packs")
        fun hash(name: String): String = MessageDigest.getInstance("SHA-256")
            .digest(File(dir, name).readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return hash("$PACK_ID.json") to hash("$PACK_ID.meta.json")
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

    private fun <T> onMain(block: () -> T): T {
        val result = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { result.set(runCatching(block)) }
        return result.get().getOrThrow()
    }

    companion object {
        private const val PACK_ID = "map04-route-only-negative"
        private const val EVIDENCE = "map04_route_only_evidence"
    }
}
