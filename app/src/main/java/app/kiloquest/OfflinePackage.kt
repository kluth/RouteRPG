package app.kiloquest

import android.content.Context
import app.kiloquest.nav.GeoBox
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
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
class OfflinePackage(private val context: Context) {
    private val manager = OfflineManager.getInstance(context)

    init {
        // Standard-Limit (6000 Kacheln) ist fuer lange Strecken zu klein
        manager.setOfflineMapboxTileCountLimit(200_000L)
    }

    /**
     * Laedt die [boxes] nacheinander. [onProgress] liefert (fertige Boxen + Anteil der aktuellen, Gesamtboxen);
     * [onFinished] meldet Erfolg oder Fehler.
     */
    fun download(
        boxes: List<GeoBox>,
        minZoom: Int,
        maxZoom: Int,
        onProgress: (Double) -> Unit,
        onFinished: (Boolean) -> Unit,
    ) {
        if (!AppNetwork.allowed) { onFinished(false); return }
        if (boxes.isEmpty()) { onFinished(true); return }
        fun next(i: Int) {
            if (!AppNetwork.allowed) { onFinished(false); return }
            if (i >= boxes.size) { onFinished(true); return }
            val b = boxes[i]
            val def = OfflineTilePyramidRegionDefinition(
                MAP_STYLE_URL, LatLngBounds.from(b.north, b.east, b.south, b.west),
                minZoom.toDouble(), maxZoom.toDouble(), context.resources.displayMetrics.density,
            )
            manager.createOfflineRegion(def, "kiloquest-trip-$i".toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    if (!AppNetwork.allowed) { onFinished(false); return }
                    activeDownload = offlineRegion
                    offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                        override fun onStatusChanged(status: OfflineRegionStatus) {
                            val frac = if (status.requiredResourceCount > 0) status.completedResourceCount.toDouble() / status.requiredResourceCount else 0.0
                            onProgress((i + frac.coerceIn(0.0, 1.0)) / boxes.size)
                            if (status.isComplete) {
                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                if (activeDownload === offlineRegion) activeDownload = null
                                next(i + 1)
                            }
                        }
                        override fun onError(error: OfflineRegionError) { onFinished(false) }
                        override fun mapboxTileCountLimitExceeded(limit: Long) { onFinished(false) }
                    })
                    offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                }
                override fun onError(error: String) { onFinished(false) }
            })
        }
        next(0)
    }

    /** Local MapLibre status only: no invalidate, download-state change, or ambient-cache assumptions. */
    internal suspend fun inspectStoredRegions(boxes: List<GeoBox>, minZoom: Int, maxZoom: Int): OfflineEvidence =
        withTimeoutOrNull(2_000) {
            val expected = boxes.toSet()
            if (expected.isEmpty() || expected.size > 200) return@withTimeoutOrNull OfflineEvidence.UNVERIFIED
            val regions = suspendCancellableCoroutine<Array<OfflineRegion>?> { cont ->
                manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
                    override fun onList(offlineRegions: Array<OfflineRegion>?) {
                        if (cont.isActive) cont.resume(offlineRegions ?: emptyArray())
                    }
                    override fun onError(error: String) { if (cont.isActive) cont.resume(null) }
                })
            } ?: return@withTimeoutOrNull OfflineEvidence.UNVERIFIED
            val density = context.resources.displayMetrics.density
            val matches = regions.mapNotNull { region ->
                val d = region.definition as? OfflineTilePyramidRegionDefinition ?: return@mapNotNull null
                val b = d.bounds ?: return@mapNotNull null
                val box = GeoBox(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast)
                if (d.styleURL != MAP_STYLE_URL || d.minZoom != minZoom.toDouble() || d.maxZoom != maxZoom.toDouble() ||
                    d.pixelRatio != density || d.includeIdeographs || box !in expected ||
                    !region.metadata.decodeToString().startsWith("kiloquest-trip-")
                ) null else box to region
            }.groupBy({ it.first }, { it.second })
            var anyStored = false
            var complete = 0
            for (box in expected) {
                for (region in matches[box].orEmpty().takeLast(3).asReversed()) {
                    val status = suspendCancellableCoroutine<OfflineRegionStatus?> { cont ->
                        region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                            override fun onStatus(status: OfflineRegionStatus?) { if (cont.isActive) cont.resume(status) }
                            override fun onError(error: String?) { if (cont.isActive) cont.resume(null) }
                        })
                    }
                    if (status != null && status.completedTileCount > 0) {
                        anyStored = true
                        // Active downloads and approximate resource totals don't prove a stored complete region.
                        if (status.downloadState == OfflineRegion.STATE_INACTIVE &&
                            status.isRequiredResourceCountPrecise && status.requiredResourceCount > 0 && status.isComplete
                        ) {
                            complete++
                            break
                        }
                    }
                }
            }
            regionEvidence(expected.size, complete, anyStored)
        } ?: OfflineEvidence.UNVERIFIED

    private var activeDownload: OfflineRegion? = null

    fun cancelDownloads() {
        activeDownload?.setDownloadState(OfflineRegion.STATE_INACTIVE)
        activeDownload = null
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


internal fun regionEvidence(expected: Int, complete: Int, anyStored: Boolean): OfflineEvidence = when {
    expected > 0 && complete == expected -> OfflineEvidence.AVAILABLE
    anyStored -> OfflineEvidence.PARTIAL
    else -> OfflineEvidence.UNVERIFIED // Ambient cache may exist; don't claim missing or ready.
}
