package app.kiloquest

import android.os.SystemClock
import app.kiloquest.nav.LatLon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

internal enum class DiagnosticEvent {
    ROUTE_REQUEST, ROUTE_READY, ROUTE_FAILED, NAV_START, NAV_STOP,
    GPS_QUALIFIED_FOR_REPORT, GPS_OUTSIDE_REPORT_LIMITS, AUTO_CONNECTED, AUTO_DISCONNECTED,
    LINK_CONNECTED, LINK_DISCONNECTED, BREAK_ACCEPTED, BREAK_DEFERRED,
    APP_FOREGROUND, APP_BACKGROUND,
    HTTP_OK, HTTP_CLIENT_ERROR, HTTP_SERVER_ERROR, HTTP_OTHER,
    NETWORK_TIMEOUT, NETWORK_DNS, NETWORK_TLS, NETWORK_IO,
    PHONE_MAP_READY, PHONE_MAP_FAILED, AUTO_MAP_READY, AUTO_MAP_FAILED,
    PACK_OPENED, PACK_MISSING, NAV_VOICE_REQUESTED,
}

/** Only an enum reaches this hook. Never forward a Throwable, URI, response, or request. */
internal object DiagnosticHooks {
    @Volatile private var sink: ((DiagnosticEvent) -> Unit)? = null
    fun install(next: (DiagnosticEvent) -> Unit) { sink = next }
    fun record(event: DiagnosticEvent) { if (isDiagnosticBuild) sink?.invoke(event) }
    fun forResponse(status: Int) = when (status) {
        in 200..299 -> DiagnosticEvent.HTTP_OK
        in 400..499 -> DiagnosticEvent.HTTP_CLIENT_ERROR
        in 500..599 -> DiagnosticEvent.HTTP_SERVER_ERROR
        else -> DiagnosticEvent.HTTP_OTHER
    }
    fun forIo(failure: java.io.IOException) = when (failure) {
        is java.net.SocketTimeoutException -> DiagnosticEvent.NETWORK_TIMEOUT
        is java.net.UnknownHostException -> DiagnosticEvent.NETWORK_DNS
        is javax.net.ssl.SSLException -> DiagnosticEvent.NETWORK_TLS
        else -> DiagnosticEvent.NETWORK_IO
    }
}
internal enum class DiagnosticPhase { IDLE, RUNNING, READY }
internal const val DIAGNOSTIC_TTL_MS = 24 * 60 * 60_000L

/** Adult-controlled, compile-time-gated test recorder; no network or disk sinks. */
internal class DiagnosticSession(
    private val enabled: () -> Boolean,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis,
    private val eventLimit: Int = 2000, private val positionLimit: Int = 12000,
    private val travelAvailable: () -> Boolean = { false },
    private val debugObserver: (DiagnosticEvent) -> Unit = {},
) {
    private val _phase = MutableStateFlow(DiagnosticPhase.IDLE)
    val phase = _phase.asStateFlow()
    private var start = 0L
    private var startedWall = 0L
    private var finishedWall = 0L
    private var finish = 0L
    private var includePrivate = false
    private var eventDrops = 0
    private var pointDrops = 0
    private var planDrops = 0
    private var lastGps: Boolean? = null
    private val events = ArrayDeque<Pair<Long, DiagnosticEvent>>()
    private val trace = ArrayDeque<Triple<Long, Double, Double>>()
    private val plans = ArrayDeque<JSONObject>()

    @Synchronized fun begin(withTravel: Boolean): Boolean {
        expire()
        if (!enabled() || phase.value != DiagnosticPhase.IDLE) return false
        start = elapsed()
        startedWall = wall()
        includePrivate = withTravel && travelAvailable()
        _phase.value = DiagnosticPhase.RUNNING
        return true
    }
    @Synchronized fun record(e: DiagnosticEvent) {
        if (phase.value != DiagnosticPhase.RUNNING || !enabled()) return
        if (events.size >= eventLimit) { events.removeFirst(); eventDrops++ }
        events.addLast((elapsed() - start).coerceAtLeast(0L) to e)
        debugObserver(e)
    }
    @Synchronized fun gpsQuality(accepted: Boolean) {
        if (phase.value != DiagnosticPhase.RUNNING || !enabled()) return
        if (lastGps != accepted) {
            lastGps = accepted
            record(if (accepted) DiagnosticEvent.GPS_QUALIFIED_FOR_REPORT else DiagnosticEvent.GPS_OUTSIDE_REPORT_LIMITS)
        }
    }
    @Synchronized fun gps(accepted: Boolean, lat: Double, lon: Double) {
        gpsQuality(accepted)
        if (!accepted || !enabled() || phase.value != DiagnosticPhase.RUNNING ||
            !travelAvailable() || !includePrivate || lat !in -90.0..90.0 || lon !in -180.0..180.0) return
        if (trace.size >= positionLimit) { trace.removeFirst(); pointDrops++ }
        trace.addLast(Triple((elapsed() - start).coerceAtLeast(0L), lat, lon))
    }
    @Synchronized fun route(from: LatLon, to: LatLon, destination: String, geometry: List<LatLon>?,
                            via: List<LatLon> = emptyList()) {
        if (phase.value != DiagnosticPhase.RUNNING || !enabled() || !travelAvailable() || !includePrivate) return
        fun valid(p: LatLon) = p.lat in -90.0..90.0 && p.lon in -180.0..180.0
        fun encode(p: LatLon) = JSONArray().put(p.lat).put(p.lon)
        if (!valid(from) || !valid(to)) return
        if (plans.size >= 16) { plans.removeFirst(); planDrops++ }
        val points = JSONArray()
        geometry?.asSequence()?.take(8000)?.filter(::valid)?.forEach { points.put(encode(it)) }
        val waypoints = JSONArray()
        via.asSequence().take(40).filter(::valid).forEach { waypoints.put(encode(it)) }
        plans.addLast(JSONObject().put("elapsed_ms", (elapsed() - start).coerceAtLeast(0L))
            .put("origin", encode(from)).put("destination", encode(to)).put("destination_label", destination.take(160))
            .put("waypoints", waypoints).put("waypoints_truncated", via.size > waypoints.length())
            .put("geometry", points).put("geometry_truncated", geometry?.size?.let { it > points.length() } ?: false))
    }
    @Synchronized fun end() {
        if (!enabled() || phase.value != DiagnosticPhase.RUNNING) return
        finish = elapsed()
        finishedWall = wall()
        _phase.value = DiagnosticPhase.READY
    }
    @Synchronized fun hasTravel(): Boolean {
        expire()
        return enabled() && phase.value == DiagnosticPhase.READY && includePrivate && travelAvailable()
    }
    @Synchronized fun attachmentExpiryWall(): Long? {
        expire()
        if (!enabled() || phase.value != DiagnosticPhase.READY) return null
        return wall() + (DIAGNOSTIC_TTL_MS - (elapsed() - finish))
    }
    /** Public summary cannot request travel. The private document uses its own explicit toggle. */
    @Synchronized fun publicSummary(build: String, platform: Int) = report(build, platform, false)
    @Synchronized fun report(build: String, platform: Int, withTravel: Boolean): String? {
        expire()
        if (!enabled() || phase.value != DiagnosticPhase.READY) return null
        val rows = JSONArray()
        events.forEach { (at,e) -> rows.put(JSONObject().put("elapsed_ms",at).put("event",e.name)) }
        val report = JSONObject().put("schema",1).put("build",build).put("android_api",platform)
            .put("duration_ms",(finish-start).coerceAtLeast(0L)).put("events",rows).put("discarded_events",eventDrops)
        if (withTravel && includePrivate && travelAvailable()) {
            val pos = JSONArray()
            trace.forEach { (at,lat,lon) -> pos.put(JSONArray().put(at).put(lat).put(lon)) }
            report.put("private_travel",JSONObject().put("started_at_unix_ms",startedWall)
                .put("finished_at_unix_ms",finishedWall).put("track",pos).put("discarded_positions",pointDrops)
                .put("route_previews",JSONArray(plans)).put("discarded_plans",planDrops))
        }
        return report.toString(2)
    }
    @Synchronized fun clear() {
        events.clear(); trace.clear(); plans.clear()
        eventDrops=0; pointDrops=0; planDrops=0; includePrivate=false; lastGps=null
        start=0L; startedWall=0L; finish=0L; finishedWall=0L
        _phase.value=DiagnosticPhase.IDLE
    }
    @Synchronized fun expire() {
        if (phase.value == DiagnosticPhase.READY) {
            val age=elapsed()-finish
            if (age < 0 || age >= DIAGNOSTIC_TTL_MS) clear()
        }
    }
}

