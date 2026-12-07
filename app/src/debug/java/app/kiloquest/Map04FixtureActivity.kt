package app.kiloquest

import android.app.Activity
import android.os.Bundle
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Dedicated debug surface; a loaded style alone does not prove a rendered raster tile. */
class Map04FixtureActivity : Activity() {
    private lateinit var view: MapView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        MapLibre.setConnected(intent.getBooleanExtra(EXTRA_FIXTURE_CONNECTED, false))
        view = MapView(this)
        view.onCreate(savedInstanceState)
        setContentView(view)
        view.getMapAsync { map ->
            map.setStyle(Style.Builder().fromUri(FIXTURE_STYLE_URL))
        }
    }

    override fun onStart() { super.onStart(); view.onStart() }
    override fun onResume() { super.onResume(); view.onResume() }
    override fun onPause() { view.onPause(); super.onPause() }
    override fun onStop() { view.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); view.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        view.onSaveInstanceState(outState)
    }
    override fun onDestroy() { view.onDestroy(); super.onDestroy() }

    companion object {
        const val EXTRA_FIXTURE_CONNECTED = "app.kiloquest.map04.fixture_connected"
        const val FIXTURE_STYLE_URL = "http://127.0.0.1:18404/style.json"
    }
}

internal fun newMap04OfflinePackage(context: android.content.Context): OfflinePackage =
    OfflinePackage.forDebugFixture(context, Map04FixtureActivity.FIXTURE_STYLE_URL)
