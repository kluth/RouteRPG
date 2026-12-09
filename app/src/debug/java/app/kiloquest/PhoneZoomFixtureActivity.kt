package app.kiloquest

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kiloquest.nav.LatLon
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapLibreMap

/** QA-only host for the real phone MapScreen. No live location or map service. */
class PhoneZoomFixtureActivity : ComponentActivity() {
    var position by mutableStateOf<LatLon?>(null)
    var following by mutableStateOf(false)
    var nativeMap: MapLibreMap? = null
        private set
    private val route = listOf(LatLon(51.0, 7.0), LatLon(51.001, 7.002))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(applicationContext)
        setContent {
            MapScreen(route, position, following, emptyList(), "host", null,
                qaStyleJson = """{"version":8,"sources":{},"layers":[{"id":"background","type":"background","paint":{"background-color":"#d4e5eb"}}]}""",
                qaNativeMap = { nativeMap = it })
        }
    }
}
