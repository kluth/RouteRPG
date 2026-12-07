package app.kiloquest.car

import android.app.Presentation
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import app.kiloquest.NavController
import app.kiloquest.R
import app.kiloquest.UiState
import app.kiloquest.nav.IncidentType
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.ManeuverKind
import app.kiloquest.nav.Route
import app.kiloquest.nav.SpeedProfile
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.ln

private const val DARK_STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
// Ruhiger Tagesstil (liberty ist im Auto zu voll)
private const val LIGHT_STYLE_URL = "https://tiles.openfreemap.org/styles/positron"
private const val ROUTE_AHEAD_METERS = 80_000.0

/**
 * Echte Karte (MapLibre) fuer das Auto-Display: Die Karte wird in einem Presentation-Fenster auf einem
 * VirtualDisplay gerendert, dessen Oberflaeche das Auto bereitstellt. Darueber liegen Tempolimit, Spuren und
 * Hinweise als Views. Schlaegt das Einrichten fehl, wird auf die einfache Zeichnung ([CarMapRenderer]) zurueckgegriffen.
 */
class CarMapView(
    private val carContext: CarContext,
    private val nav: NavController,
    private val isOnline: () -> Boolean,
) {
    private var closed = false
    private var fallback: CarMapRenderer? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var root: FrameLayout? = null
    private var mapView: MapView? = null
    private var waitingForFix: View? = null
    private var map: MapLibreMap? = null
    private var styleReady = false
    private var visible = Rect()
    private var surfaceW = 0
    private var surfaceH = 0
    private var density = 1f
    private val cameraPolicy = CarCameraPolicy()
    private var nearCamera: CameraPosition? = null
    private var manualCamera: CameraPosition? = null
    private var appliedCamera: CameraPosition? = null
    private var previewRoute: Route? = null
    private var appliedInsets: CarCameraInsets? = null

    // Ueberlagerungen
    private var speedSign: TextView? = null
    private var speedNow: TextView? = null
    private var lanes: LinearLayout? = null
    private var banner: TextView? = null

    val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
            if (canRender()) create(surfaceContainer)
        }

        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
            fallback?.surfaceCallback?.onSurfaceDestroyed(surfaceContainer)
            destroy()
        }

        override fun onVisibleAreaChanged(visibleArea: Rect) {
            if (!canRender()) return
            visible = Rect(visibleArea)
            fallback?.surfaceCallback?.onVisibleAreaChanged(visibleArea)
            layoutHud()
            update()
        }

        override fun onScroll(distanceX: Float, distanceY: Float) {
            if (!CarCameraPolicy.hasPanDelta(distanceX, distanceY)) return
            val m = interactiveMap() ?: return
            val current = m.cameraPosition
            val center = current.target ?: return
            val projection = m.projection
            val px = projection.toScreenLocation(center)
            val target = projection.fromScreenLocation(android.graphics.PointF(px.x + distanceX, px.y + distanceY))
            moveManually(m, CameraPosition.Builder(current).target(target).build())
        }

        override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
            if (!scaleFactor.isFinite() || scaleFactor <= 0f) return
            zoomManually(ln(scaleFactor.toDouble()) / ln(2.0))
        }
    }

    // ------------------------------------------------------------------ Aktionen aus der Kartenleiste

    fun zoomIn() = zoomManually(1.0)
    fun zoomOut() = zoomManually(-1.0)
    fun recenter() {
        cameraPolicy.recenter()
        manualCamera = null
        appliedCamera = null
        previewRoute = null
        update()
    }

    private fun interactiveMap(): MapLibreMap? =
        map.takeIf { canRender() && styleReady && waitingForFix?.visibility != View.VISIBLE }

    private fun zoomManually(delta: Double) {
        val m = interactiveMap() ?: return
        val current = m.cameraPosition
        val target = CarCameraPolicy.manualZoomTarget(current.zoom, delta) ?: return
        moveManually(m, CameraPosition.Builder(current).zoom(target).build())
    }

    private fun moveManually(m: MapLibreMap, position: CameraPosition) {
        if (position.target == null) return
        cameraPolicy.takeManualControl()
        manualCamera = position
        appliedCamera = position
        m.moveCamera(CameraUpdateFactory.newCameraPosition(position))
    }

    // ------------------------------------------------------------------ Aufbau

    private fun create(c: SurfaceContainer) {
        surfaceW = c.width
        surfaceH = c.height
        density = c.dpi / 160f
        if (nav.state.value.carSimpleMap) {
            fallback = CarMapRenderer(nav).also { it.surfaceCallback.onSurfaceAvailable(c) }
            return
        }
        try {
            val dm = carContext.getSystemService(DisplayManager::class.java)
            val vd = dm.createVirtualDisplay(
                "kiloquest-car-map", c.width, c.height, c.dpi, c.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
            )
            virtualDisplay = vd
            val pres = Presentation(carContext, vd.display)
            presentation = pres
            buildViews(pres)
            pres.setContentView(root!!, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            pres.show()
            mapView!!.apply {
                onCreate(null)
                onStart()
                onResume()
                getMapAsync { m ->
                    if (canRender() && mapView === this) {
                        map = m
                        loadStyle(m)
                    }
                }
            }
            layoutHud()
        } catch (t: Throwable) {
            destroy()
            fallback = CarMapRenderer(nav).also { it.surfaceCallback.onSurfaceAvailable(c) }
        }
    }

    private fun dp(v: Int) = (v * density).toInt()

    private fun buildViews(pres: Presentation) {
        val ctx = pres.context
        val frame = FrameLayout(ctx)
        val mv = MapView(ctx).apply {
            isFocusable = false
            isFocusableInTouchMode = false
        }
        frame.addView(mv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Keep MapLibre's SurfaceView alive while the active map awaits its first local fix.
        waitingForFix = View(ctx).apply {
            setBackgroundColor(if (carContext.isDarkMode) Color.rgb(12, 21, 28) else Color.rgb(234, 239, 239))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = if (nav.state.value.navigating && nearCamera == null && manualCamera == null) View.VISIBLE else View.GONE
        }.also { frame.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }

        speedSign = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            textSize = 26f
            visibility = ViewGroup.GONE
        }
        speedNow = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(170, 20, 20, 20))
            setPadding(dp(8), dp(2), dp(8), dp(2))
            textSize = 15f
            visibility = ViewGroup.GONE
        }
        lanes = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = ViewGroup.GONE
        }
        banner = TextView(ctx).apply {
            val dark = carContext.isDarkMode
            setTextColor(if (dark) Color.rgb(255, 194, 77) else Color.rgb(92, 46, 0))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (dark) Color.rgb(74, 53, 0) else Color.rgb(255, 227, 189))
            }
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(10), dp(16), dp(10))
            textSize = 22f
            visibility = ViewGroup.GONE
        }
        frame.addView(speedSign, FrameLayout.LayoutParams(dp(72), dp(72)))
        frame.addView(speedNow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(lanes, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        frame.addView(banner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root = frame
        mapView = mv
    }

    /** Ueberlagerungen im sichtbaren Bereich (das Auto verdeckt Raender mit eigenen Elementen) platzieren. */
    private fun layoutHud() {
        val r = root ?: return
        val left = visible.left + dp(12)
        val top = visible.top + dp(12)
        (speedSign?.layoutParams as? FrameLayout.LayoutParams)?.apply {
            gravity = Gravity.TOP or Gravity.START; leftMargin = left; topMargin = top + dp(44)
        }
        (speedNow?.layoutParams as? FrameLayout.LayoutParams)?.apply {
            gravity = Gravity.TOP or Gravity.START; leftMargin = left; topMargin = top + dp(44) + dp(76)
        }
        (lanes?.layoutParams as? FrameLayout.LayoutParams)?.apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = if (surfaceH > 0 && !visible.isEmpty) (surfaceH - visible.bottom) + dp(12) else dp(12)
        }
        (banner?.layoutParams as? FrameLayout.LayoutParams)?.apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; topMargin = top
        }
        r.requestLayout()
    }

    private fun loadStyle(m: MapLibreMap) {
        val url = if (carContext.isDarkMode) DARK_STYLE_URL else LIGHT_STYLE_URL
        val dark = carContext.isDarkMode
        m.setStyle(url) { style ->
            if (!canRender() || map !== m) return@setStyle
            style.addSource(GeoJsonSource("route"))
            style.addLayer(
                LineLayer("route-casing", "route").withProperties(
                    PropertyFactory.lineColor(if (dark) "#0D47A1" else "#0B3D91"), PropertyFactory.lineWidth(13f),
                    PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                ),
            )
            style.addLayer(
                LineLayer("route-line", "route").withProperties(
                    PropertyFactory.lineColor("#4FC3F7"), PropertyFactory.lineWidth(8f),
                    PropertyFactory.lineCap("round"), PropertyFactory.lineJoin("round"),
                ),
            )
            addCircles(style, "incidents", "#D32F2F", 10f)
            addCircles(style, "dest", "#FB8C00", 12f)
            addCircles(style, "break", "#43A047", 12f)
            style.addSource(GeoJsonSource("pos"))
            style.addLayer(CircleLayer("pos-outer", "pos").withProperties(PropertyFactory.circleColor("#FFFFFF"), PropertyFactory.circleRadius(13f)))
            style.addLayer(CircleLayer("pos-inner", "pos").withProperties(PropertyFactory.circleColor("#1E88E5"), PropertyFactory.circleRadius(9f)))
            styleReady = true
            update()
        }
    }

    private fun addCircles(style: Style, id: String, color: String, radius: Float) {
        style.addSource(GeoJsonSource(id))
        style.addLayer(
            CircleLayer("$id-layer", id).withProperties(
                PropertyFactory.circleColor(color), PropertyFactory.circleRadius(radius),
                PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2.5f),
            ),
        )
    }

    // ------------------------------------------------------------------ Aktualisierung

    /** Bei jeder Zustandsaenderung aufrufen (Hauptthread). */
    fun update() {
        if (!canRender()) return
        fallback?.redraw()
        val st = nav.state.value
        if (cameraPolicy.observeGuidance(st.navigating)) {
            nearCamera = null
            manualCamera = null
            appliedCamera = null
            previewRoute = null
        }
        val m = map ?: return
        if (!styleReady) return
        updateCamera(m, st)
        m.getStyle { style -> if (canRender() && map === m) updateSources(style, nav.state.value) }
        updateHud(st)
    }

    private fun updateSources(style: Style, st: UiState) {
        fun pointsOf(vararg p: LatLon?) = FeatureCollection.fromFeatures(p.filterNotNull().map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })
        val route = st.route
        val g = st.guidance
        val line = when {
            route == null -> emptyList()
            st.navigating && g != null -> route.line.slice(g.alongMeters - 500.0, g.alongMeters + ROUTE_AHEAD_METERS, 1500)
            else -> route.line.slice(0.0, route.line.lengthMeters, 2000)
        }
        style.getSourceAs<GeoJsonSource>("route")?.setGeoJson(
            FeatureCollection.fromFeatures(
                if (line.size >= 2) listOf(Feature.fromGeometry(LineString.fromLngLats(line.map { Point.fromLngLat(it.lon, it.lat) })))
                else emptyList(),
            ),
        )
        val along = g?.alongMeters ?: 0.0
        style.getSourceAs<GeoJsonSource>("incidents")?.setGeoJson(
            FeatureCollection.fromFeatures(
                st.incidents.filter { it.aheadMeters in -500.0..ROUTE_AHEAD_METERS }
                    .map { Feature.fromGeometry(Point.fromLngLat(it.incident.position.lon, it.incident.position.lat)) },
            ),
        )
        style.getSourceAs<GeoJsonSource>("dest")?.setGeoJson(pointsOf(if (route != null) st.destination?.position else null))
        style.getSourceAs<GeoJsonSource>("break")?.setGeoJson(pointsOf(st.breakTarget?.position))
        val currentPosition = if (st.navigating) {
            st.cameraFix?.takeIf { it.isUsable(SystemClock.elapsedRealtimeNanos()) }?.position
        } else st.position
        style.getSourceAs<GeoJsonSource>("pos")?.setGeoJson(pointsOf(currentPosition))
        // along bleibt fuer spaetere Erweiterungen (z. B. Entfernungsfilter) verfuegbar
        check(along >= 0.0)
    }

    private fun updateCamera(m: MapLibreMap, st: UiState) {
        val fix = st.cameraFix?.takeIf { it.isUsable(SystemClock.elapsedRealtimeNanos()) }
        val route = st.route
        val pos = st.position
        val command = cameraPolicy.command(fix != null, route != null, pos != null)
        val insets = CarCameraPolicy.padding(
            surfaceW, surfaceH, visible.left, visible.top, visible.right, visible.bottom, st.navigating,
        )
        val paddingChanged = insets != appliedInsets
        if (command != CarCameraCommand.MANUAL && paddingChanged) {
            m.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            appliedInsets = insets
        }
        when (command) {
            CarCameraCommand.MANUAL -> {
                // A reattached host gets the same manually selected camera, not an auto-fit.
                manualCamera?.let {
                    applyPosition(m, it, animate = false)
                    waitingForFix?.visibility = View.GONE
                }
            }
            CarCameraCommand.HOLD -> {
                // During guidance, never fall back to the full-route fit. Restore a previous
                // local camera on surface recreation; with no evidenced fix yet, wait.
                if (st.navigating) {
                    val previous = nearCamera
                    if (previous != null) {
                        applyPosition(m, previous, animate = false)
                        waitingForFix?.visibility = View.GONE
                    } else {
                        waitingForFix?.visibility = View.VISIBLE
                    }
                } else {
                    previewRoute = null
                    waitingForFix?.visibility = View.GONE
                }
            }
            CarCameraCommand.FOLLOW -> {
                val current = checkNotNull(fix)
                val guidance = st.guidance?.takeIf { !it.isOffRoute && !it.arrived }
                val maneuver = guidance?.let { route?.maneuvers?.getOrNull(it.nextManeuverIndex) }
                val nextTurn = when (maneuver?.kind) {
                    ManeuverKind.SLIGHT_LEFT, ManeuverKind.LEFT, ManeuverKind.SHARP_LEFT,
                    ManeuverKind.SLIGHT_RIGHT, ManeuverKind.RIGHT, ManeuverKind.SHARP_RIGHT,
                    ManeuverKind.UTURN_LEFT, ManeuverKind.UTURN_RIGHT, ManeuverKind.EXIT_LEFT,
                    ManeuverKind.EXIT_RIGHT, ManeuverKind.RAMP_LEFT, ManeuverKind.RAMP_RIGHT,
                    ManeuverKind.KEEP_LEFT, ManeuverKind.KEEP_RIGHT, ManeuverKind.MERGE,
                    ManeuverKind.ROUNDABOUT -> guidance?.metersToNextManeuver
                    else -> null
                }
                val cp = CameraPosition.Builder()
                    .target(LatLng(current.position.lat, current.position.lon))
                    .zoom(CarCameraPolicy.followZoom(current.speedMps, nextTurn))
                    .bearing(current.bearingDegrees?.takeIf(Float::isFinite)?.toDouble() ?: nearCamera?.bearing ?: 0.0)
                    .tilt(45.0)
                    .build()
                applyPosition(m, cp, animate = appliedCamera != null)
                nearCamera = cp
                waitingForFix?.visibility = View.GONE
            }
            CarCameraCommand.OVERVIEW -> {
                waitingForFix?.visibility = View.GONE
                if (route === previewRoute && !paddingChanged) return
                val line = checkNotNull(route).line
                val pts = line.slice(0.0, line.lengthMeters, 300).distinct()
                val previewMargin = dp(60).coerceAtMost(
                    (minOf(surfaceW - insets.left - insets.right, surfaceH - insets.top - insets.bottom) / 5)
                        .coerceAtLeast(0),
                )
                when {
                    pts.size >= 2 -> {
                        val bounds = LatLngBounds.Builder().includes(pts.map { LatLng(it.lat, it.lon) }).build()
                        m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, previewMargin), 900)
                        appliedCamera = null
                    }
                    pts.isNotEmpty() -> applyPosition(m, idleCamera(pts.first()), animate = false)
                }
                previewRoute = route
            }
            CarCameraCommand.IDLE_POSITION -> {
                previewRoute = null
                waitingForFix?.visibility = View.GONE
                applyPosition(m, idleCamera(checkNotNull(pos)), animate = true)
            }
        }
    }

    private fun idleCamera(point: LatLon): CameraPosition = CameraPosition.Builder()
        .target(LatLng(point.lat, point.lon)).zoom(14.0).tilt(0.0).bearing(0.0).build()

    private fun applyPosition(m: MapLibreMap, position: CameraPosition, animate: Boolean) {
        if (position == appliedCamera) return
        val update = CameraUpdateFactory.newCameraPosition(position)
        if (animate) m.animateCamera(update, 900) else m.moveCamera(update)
        appliedCamera = position
    }

    private fun updateHud(st: UiState) {
        // Tempolimit-Schild
        val limit = st.speedLimit
        val sign = speedSign
        if (sign != null) {
            if (st.navigating && limit != null) {
                val unlimited = limit >= SpeedProfile.UNLIMITED
                sign.text = if (unlimited) "∞" else limit.toString()
                sign.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (carContext.isDarkMode) Color.rgb(232, 232, 232) else Color.WHITE)
                    setStroke(dp(8), if (unlimited) Color.GRAY else if (carContext.isDarkMode) Color.rgb(255, 138, 128) else Color.rgb(179, 38, 30))
                }
                sign.visibility = ViewGroup.VISIBLE
            } else sign.visibility = ViewGroup.GONE
        }
        speedNow?.apply {
            val kmh = st.speedKmh
            // Die eigene Zahl zeigt das Auto selbst; hier nur bei Ueberschreitung
            if (st.navigating && kmh != null && st.overspeed) {
                text = carContext.getString(R.string.speed_kmh, kmh)
                setTextColor(Color.WHITE)
                setBackgroundColor(if (carContext.isDarkMode) Color.rgb(179, 38, 30) else Color.rgb(179, 38, 30))
                visibility = ViewGroup.VISIBLE
            } else visibility = ViewGroup.GONE
        }
        // Spurpfeile
        val ln = lanes
        if (ln != null) {
            val g = st.lanes
            if (st.navigating && g != null) {
                ln.removeAllViews()
                for (lane in g.lanes) {
                    ln.addView(
                        TextView(ln.context).apply {
                            text = lane.symbol
                            textSize = 30f
                            gravity = Gravity.CENTER
                            setTextColor(if (lane.valid) Color.WHITE else Color.argb(170, 170, 170, 170))
                            typeface = if (lane.valid) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            setBackgroundColor(if (lane.valid) Color.argb(220, 21, 101, 192) else Color.argb(170, 40, 40, 40))
                            setPadding(dp(12), dp(6), dp(12), dp(6))
                        },
                        LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(4) },
                    )
                }
                ln.visibility = ViewGroup.VISIBLE
            } else ln.visibility = ViewGroup.GONE
        }
        // Wichtigster Hinweis oben
        banner?.apply {
            val msg = bannerText(st)
            if (msg != null) { text = msg; visibility = ViewGroup.VISIBLE } else visibility = ViewGroup.GONE
        }
    }

    private fun distance(meters: Double): String =
        if (meters >= 1000) carContext.getString(R.string.unit_km, meters / 1000.0) else carContext.getString(R.string.unit_m, meters.toInt().coerceAtLeast(0))

    /** Genau ein Hinweis mit "+N" (Prioritaet und Ruhe vor Manoevern: siehe HintQueue). */
    private fun bannerText(st: UiState): String? {
        val hint = app.kiloquest.ui.selectHint(st, nav) ?: return null
        val base = app.kiloquest.ui.hintText(carContext, hint)
        return if (hint.more > 0) base + " " + carContext.getString(R.string.hint_more, hint.more) else base
    }

    // ------------------------------------------------------------------ Abbau

    private fun canRender() = !closed && isOnline()

    internal fun close() {
        closed = true
        fallback = null
        destroy()
    }

    private fun destroy() {
        runCatching {
            mapView?.apply { onPause(); onStop(); onDestroy() }
            presentation?.dismiss()
            virtualDisplay?.release()
        }
        map = null
        styleReady = false
        previewRoute = null
        appliedCamera = null
        appliedInsets = null
        visible = Rect()
        mapView = null
        waitingForFix = null
        root = null
        presentation = null
        virtualDisplay = null
        speedSign = null; speedNow = null; lanes = null; banner = null
    }
}
