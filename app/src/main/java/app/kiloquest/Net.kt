package app.kiloquest

import app.kiloquest.nav.AutobahnApi
import app.kiloquest.nav.LatLon
import java.net.HttpURLConnection
import java.net.URI
import java.util.Locale
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class Place(val name: String, val position: LatLon)

private const val USER_AGENT = "KiloQuest/0.1 (private use)"

private fun openHttpConnection(url: String): HttpURLConnection =
    URL(url).openConnection() as HttpURLConnection

internal suspend fun http(
    url: String,
    method: String = "GET",
    body: String? = null,
    headers: Map<String, String> = emptyMap(),
    contentType: String = "application/json",
    forbidRedirects: Boolean = false,
    openConnection: (String) -> HttpURLConnection = ::openHttpConnection,
): String =
    withContext(Dispatchers.IO) {
        check(AppNetwork.allowed) { "Online navigation is disabled on this device" }
        val c = openConnection(url)
        val cancel = { c.disconnect() }
        if (!AppNetwork.requests.register(cancel)) {
            c.disconnect()
            error("Online navigation is disabled on this device")
        }
        try {
            c.requestMethod = method
            if (forbidRedirects) c.instanceFollowRedirects = false
            c.connectTimeout = 10_000
            c.readTimeout = 60_000
            c.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (isDiagnosticBuild) DiagnosticHooks.record(DiagnosticHooks.forResponse(code))
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("HTTP $code: ${text.take(200)}")
            check(AppNetwork.requests.finish(cancel)) { "Online navigation was disabled during the request" }
            text
        } catch (failure: java.io.IOException) {
            if (isDiagnosticBuild) DiagnosticHooks.record(DiagnosticHooks.forIo(failure))
            throw failure
        } finally {
            AppNetwork.requests.finish(cancel)
            c.disconnect()
        }
    }

/** Geocoding ueber Photon (OSM-Daten). Oeffentlicher Server nur fuer privaten Gebrauch, spaeter selbst hosten. */
suspend fun searchPlaces(query: String, languageCode: String): List<Place> {
    val q = URLEncoder.encode(query, "UTF-8")
    val lang = languageCode.takeIf { it in setOf("de", "en", "fr", "it") } ?: "en"
    val body = http("https://photon.komoot.io/api/?q=$q&limit=6&lang=$lang")
    val features = JSONObject(body).getJSONArray("features")
    return (0 until features.length()).map { i ->
        val f = features.getJSONObject(i)
        val c = f.getJSONObject("geometry").getJSONArray("coordinates")
        val p = f.getJSONObject("properties")
        val label = listOfNotNull(
            p.optString("name").takeIf { it.isNotBlank() },
            p.optString("street").takeIf { it.isNotBlank() },
            p.optString("city").takeIf { it.isNotBlank() },
            p.optString("country").takeIf { it.isNotBlank() },
        ).distinct().joinToString(", ")
        Place(label.ifBlank { "?" }, LatLon(c.getDouble(1), c.getDouble(0)))
    }
}

/**
 * Zugang zum eigenen Routing-Server. Der Token liegt nur auf dem Geraet (SharedPreferences, kein Backup) und wird in den
 * Einstellungen eingegeben; die URL darf als Vorgabe aus dem Build kommen, ein Token nur bei `-PembedToken=true`.
 */
object ServerConfig {
    private const val KEY_URL = "server_url"
    private const val KEY_TOKEN = "server_token"
    private const val KEY_TOKEN_SCOPE = "server_token_scope"
    private val bundledEndpoint = normalizeRoutingEndpoint(BuildConfig.VALHALLA_URL)
    @Volatile private var current = RoutingServerSnapshot(bundledEndpoint, if (bundledEndpoint == null) "" else BuildConfig.VALHALLA_TOKEN)

    val url: String get() = current.endpoint.orEmpty()
    val token: String get() = current.token
    val configured: Boolean get() = current.endpoint != null
    internal fun snapshot(): RoutingServerSnapshot = current

    @Synchronized fun load(p: android.content.SharedPreferences) {
        val stored = p.getString(KEY_URL, "").orEmpty()
        val endpoint = effective(stored)
        val savedToken = p.getString(KEY_TOKEN, "").orEmpty()
        // Only migrate a legacy token with an explicitly persisted, usable URL.
        // A blank legacy URL names no host independently of the installed build.
        val scope = p.getString(KEY_TOKEN_SCOPE, null)
        val storedScope = if (scope == null) normalizeRoutingEndpoint(stored) else normalizeRoutingEndpoint(scope)
        val token = if (endpoint != null && storedScope == endpoint && savedToken.isNotBlank()) {
            savedToken
        } else bundledTokenFor(endpoint)
        current = RoutingServerSnapshot(endpoint, token)
    }

    /** Blank token input may retain a saved token only for the same normalized endpoint. */
    @Synchronized fun save(p: android.content.SharedPreferences, newUrl: String, newToken: String): Boolean {
        val raw = newUrl.trim()
        val endpoint = effective(raw)
        if (endpoint == null && (raw.isNotEmpty() || newToken.isNotBlank())) return false
        val entered = newToken.trim()
        val prior = current
        val nextToken = when {
            entered.isNotEmpty() -> entered
            endpoint != null && prior.endpoint == endpoint -> prior.token
            else -> bundledTokenFor(endpoint)
        }
        p.edit().putString(KEY_URL, if (raw.isBlank()) "" else endpoint)
            .putString(KEY_TOKEN, nextToken).putString(KEY_TOKEN_SCOPE, endpoint.orEmpty()).apply()
        current = RoutingServerSnapshot(endpoint, nextToken)
        return true
    }

    private fun effective(raw: String): String? =
        if (raw.isBlank()) bundledEndpoint else normalizeRoutingEndpoint(raw)

    private fun bundledTokenFor(endpoint: String?): String =
        if (endpoint != null && endpoint == bundledEndpoint) BuildConfig.VALHALLA_TOKEN else ""
}

internal class RoutingServerSnapshot(val endpoint: String?, val token: String) {
    // A caller may retain this opaque identity without retaining the endpoint or credentials.
    val authorityIdentity: Any = Any()
}

internal fun normalizeRoutingEndpoint(raw: String): String? {
    val parsed = try { URI(raw.trim()) } catch (_: java.net.URISyntaxException) { return null }
    if (!"https".equals(parsed.scheme, ignoreCase = true) || parsed.isOpaque ||
        parsed.rawUserInfo != null || parsed.rawQuery != null || parsed.rawFragment != null) return null
    val host = parsed.host?.lowercase(Locale.ROOT) ?: return null
    if (parsed.port != -1 && parsed.port !in 1..65535) return null
    val port = if (parsed.port == -1 || parsed.port == 443) "" else ":${parsed.port}"
    return "https://$host$port${parsed.rawPath.trimEnd('/')}"
}

suspend fun fetchRoute(requestJson: String): String = fetchValhalla("route", requestJson)

/** POST an den eigenen Valhalla-Server (`route`, `trace_attributes` ...). */
suspend fun fetchValhalla(endpoint: String, requestJson: String): String =
    fetchValhalla(endpoint, requestJson, ::openHttpConnection)

internal suspend fun fetchValhalla(
    endpoint: String,
    requestJson: String,
    openConnection: (String) -> HttpURLConnection,
): String {
    val target = routingRequestTarget(ServerConfig.snapshot(), endpoint)
    return http(target.url, "POST", requestJson, target.headers,
        forbidRedirects = true, openConnection = openConnection)
}

internal class RoutingRequestTarget(val url: String, val headers: Map<String, String>)

internal fun routingRequestTarget(config: RoutingServerSnapshot, action: String): RoutingRequestTarget {
    val base = requireNotNull(config.endpoint) { "no server" }
    val headers = if (config.token.isBlank()) emptyMap() else mapOf("X-Api-Token" to config.token)
    return RoutingRequestTarget("$base/$action", headers)
}

/** Overpass-API (OSM-Daten). Oeffentlicher Server, nur wenige Anfragen pro Fahrt, privat okay. */
suspend fun fetchOverpass(query: String): String =
    http(
        "https://overpass-api.de/api/interpreter", "POST",
        "data=" + URLEncoder.encode(query, "UTF-8"),
        contentType = "application/x-www-form-urlencoded",
    )

/** Autobahn GmbH Verkehrsmeldungen (frei, ohne Schluessel). */
suspend fun fetchAutobahn(road: String, service: String): String = http(AutobahnApi.url(road, service))

/** Einfacher GET (z. B. Wikipedia-API). */
suspend fun fetchUrl(url: String): String = http(url)

/** Landescode (ISO 3166, z. B. "SE") der Position per Photon-Reverse-Geocoding; null bei Fehler/ohne Treffer. */
suspend fun fetchCountryCode(lat: Double, lon: Double): String? = runCatching {
    val body = http("https://photon.komoot.io/reverse?lat=$lat&lon=$lon&limit=1")
    val f = JSONObject(body).getJSONArray("features")
    if (f.length() == 0) null else f.getJSONObject(0).getJSONObject("properties").optString("countrycode").takeIf { it.isNotBlank() }
}.getOrNull()

/** Ortsname (Stadt/Ort/Name) einer Position per Photon-Reverse; null bei Fehler. */
suspend fun fetchPlaceName(lat: Double, lon: Double, languageCode: String): String? = runCatching {
    val body = http("https://photon.komoot.io/reverse?lat=$lat&lon=$lon&limit=1&lang=$languageCode")
    val f = JSONObject(body).getJSONArray("features")
    if (f.length() == 0) return@runCatching null
    val pr = f.getJSONObject(0).getJSONObject("properties")
    listOf("city", "town", "village", "name", "county").firstNotNullOfOrNull { k -> pr.optString(k).takeIf { it.isNotBlank() } }
}.getOrNull()

/** Tierbeobachtungen (GBIF, nur CC0/CC BY) rund um eine auf 0,1 Grad gerundete Position; leer bei Fehler. */
suspend fun fetchWildlife(lat: Double, lon: Double): List<app.kiloquest.nav.GbifOccurrence> = runCatching {
    app.kiloquest.nav.GbifParser.parse(http(app.kiloquest.nav.GbifParser.buildUrl(lat, lon)))
}.getOrDefault(emptyList())

/** ISS-Bahndaten (TLE) von CelesTrak; die Anfrage ist global und enthaelt keine Position. Leer bei Fehler. */
suspend fun fetchIssTle(): String = runCatching { http("https://celestrak.org/NORAD/elements/gp.php?CATNR=25544&FORMAT=tle") }.getOrDefault("")
