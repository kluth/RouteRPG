package app.kiloquest.link

import android.app.Application
import app.kiloquest.isDiagnosticBuild
import app.kiloquest.DiagnosticEvent
import app.kiloquest.DeviceAudience
import app.kiloquest.KiloQuestApp
import app.kiloquest.KeepAliveService
import app.kiloquest.NavController
import app.kiloquest.game.AudioGameType
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.PolylineCodec
import app.kiloquest.nav.Route
import app.kiloquest.nav.haversine
import app.kiloquest.UiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class DeviceUi(val device: Device, val connected: Boolean)
data class PendingDeviceUi(val request: JoinRequest, val peer: BtHost.Peer)

internal fun PendingDeviceUi.matches(currentRequest: JoinRequest?, currentPeer: BtHost.Peer?): Boolean =
    peer === currentPeer && request == currentRequest

data class LinkUi(
    val hosting: Boolean = false,
    val pending: List<PendingDeviceUi> = emptyList(),
    val devices: List<DeviceUi> = emptyList(),
    val pauseWishCount: Int = 0,
)

/**
 * Hauptgeraet: verbindet die Bluetooth-Schicht ([BtHost]) mit der App-Logik. Sendet jedem erlaubten Geraet den
 * Zustand seiner Rolle und fuehrt dessen Aktionen aus, nachdem [DeviceRoster.allows] sie freigegeben hat.
 */
class LinkController(private val app: Application, private val nav: NavController) : BtHost.Callback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = app.getSharedPreferences("kiloquest_link", android.content.Context.MODE_PRIVATE)
    private val roster = DeviceRoster().also { it.restore(loadDevices()) }
    private fun adultMayHost() = (app as? KiloQuestApp)?.audience?.state?.value?.audience == DeviceAudience.ADULT
    private val host = BtHost(app, scope, this, ::adultMayHost)
    private val pendingPeers = HashMap<String, BtHost.Peer>()
    private val pauseInbox = PauseInbox<BtHost.Peer>()

    private val _state = MutableStateFlow(LinkUi(devices = devicesUi()))
    val state: StateFlow<LinkUi> = _state

    private val pairingWindow = HostPairingWindow(android.os.SystemClock::elapsedRealtime)
    private var pushJob: Job? = null
    private var seq = 0L
    private val lastSent = HashMap<String, String>()
    private val lastRouteSent = HashMap<String, Long>()
    private val lastPosSent = HashMap<String, Pair<Long, PosDto?>>()
    private val lastDriveSent = HashMap<String, Pair<Long, DriveDto?>>()
    private val lastExtrasSent = HashMap<String, Pair<Long, ExtrasDto>>()

    init {
        applyKidBands()
        // Roadtrip-Fotostory: Bitten nur an verbundene Beifahrer-Geraete
        nav.photoAudience = object : NavController.PhotoAudience {
            private fun copilots() = roster.devices().filter { it.role == Role.COPILOT && it.address in host.connectedAddresses() }
            override fun available() = copilots().isNotEmpty()
            override fun send(prompt: app.kiloquest.nav.PhotoPrompt) {
                val id = java.util.UUID.randomUUID().toString()
                copilots().forEach { host.send(it.address, HostMsg.PhotoRequest(id, prompt.reason.name, prompt.place)) }
            }
        }
    }

    fun startHosting(discoverableSeconds: Int = 0): Boolean {
        if (!adultMayHost()) return false
        if (_state.value.hosting && host.isRunning) {
            // The system granted visibility again; keep the current transport and state feed.
            pairingWindow.grant(discoverableSeconds)
            return true
        }
        if (!host.start()) return false
        pairingWindow.grant(discoverableSeconds)
        _state.update { it.copy(hosting = true) }
        KeepAliveService.start(app) // Prozess am Leben halten, auch wenn die App im Hintergrund ist
        pushJob?.cancel()
        pushJob = scope.launch {
            var last: UiState? = null
            nav.state.collect { st ->
                if (st !== last) {
                    if (!st.navigating && pauseInbox.count > 0) {
                        pauseInbox.clear()
                        refreshPauseCount()
                    }
                    last = st
                    pushAll(st)
                }
                delay(250) // gebuendelt, damit ein schnell wechselnder Zustand nicht jede Aenderung sendet
            }
        }
        return true
    }

    /** Nach einem Neustart wieder bereit sein, wenn es schon gekoppelte Geraete gibt (kein Dialog noetig). */
    fun resumeIfPaired() {
        if (roster.devices().isNotEmpty() && !_state.value.hosting) startHosting()
    }

    fun stopHosting() {
        pairingWindow.clear()
        pushJob?.cancel(); pushJob = null
        host.stop()
        pendingPeers.keys.forEach(roster::deny)
        pendingPeers.clear()
        pauseInbox.clear()
        lastSent.clear(); lastRouteSent.clear(); lastPosSent.clear(); lastDriveSent.clear(); lastExtrasSent.clear()
        _state.update { it.copy(hosting = false, pending = emptyList(), devices = devicesUi(), pauseWishCount = 0) }
    }

    private fun canPairNew() = pairingWindow.permitsNewGuest()

    private fun canHost() = adultMayHost() && _state.value.hosting && host.isRunning

    private fun clearDelivery(address: String) {
        lastSent.remove(address); lastRouteSent.remove(address); lastPosSent.remove(address)
        lastDriveSent.remove(address); lastExtrasSent.remove(address)
    }

    private fun dropPending(peer: BtHost.Peer) {
        if (pendingPeers[peer.address] === peer) {
            pendingPeers.remove(peer.address)
            roster.deny(peer.address)
        }
    }

    private fun isPending(request: PendingDeviceUi): Boolean {
        val address = request.peer.address
        return request.matches(roster.pendingRequests().firstOrNull { it.address == address }, pendingPeers[address])
    }

    fun approve(request: PendingDeviceUi, role: Role) {
        if (!isPending(request)) return
        val peer = request.peer
        val address = peer.address
        if (!canHost() || !host.isCurrent(peer) || !canPairNew()) {
            deny(peer)
            return
        }
        pendingPeers.remove(address)
        val d = roster.approve(address, role)
        if (d == null) {
            roster.deny(address)
            host.send(peer, HostMsg.Denied(DenyReason.FULL))
            host.disconnect(peer)
        } else if (host.send(peer, HostMsg.Welcome(d.role, d.player, pauseReceipt = d.role == Role.COPILOT))) {
            saveDevices()
            applyKidBands()
            clearDelivery(address)
            sendSnapshot(d, nav.state.value, peer)
        } else {
            // An unanswered request is not a durable pairing.
            roster.remove(address)
            host.disconnect(peer)
        }
        refresh()
    }

    fun deny(request: PendingDeviceUi) {
        if (isPending(request)) deny(request.peer)
    }

    private fun deny(peer: BtHost.Peer) {
        dropPending(peer)
        host.send(peer, HostMsg.Denied(DenyReason.REFUSED))
        host.disconnect(peer)
        refresh()
    }

    fun remove(address: String) {
        roster.remove(address)
        pendingPeers.remove(address)
        roster.deny(address)
        saveDevices()
        applyKidBands()
        pauseInbox.forgetWhere { it.address == address }
        refreshPauseCount()
        host.disconnect(address)
        clearDelivery(address)
        refresh()
    }

    // --- BtHost.Callback (Threads: IO -> auf Main wechseln)

    override fun onConnected(peer: BtHost.Peer) {
        if (isDiagnosticBuild && roster.device(peer.address)?.role == Role.COPILOT)
            (app as? KiloQuestApp)?.diagnostics?.record(DiagnosticEvent.LINK_CONNECTED)
        scope.launch {
            if (!canHost() || !host.isCurrent(peer)) return@launch
            pendingPeers[peer.address]?.takeIf { it !== peer }?.let(::dropPending)
            pauseInbox.forgetWhere { it.address == peer.address && it !== peer }
            refreshPauseCount()
            refresh()
        }
    }

    override fun onDisconnected(peer: BtHost.Peer) {
        if (isDiagnosticBuild && roster.device(peer.address)?.role == Role.COPILOT)
            (app as? KiloQuestApp)?.diagnostics?.record(DiagnosticEvent.LINK_DISCONNECTED)
        scope.launch {
            dropPending(peer)
            pauseInbox.forget(peer)
            refreshPauseCount()
            if (host.welcomedPeer(peer.address) == null) clearDelivery(peer.address)
            refresh()
        }
    }

    override fun onListenerEnded() {
        scope.launch { if (!host.isRunning) stopHosting() }
    }

    override fun onMessage(peer: BtHost.Peer, msg: ClientMsg) {
        scope.launch { if (canHost() && host.isCurrent(peer)) handle(peer, msg) }
    }

    private fun refreshPauseCount() {
        _state.update { it.copy(pauseWishCount = pauseInbox.count) }
    }

    private fun handle(peer: BtHost.Peer, msg: ClientMsg) {
        val address = peer.address
        if (msg is ClientMsg.Hello) {
            pendingPeers[address]?.takeIf { it !== peer }?.let(::dropPending)
            if (roster.device(address) == null && !canPairNew()) {
                deny(peer)
                return
            }
            when (val r = roster.onHello(address, msg)) {
                is DeviceRoster.HelloResult.Known -> {
                    if (host.send(peer, HostMsg.Welcome(r.device.role, r.device.player, pauseReceipt = r.device.role == Role.COPILOT))) {
                        saveDevices()
                        applyKidBands()
                        clearDelivery(address)
                        sendSnapshot(r.device, nav.state.value, peer)
                    } else host.disconnect(peer)
                }
                is DeviceRoster.HelloResult.Rejected -> {
                    dropPending(peer)
                    host.send(peer, HostMsg.Denied(r.reason))
                    host.disconnect(peer)
                }
                DeviceRoster.HelloResult.Pending -> pendingPeers[address] = peer
            }
            refresh()
            return
        }
        val dev = roster.device(address) ?: return // unbekannte Geraete duerfen nichts
        if (!roster.allows(dev.role, msg)) return
        val st = nav.state.value
        when (msg) {
            is ClientMsg.Answer -> if (mayAnswer(dev, st)) nav.answerQuestFrom(msg.choice, dev.player)
            ClientMsg.Skip -> if (mayAnswer(dev, st)) nav.skipQuest()
            ClientMsg.Next -> nav.dismissFeedback()
            is ClientMsg.Reroute -> if (st.proposal != null) { if (msg.accept) nav.acceptReroute() else nav.dismissReroute() }
            is ClientMsg.Break -> if (st.breakProposal != null) { if (msg.accept) nav.acceptBreak() else nav.laterBreak() }
            ClientMsg.BreakRequest -> nav.suggestBreakNow() // Existing explicit planning action.
            is ClientMsg.PauseWish -> pauseInbox.receive(
                peer, host.welcomedPeer(address), dev.role, st.navigating && st.toilet == null, msg,
            )?.let { receipt ->
                refreshPauseCount()
                host.send(peer, receipt)
            }
            is ClientMsg.PhotoAnswer -> nav.photoAnswered(msg.taken)
            ClientMsg.ToiletAlarm -> nav.toiletAlarm()
            ClientMsg.ToiletResume -> nav.resumeAfterToilet()
            ClientMsg.ToiletDismiss -> nav.dismissToiletRequest()
            ClientMsg.ToiletRequest -> nav.toiletRequested(dev.name)
            is ClientMsg.Cmd -> runCmd(msg, st)
            is ClientMsg.Age -> { roster.setAge(address, msg.band); saveDevices(); applyKidBands(); refresh() }
            else -> Unit
        }
    }

    /** Befehle des Beifahrer-Geraets: das Hauptgeraet fuehrt sie aus (Sprache, Zuhoeren, Navigation). */
    private fun runCmd(m: ClientMsg.Cmd, st: UiState) {
        when (m.name) {
            Cmds.FIND_SPOTS -> nav.findSpots()
            Cmds.GO_SPOT -> m.index?.let { st.spots.getOrNull(it) }?.let(nav::goToSpot)
            Cmds.RESUME_STOPOVER -> nav.resumeAfterStopover()
            Cmds.GAME -> runCatching { AudioGameType.valueOf(m.arg ?: "") }.getOrNull()?.let(nav::startAudioGame)
            Cmds.STOP_GAME -> nav.stopAudioGame()
            Cmds.SERIES -> nav.tellSeries()
            Cmds.EMERGENCY -> nav.openEmergency()
            Cmds.EMERGENCY_CLOSE -> nav.closeEmergency()
            Cmds.TOLLS -> nav.sayTolls()
        }
    }

    /** Reise-Extras nur an Beifahrer-Geraete, hoechstens alle 2 s und nur bei Aenderung. */
    private fun sendExtras(d: Device, st: UiState, peer: BtHost.Peer) {
        if (d.role != Role.COPILOT) return
        val dto = st.toExtrasDto()
        val now = System.currentTimeMillis()
        val prev = lastExtrasSent[d.address]
        if (prev != null && (prev.second == dto || now - prev.first < 2_000)) return
        if (host.send(peer, HostMsg.ExtrasMsg(dto))) lastExtrasSent[d.address] = now to dto
    }

    /** Antworten darf der Besitzer der Aufgabe; ist dessen Geraet nicht verbunden, jedes Kinder-Geraet. */
    private fun mayAnswer(dev: Device, st: UiState): Boolean {
        if (st.quest == null) return false
        val owner = roster.kids().firstOrNull { it.player == st.currentPlayer } ?: return true
        return owner.address == dev.address || owner.address !in host.connectedAddresses()
    }

    // --- Zustand senden

    private fun pushAll(st: UiState) {
        for (d in roster.devices()) sendSnapshot(d, st)
    }

    /** Route (vereinfacht) einmal je Neuberechnung und Position hoechstens einmal pro Sekunde und nur bei Bewegung. */
    private fun sendMap(d: Device, st: UiState, peer: BtHost.Peer) {
        val route = st.route
        val routeId = route?.let { routeId(it) } ?: 0L
        if (lastRouteSent[d.address] != routeId) {
            val dto = route?.let {
                val pts = it.line.slice(0.0, it.line.lengthMeters, MAP_POINTS)
                RouteDto(routeId, PolylineCodec.encode(pts), it.lengthMeters, st.destination?.position?.lat, st.destination?.position?.lon)
            }
            if (host.send(peer, HostMsg.RouteMsg(dto))) lastRouteSent[d.address] = routeId
        }
        val p = st.position
        val dto = p?.let { PosDto(it.lat, it.lon, st.bearing, st.guidance?.alongMeters ?: 0.0, routeId) }
        val now = System.currentTimeMillis()
        val (at, prev) = lastPosSent[d.address] ?: (0L to null)
        val moved = prev == null || dto == null || haversine(LatLon(prev.lat, prev.lon), LatLon(dto.lat, dto.lon)) > 5.0 ||
            bearingChanged(prev.bearing, dto.bearing) || prev.routeId != dto.routeId
        if (moved && now - at >= 1_000) {
            if (host.send(peer, HostMsg.PositionMsg(dto))) lastPosSent[d.address] = now to dto
        }
    }

    /** Fahrtstatus nur an Beifahrer-Geraete, grob gerundet, hoechstens alle 2 s und nur bei Aenderung. */
    private fun sendDrive(d: Device, st: UiState, peer: BtHost.Peer) {
        if (d.role != Role.COPILOT) return
        val dto = st.toDriveDto()?.rounded()
        val now = System.currentTimeMillis()
        val (at, prev) = lastDriveSent[d.address] ?: (0L to null)
        if (dto == prev && lastDriveSent.containsKey(d.address)) return
        if (now - at < 2_000 && lastDriveSent.containsKey(d.address)) return
        if (host.send(peer, HostMsg.DriveMsg(dto))) lastDriveSent[d.address] = now to dto
    }

    private fun bearingChanged(a: Float?, b: Float?): Boolean = a != null && b != null && kotlin.math.abs(a - b) > 8f

    private fun routeId(r: Route): Long =
        (r.line.points.size * 1_000_003L) xor r.lengthMeters.toLong() xor (r.line.points.first().lat * 1e5).toLong()

    private fun sendSnapshot(d: Device, st: UiState, peer: BtHost.Peer? = host.welcomedPeer(d.address)) {
        if (!canHost() || peer == null || host.welcomedPeer(d.address) !== peer) return
        sendMap(d, st, peer)
        sendDrive(d, st, peer)
        sendExtras(d, st, peer)
        val snap = st.toSnapshot(d.role, d.player, ++seq) { nav.stopText(it) }
        // Nur senden, wenn sich etwas geaendert hat (ohne die laufende Nummer verglichen)
        val key = snap.copy(seq = 0).toString()
        if (lastSent[d.address] == key) return
        if (host.send(peer, HostMsg.SnapshotMsg(snap))) lastSent[d.address] = key
    }

    private fun refresh() {
        val pending = roster.pendingRequests().mapNotNull { req ->
            pendingPeers[req.address]?.let { PendingDeviceUi(req, it) }
        }
        _state.update { it.copy(pending = pending, devices = devicesUi()) }
    }

    private fun devicesUi(): List<DeviceUi> = roster.devices().map { DeviceUi(it, it.address in host.connectedAddresses()) }

    private fun applyKidBands() {
        val kids = roster.kids()
        val n = (kids.maxOfOrNull { it.player } ?: -1) + 1
        nav.setKidDevices(roster.ageBands(n, nav.state.value.ageBand.name).map(::parseBand))
    }

    // --- Speichern (Kopplungen ueberleben einen Neustart; nur Adresse, Name, Rolle, Alter)

    private fun saveDevices() {
        val arr = JSONArray()
        roster.devices().forEach { arr.put(JSONObject().put("a", it.address).put("n", it.name).put("r", it.role.name).put("p", it.player).put("g", it.ageBand)) }
        prefs.edit().putString("devices", arr.toString()).apply()
    }

    private fun loadDevices(): List<Device> = runCatching {
        val arr = JSONArray(prefs.getString("devices", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Device(o.getString("a"), o.getString("n"), Role.valueOf(o.getString("r")), o.getInt("p"), o.getString("g"))
        }
    }.getOrDefault(emptyList())

    private companion object { const val MAP_POINTS = 500 }
}
