package app.kiloquest

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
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
class OfflinePackage(private val context: Context) {
    private val manager = OfflineManager.getInstance(context)
    private val owner = Handler(Looper.getMainLooper())
    // These references are accessed only on the owner looper.
    private var active: Download? = null

    init {
        // Standard-Limit (6000 Kacheln) ist fuer lange Strecken zu klein
        manager.setOfflineMapboxTileCountLimit(200_000L)
    }

    /**
     * Registers this request's cancellation hook before any native operation can start.
     * All native callbacks enter the same owner queue; stale regions are never activated.
     */
    internal fun download(
        boxes: List<GeoBox>,
        minZoom: Int,
        maxZoom: Int,
        onProgress: (Double) -> Unit,
        onFinished: (Boolean) -> Unit,
        registerCancellation: (() -> Unit) -> Unit,
    ) {
        val request = Download(boxes, minZoom, maxZoom, onProgress, onFinished)
        registerCancellation(request::cancel)
        owner.post {
            if (request.cancelled.get()) return@post
            active?.finish(false)
            active = request
            request.next(0)
        }
    }

    private class Box {
        var region: OfflineRegion? = null
    }

    private inner class Download(
        private val boxes: List<GeoBox>,
        private val minZoom: Int,
        private val maxZoom: Int,
        private val onProgress: (Double) -> Unit,
        private val onFinished: (Boolean) -> Unit,
    ) {
        val cancelled = AtomicBoolean()
        private var currentBox: Box? = null

        fun cancel() {
            if (cancelled.compareAndSet(false, true)) owner.post { finish(false) }
        }

        fun finish(ok: Boolean) {
            if (active !== this) return
            active = null
            retireBox()
            if (!cancelled.get()) onFinished(ok)
        }

        private fun retireBox() {
            val region = currentBox?.region
            currentBox = null
            region?.setDownloadState(OfflineRegion.STATE_INACTIVE)
        }

        private fun ready(box: Box? = null): Boolean {
            if (active !== this || (box != null && currentBox !== box)) return false
            if (cancelled.get() || !AppNetwork.allowed) {
                finish(false)
                return false
            }
            return true
        }

        fun next(i: Int) {
            if (!ready()) return
            if (i >= boxes.size) { finish(true); return }
            val b = boxes[i]
            val box = Box()
            currentBox = box
            val def = OfflineTilePyramidRegionDefinition(
                MAP_STYLE_URL, LatLngBounds.from(b.north, b.east, b.south, b.west),
                minZoom.toDouble(), maxZoom.toDouble(), context.resources.displayMetrics.density,
            )
            if (!ready(box)) return
            manager.createOfflineRegion(def, "kiloquest-trip-$i".toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    owner.post {
                        if (!ready(box) || box.region != null) return@post
                        box.region = offlineRegion
                        offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                            override fun onStatusChanged(status: OfflineRegionStatus) {
                                owner.post statusEvent@{
                                    if (!ready(box)) return@statusEvent
                                    val frac = if (status.requiredResourceCount > 0) status.completedResourceCount.toDouble() / status.requiredResourceCount else 0.0
                                    onProgress((i + frac.coerceIn(0.0, 1.0)) / boxes.size)
                                    if (status.isComplete && ready(box)) {
                                        retireBox()
                                        next(i + 1)
                                    }
                                }
                            }
                            override fun onError(error: OfflineRegionError) {
                                owner.post { if (ready(box)) finish(false) }
                            }
                            override fun mapboxTileCountLimitExceeded(limit: Long) {
                                owner.post { if (ready(box)) finish(false) }
                            }
                        })
                        if (ready(box)) offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    }
                }
                override fun onError(error: String) {
                    // Ignore a duplicate create callback after this box already has a region.
                    owner.post { if (ready(box) && box.region == null) finish(false) }
                }
            })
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
