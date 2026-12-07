package app.kiloquest

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.kiloquest.nav.GeoBox
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition

/** OpenFreeMap: freie Vektorkacheln ohne API-Key (privat okay; fuer eine Veroeffentlichung Offline-PMTiles selbst hosten). */
const val MAP_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

/**
 * Laedt Kartenkacheln boxweise fuer das Offline-"Reise-Paket". Die Regionen liegen im Offline-Speicher von MapLibre
 * und werden vom Kartenbetrachter automatisch genutzt, wenn kein Netz da ist.
 */
class OfflinePackage private constructor(
    private val context: Context,
    private val regionStyleUrl: String,
) {
    constructor(context: Context) : this(context, MAP_STYLE_URL)

    companion object {
        internal fun forDebugFixture(context: Context, styleUrl: String): OfflinePackage {
            check(BuildConfig.DEBUG) { "Offline map fixture requires a debug build" }
            val uri = java.net.URI(styleUrl)
            require(uri.scheme == "http" && uri.host == "127.0.0.1" &&
                uri.rawPath == "/style.json" && uri.port > 0 &&
                uri.userInfo == null && uri.query == null && uri.fragment == null)
            return OfflinePackage(context, styleUrl)
        }
    }

    private val manager = OfflineManager.getInstance(context)
    private val owner = Handler(Looper.getMainLooper())
    private val downloads = OfflineMapDownloadCoordinator<RegionBox>(
        post = { action -> owner.post { action() } },
        networkAllowed = { AppNetwork.allowed },
        create = ::createRegion,
    )

    init {
        // Standard-Limit (6000 Kacheln) ist fuer lange Strecken zu klein
        manager.setOfflineMapboxTileCountLimit(200_000L)
    }

    private data class RegionBox(val bounds: GeoBox, val minZoom: Int, val maxZoom: Int)

    internal fun download(
        boxes: List<GeoBox>,
        minZoom: Int,
        maxZoom: Int,
        onProgress: (Double) -> Unit,
        onFinished: (Boolean) -> Unit,
        registerCancellation: (() -> Unit) -> Unit,
    ) = downloads.download(
        boxes.map { RegionBox(it, minZoom, maxZoom) }, onProgress, onFinished, registerCancellation,
    )

    private fun createRegion(
        i: Int, box: RegionBox, mayCreate: () -> Boolean,
        created: (OfflineMapDownloadCoordinator.Region) -> Unit, failed: () -> Unit,
    ) {
        val b = box.bounds
        val def = OfflineTilePyramidRegionDefinition(
            regionStyleUrl, LatLngBounds.from(b.north, b.east, b.south, b.west),
            box.minZoom.toDouble(), box.maxZoom.toDouble(), context.resources.displayMetrics.density,
        )
        if (!mayCreate()) return
        manager.createOfflineRegion(def, "kiloquest-trip-$i".toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                created(NativeRegion(offlineRegion))
            }
            override fun onError(error: String) {
                failed()
            }
        })
    }

    private class NativeRegion(private val region: OfflineRegion) : OfflineMapDownloadCoordinator.Region {
        override fun observe(status: (Long, Long, Boolean) -> Unit, error: () -> Unit) {
            region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                override fun onStatusChanged(value: OfflineRegionStatus) {
                    status(value.completedResourceCount, value.requiredResourceCount, value.isComplete)
                }
                override fun onError(value: OfflineRegionError) { error() }
                override fun mapboxTileCountLimitExceeded(limit: Long) { error() }
            })
        }

        override fun setActive(active: Boolean) {
            region.setDownloadState(if (active) OfflineRegion.STATE_ACTIVE else OfflineRegion.STATE_INACTIVE)
        }
    }

    /** Loescht alle Offline-Karten dieser App. */
    fun clear(onDone: () -> Unit) {
        manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val list = offlineRegions.orEmpty()
                if (list.isEmpty()) { onDone(); return }
                var left = list.size
                for (r in list) r.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                    override fun onDelete() { if (--left == 0) onDone() }
                    override fun onError(error: String) { if (--left == 0) onDone() }
                })
            }
            override fun onError(error: String) { onDone() }
        })
    }
}
