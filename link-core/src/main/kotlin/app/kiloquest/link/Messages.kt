package app.kiloquest.link

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json

const val PROTOCOL_VERSION = 1

/** Rolle eines gekoppelten Geraets; vergibt immer das Hauptgeraet. */
@Serializable
enum class Role { KID, COPILOT }

/** Quest ohne richtige Antwort (die kommt erst im Feedback). Texte nur als Schluessel + Argumente (i18n). */
@Serializable
data class QuestDto(
    val templateId: String,
    val textKey: String,
    val type: String,
    val kind: String,
    val optionKeys: List<String> = emptyList(),
    val args: List<String> = emptyList(),
    val points: Int = 10,
    val triggerMeters: Double = 0.0,
)

@Serializable
data class FeedbackDto(val correct: Boolean, val points: Int, val correctOptionKey: String? = null)

/** Umfahrungsvorschlag fuer den Beifahrer (Texte vom Hauptgeraet in dessen Sprache vorbereitet). */
@Serializable
data class RerouteDto(val savedMinutes: Int, val blocked: Boolean, val incidentType: String, val road: String)

@Serializable
data class BreakDto(
    val aheadMeters: Double,
    val stopText: String,
    /** Geschaetzter Umweg in Minuten; 0 = unbekannt (aeltere Geraete). */
    val detourMinutes: Int = 0,
    /** WC fuer diesen Platz belegt; false heisst nur "unbekannt", nie "kein WC". */
    val wcKnown: Boolean = false,
    /** Abrufzeit der Daten (Epochenmillisekunden), 0 = unbekannt. */
    val fetchedAtMs: Long = 0,
    /** Datenstand von OpenStreetMap laut Quelle (Epochenmillisekunden), 0 = unbekannt. */
    val osmBaseMs: Long = 0,
    /** Ausstattung stammt vom Betreiber (Autobahn GmbH). */
    val operatorData: Boolean = false,
    /** `check_date` des OSM-Eintrags (JJJJ-MM-TT) oder null. */
    val checkDate: String? = null,
)

/** Route fuer die Karte der Kinder: vereinfachte Linie (Polyline, 6 Nachkommastellen) und Ziel; [id] erkennt Neuberechnungen. */
@Serializable
data class RouteDto(val id: Long, val encoded: String, val lengthMeters: Double, val destLat: Double? = null, val destLon: Double? = null)

/** Aktuelle Position fuer die Karte (leicht, oft gesendet; getrennt vom Schnappschuss). */
@Serializable
data class PosDto(val lat: Double, val lon: Double, val bearing: Float? = null, val alongMeters: Double = 0.0, val routeId: Long = 0)

/** Klo-Alarm: Stand fuer die gekoppelten Geraete. [phase]: SEARCHING, HEADING, ARRIVED oder NONE. */
@Serializable
data class ToiletDto(val phase: String, val label: String = "", val seconds: Double? = null, val meters: Double? = null)

/**
 * Fahrtstatus fuer das Beifahrer-Geraet (eigene, leichte Nachricht, grob gerundet und gedrosselt). Texte kommen vom Hauptgeraet
 * in dessen Sprache. [remainingSeconds] ist eine Schaetzung aus der Routendauer; die Ankunftszeit rechnet das Geraet selbst.
 */
@Serializable
data class DriveDto(
    val destination: String = "",
    val totalMeters: Double = 0.0,
    val remainingMeters: Double = 0.0,
    val remainingSeconds: Double = 0.0,
    val speedKmh: Int? = null,
    val limitKmh: Int? = null,
    val country: String? = null,
    val nextInstruction: String? = null,
    val nextMeters: Double? = null,
) {
    /** Fortschritt 0..1 (0 bei unbekannter Laenge). */
    val progress: Float get() = if (totalMeters <= 0.0) 0f else (1.0 - remainingMeters / totalMeters).coerceIn(0.0, 1.0).toFloat()

    /** Zum Senden grob runden, damit sich die Nachricht nur bei merkbaren Aenderungen aendert. */
    fun rounded(): DriveDto = copy(
        remainingMeters = Math.round(remainingMeters / 100.0) * 100.0,
        remainingSeconds = Math.round(remainingSeconds / 60.0) * 60.0,
        speedKmh = speedKmh?.let { Math.round(it / 5.0).toInt() * 5 },
        nextMeters = nextMeters?.let { Math.round(it / 50.0) * 50.0 },
    )
}

/** Zwischenstopp-Vorschlag fuer das Beifahrer-Geraet (Texte baut das Geraet aus Art und Name selbst). [kind]: SpotKind-Name, [open]: OpenState-Name. */
@Serializable
data class SpotDto(val kind: String, val name: String? = null, val aheadMeters: Double = 0.0, val detourMinutes: Int = 1, val open: String = "UNKNOWN")

/** Lange Strecke ohne Ortschaften in Kilometern ab Routenstart. */
@Serializable
data class RemoteDto(val fromKm: Int, val toKm: Int)

@Serializable
data class HospitalDto(val name: String, val km: Int)

/** Notfall-Karte (nur gesetzt, solange sie geoeffnet ist). Die Saetze fuer Eltern baut das Geraet aus [country] selbst. */
@Serializable
data class EmergencyDto(val number: String, val location: String, val hospitals: List<HospitalDto> = emptyList(), val loading: Boolean = false, val country: String? = null)

/**
 * Reise-Extras fuer das Beifahrer-Geraet (leicht, nur bei Aenderung gesendet): Maut-Laender, Strecken ohne Orte, Teamziel, naechste Pause,
 * Zielwetter, Stopps fuer Kinder, Zwischenstopp, Spiele/Hoerserie und die Notfall-Karte. Nur Schluessel und Zahlen, keine uebersetzten Texte.
 */
@Serializable
data class ExtrasDto(
    val tolls: List<String> = emptyList(),
    val remote: List<RemoteDto> = emptyList(),
    val goalCollected: Int = 0,
    val goalTarget: Int = 0,
    val nextBreakMin: Int? = null,
    val powerSaving: Boolean = false,
    val destTempC: Int? = null,
    val destCondition: String? = null,
    val spots: List<SpotDto> = emptyList(),
    val spotsLoading: Boolean = false,
    val spotsSearched: Boolean = false,
    val stopoverLabel: String? = null,
    val stopoverArrived: Boolean = false,
    val stopoverStory: String? = null,
    val game: String? = null,
    val seriesNext: Int? = null,
    val seriesHeard: Int = 0,
    val emergency: EmergencyDto? = null,
)

/** Alles, was ein gekoppeltes Geraet zum Darstellen braucht. */
@Serializable
data class Snapshot(
    val seq: Long,
    val navigating: Boolean = false,
    val curvy: Boolean = false,
    val quest: QuestDto? = null,
    val feedback: FeedbackDto? = null,
    val newStickerId: String? = null,
    val points: Int = 0,
    val stickers: Int = 0,
    val questsDone: Int = 0,
    val questsTotal: Int = 0,
    val scores: List<Int> = emptyList(),
    val currentPlayer: Int = 0,
    val yourPlayer: Int = 0,
    val album: List<String> = emptyList(),
    val totalPoints: Int = 0,
    val plan: List<QuestDto> = emptyList(),
    /** Nur fuer Beifahrer-Geraete gesetzt. */
    val reroute: RerouteDto? = null,
    val breakProposal: BreakDto? = null,
    /** Klo-Alarm laeuft (fuer alle Rollen sichtbar). */
    val toilet: ToiletDto? = null,
    /** Ein Kind hat "Ich muss mal" gedrueckt (Name des Geraets); fuer Beifahrer-Geraete. */
    val toiletRequest: String? = null,
)

/** Nachrichten Geraet -> Hauptgeraet. */
@Serializable
sealed interface ClientMsg {
    @Serializable @SerialName("hello") data class Hello(val name: String, val ageBand: String, val version: Int = PROTOCOL_VERSION) : ClientMsg
    @Serializable @SerialName("answer") data class Answer(val choice: Int? = null) : ClientMsg
    @Serializable @SerialName("skip") data object Skip : ClientMsg
    @Serializable @SerialName("next") data object Next : ClientMsg
    @Serializable @SerialName("reroute") data class Reroute(val accept: Boolean) : ClientMsg
    @Serializable @SerialName("break") data class Break(val accept: Boolean) : ClientMsg
    @Serializable @SerialName("age") data class Age(val band: String) : ClientMsg
    /** Beifahrer: Klo-Alarm ausloesen, weiterfahren/abbrechen, Kinder-Wunsch wegklicken. */
    @Serializable @SerialName("toilet_alarm") data object ToiletAlarm : ClientMsg
    @Serializable @SerialName("toilet_resume") data object ToiletResume : ClientMsg
    @Serializable @SerialName("toilet_dismiss") data object ToiletDismiss : ClientMsg
    /** Kind: "Ich muss mal" (loest nichts aus, fragt nur den Beifahrer). */
    @Serializable @SerialName("toilet_request") data object ToiletRequest : ClientMsg
    /** Beifahrer: jetzt eine Pause vorschlagen lassen (Rastplatz voraus), statt auf den Pausentakt zu warten. */
    /** [id] = Nummer der Anfrage; ohne Nummer (aeltere Geraete) gibt es keine Antwort. */
    @Serializable @SerialName("break_request") data class BreakRequest(val id: String? = null) : ClientMsg
    /** Beifahrer: Antwort auf eine Foto-Bitte ([taken] = Foto gemacht, sonst "Spaeter"); die Bitte hat die Nummer [id]. */
    @Serializable @SerialName("photo_answer") data class PhotoAnswer(val id: String, val taken: Boolean) : ClientMsg
    /** Beifahrer: Befehl an das Hauptgeraet (Name siehe [Cmds]), optional mit Nummer (z. B. Stopp Nr. 2). Das Hauptgeraet spricht und hoert zu. */
    @Serializable @SerialName("cmd") data class Cmd(val name: String, val index: Int? = null, val arg: String? = null) : ClientMsg
    @Serializable @SerialName("ping") data object Ping : ClientMsg
}

/** Befehlsnamen von Beifahrer-Geraeten. */
object Cmds {
    const val FIND_SPOTS = "find_spots"
    const val GO_SPOT = "go_spot"
    const val RESUME_STOPOVER = "resume_stopover"
    const val GAME = "game"
    const val STOP_GAME = "stop_game"
    const val SERIES = "series"
    const val EMERGENCY = "emergency"
    const val EMERGENCY_CLOSE = "emergency_close"
    const val TOLLS = "tolls"
    /** Was auch Kinder-Geraete ausloesen duerfen (Audio-Spiele, Hoerserie). */
    val kids = setOf(GAME, STOP_GAME, SERIES)
    val all = setOf(FIND_SPOTS, GO_SPOT, RESUME_STOPOVER, GAME, STOP_GAME, SERIES, EMERGENCY, EMERGENCY_CLOSE, TOLLS)
}

/** Nachrichten Hauptgeraet -> Geraet. */
@Serializable
sealed interface HostMsg {
    @Serializable @SerialName("welcome") data class Welcome(val role: Role, val player: Int, val version: Int = PROTOCOL_VERSION) : HostMsg
    @Serializable @SerialName("denied") data class Denied(val reason: DenyReason) : HostMsg
    @Serializable @SerialName("snapshot") data class SnapshotMsg(val snapshot: Snapshot) : HostMsg
    @Serializable @SerialName("route") data class RouteMsg(val route: RouteDto?) : HostMsg
    @Serializable @SerialName("pos") data class PositionMsg(val pos: PosDto?) : HostMsg
    /** Fahrtstatus (nur fuer Beifahrer-Geraete); null = keine Fahrt. */
    @Serializable @SerialName("drive") data class DriveMsg(val drive: DriveDto?) : HostMsg
    /** Roadtrip-Foto-Bitte an den Beifahrer ([reason]: SCENIC, RANDOM; [place] = schoener Ort, falls bekannt). Der Fahrer wird nie gefragt. */
    /** Reise-Extras (nur fuer Beifahrer-Geraete). */
    @Serializable @SerialName("extras") data class ExtrasMsg(val extras: ExtrasDto) : HostMsg
    @Serializable @SerialName("photo_request") data class PhotoRequest(val id: String, val reason: String, val place: String? = null) : HostMsg
    /** Antwort auf eine Pausenanfrage mit Nummer (siehe [BreakStatus]). Aeltere Geraete kennen sie nicht und ignorieren sie. */
    @Serializable @SerialName("break_reply") data class BreakReply(val id: String, val status: BreakStatus) : HostMsg
    @Serializable @SerialName("bye") data object Bye : HostMsg
}

@Serializable
enum class DenyReason { REFUSED, FULL, VERSION }

object Wire {
    const val MAX_LINE_BYTES = 256 * 1024
    private val json = Json { classDiscriminator = "t"; ignoreUnknownKeys = true; encodeDefaults = false }

    fun encode(m: ClientMsg): String = json.encodeToString(ClientMsg.serializer(), m) + "\n"
    fun encode(m: HostMsg): String = json.encodeToString(HostMsg.serializer(), m) + "\n"

    fun decodeClient(line: String): ClientMsg? = runCatching { json.decodeFromString(ClientMsg.serializer(), line.trim()) }.getOrNull()
    fun decodeHost(line: String): HostMsg? = runCatching { json.decodeFromString(HostMsg.serializer(), line.trim()) }.getOrNull()
}

/**
 * Liest zeilenweise (UTF-8) aus Byte-Bloecken; eine zu lange Zeile ohne Zeilenende wird verworfen
 * (Schutz gegen Speicherfresser), danach geht es an der naechsten Zeile weiter.
 */
class LineReader(private val maxBytes: Int = Wire.MAX_LINE_BYTES) {
    private val buf = java.io.ByteArrayOutputStream()
    private var skipping = false

    fun feed(data: ByteArray, len: Int = data.size): List<String> {
        val out = ArrayList<String>()
        for (i in 0 until len) {
            val b = data[i]
            if (b == '\n'.code.toByte()) {
                if (!skipping) out += buf.toString(Charsets.UTF_8)
                buf.reset(); skipping = false
            } else if (!skipping) {
                buf.write(b.toInt())
                if (buf.size() > maxBytes) { buf.reset(); skipping = true }
            }
        }
        return out
    }
}
