package app.kiloquest

import android.app.Activity
import android.os.Bundle
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Dedicated debug surface; a loaded style alone does not prove a rendered raster tile. */
class Map04FixtureActivity : Activity() {
    internal lateinit var view: MapView
        private set
    internal var fixtureMap: MapLibreMap? = null
        private set
    internal var fixtureError: String? = null
        private set
    internal var resumed = false
        private set
    internal var renderEpoch = 0L
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        val area = intent.getStringExtra(EXTRA_PROBE_AREA)
        val center = when (area) {
            null -> null
            "A" -> LatLng(31.952162238, -78.75)
            "C" -> LatLng(-70.612614238, -146.25)
            else -> error("Unknown MAP-04 fixture area")
        }
        check(center == null || !AppNetwork.allowed) { "Raster probe is offline only" }
        MapLibre.setConnected(center == null && intent.getBooleanExtra(EXTRA_FIXTURE_CONNECTED, false))
        view = if (center == null) MapView(this) else MapView(this, MapLibreMapOptions.createFromAttributes(this)
            .textureMode(false).camera(CameraPosition.Builder().target(center).zoom(4.0).bearing(0.0).tilt(0.0).build()))
        view.onCreate(savedInstanceState)
        view.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (l != oldL || t != oldT || r != oldR || b != oldB) renderEpoch++
        }
        setContentView(view)
        view.addOnDidFailLoadingMapListener { fixtureError = it }
        view.getMapAsync { map ->
            val localStyle = intent.getBooleanExtra(EXTRA_ROUTE_ONLY_STYLE, false)
            check(!localStyle || area == "A") { "Local style is reserved for the route-only offline probe" }
            val style = if (localStyle) Style.Builder().fromJson(ROUTE_ONLY_STYLE)
                else Style.Builder().fromUri(FIXTURE_STYLE_URL)
            map.setStyle(style) {
                if (!isDestroyed) fixtureMap = map
            }
        }
    }

    override fun onStart() { super.onStart(); view.onStart() }
    override fun onResume() { super.onResume(); view.onResume(); renderEpoch++; resumed = true }
    override fun onPause() { resumed = false; renderEpoch++; view.onPause(); super.onPause() }
    override fun onStop() { view.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        view.onSaveInstanceState(outState)
    }
    override fun onDestroy() { fixtureMap = null; view.onDestroy(); super.onDestroy() }

    companion object {
        const val EXTRA_FIXTURE_CONNECTED = "app.kiloquest.map04.fixture_connected"
        internal const val EXTRA_PROBE_AREA = "app.kiloquest.map04.probe_area"
        const val FIXTURE_STYLE_URL = "http://127.0.0.1:18404/style.json"
        internal const val EXTRA_ROUTE_ONLY_STYLE = "app.kiloquest.map04.route_only_style"
        // Mirrors tools/map04/map04_fixture.py. Embedding the style removes style cache dependency
        // without removing the actual raster layer or changing its tile URL.
        private const val ROUTE_ONLY_STYLE = """{"version":8,"name":"MAP-04 synthetic raster","sources":{"fixture":{"type":"raster","tiles":["http://127.0.0.1:18404/tiles/{z}/{x}/{y}.png"],"minzoom":4,"maxzoom":4,"tileSize":512}},"layers":[{"id":"fixture-background","type":"background","paint":{"background-color":"#26313D"}},{"id":"fixture","type":"raster","source":"fixture","paint":{"raster-fade-duration":0}}]}"""
    }
}

internal fun newMap04OfflinePackage(context: android.content.Context): OfflinePackage =
    OfflinePackage.forDebugFixture(context, Map04FixtureActivity.FIXTURE_STYLE_URL)
