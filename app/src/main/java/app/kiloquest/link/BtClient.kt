package app.kiloquest.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import app.kiloquest.KeepAliveService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

enum class ClientStatus { IDLE, CONNECTING, WAITING, CONNECTED, REFUSED, FULL, VERSION, LOST }

data class ClientState(
    val status: ClientStatus = ClientStatus.IDLE,
    val role: Role? = null,
    val player: Int = 0,
    val snapshot: Snapshot? = null,
    /** Route und Position fuer die Karte der Kinder (getrennt vom Schnappschuss, damit der klein bleibt). */
    val route: RouteDto? = null,
    val pos: PosDto? = null,
    val drive: DriveDto? = null,
    /** Reise-Extras (Maut, Stopps, Teamziel, Spiele, Notfall ...), nur Beifahrer. */
    val extras: ExtrasDto? = null,
    /** Offene Foto-Bitte des Hauptgeraets (nur Beifahrer). */
    val photoRequest: HostMsg.PhotoRequest? = null,
    val hostName: String? = null,
)

/** A new connection must never inherit a child's previous live route, location or actions. */
internal fun ClientState.withoutLiveChildData(status: ClientStatus, role: Role? = this.role): ClientState =
    if (role == Role.KID || this.role == Role.KID) ClientState(status = status, role = role, hostName = hostName)
    else copy(status = status, role = role)

internal val ClientState.hasLiveChildSnapshot: Boolean
    get() = role == Role.KID && status == ClientStatus.CONNECTED && snapshot != null

internal data class AssociatedHost(val address: String, val name: String)

/** Kinder-/Beifahrer-Geraet: verbindet sich per Bluetooth mit dem Hauptgeraet und spiegelt dessen Zustand. */
@SuppressLint("MissingPermission")
class BtClient(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val onChildLink: () -> Boolean,
    private val isOfflineChild: () -> Boolean,
    private val currentAgeBand: () -> String,
) {
    private val _state = MutableStateFlow(ClientState())
    val state: StateFlow<ClientState> = _state

    internal val companions = CompanionBluetooth(ctx)

    private var job: Job? = null
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var wanted = false
    @Volatile private var generation = 0L
    private val adapter: BluetoothAdapter? get() = ctx.getSystemService(BluetoothManager::class.java)?.adapter

    internal fun associatedHosts(): List<AssociatedHost> = companions.associatedAddresses()
        .mapNotNull { address -> hostNameOf(address)?.let { AssociatedHost(address, it) } }
        .sortedBy { it.name.lowercase() }

    private fun canUse(address: String) = BtHost.canConnect(ctx) && companions.isAssociated(address)

    /** Verbindet und haelt die Verbindung (automatischer Neuaufbau, bis [disconnect] gerufen wird). */
    @Synchronized
    fun connect(address: String, name: String) {
        disconnect()
        val attempt = generation
        if (!canUse(address)) { _state.value = ClientState(status = ClientStatus.REFUSED); return }
        wanted = true
        // Zustand sofort setzen, damit der Dienst beim Start schon "aktiv" sieht
        _state.value = ClientState(status = ClientStatus.CONNECTING, hostName = hostNameOf(address))
        KeepAliveService.start(ctx)
        job = scope.launch(Dispatchers.IO) {
            while (isActive && isCurrent(attempt)) {
                if (!canUse(address)) {
                    changeState(attempt) { it.withoutLiveChildData(ClientStatus.REFUSED) }
                    break
                }
                val hostName = hostNameOf(address)
                changeState(attempt) { it.copy(status = ClientStatus.CONNECTING, hostName = hostName) }
                if (!runSession(attempt, address, name) || !isCurrent(attempt)) break
                changeState(attempt) { it.withoutLiveChildData(ClientStatus.LOST) }
                delay(5_000)
            }
        }
    }

    private fun hostNameOf(address: String) = runCatching { adapter?.getRemoteDevice(address)?.name }.getOrNull()

    private fun isCurrent(attempt: Long) = wanted && generation == attempt

    private fun changeState(attempt: Long, transform: (ClientState) -> ClientState) {
        synchronized(this) { if (isCurrent(attempt)) _state.update(transform) }
    }

    /** Returns true to retry after ordinary transport loss, never after revocation or cancellation. */
    private fun runSession(attempt: Long, address: String, name: String): Boolean {
        var opened: BluetoothSocket? = null
        val ageGate = ChildAgeDisclosureGate()
        try {
            if (!isCurrent(attempt) || !canUse(address)) return false
            val a = adapter ?: return false
            val s = a.getRemoteDevice(address).createRfcommSocketToServiceRecord(LINK_UUID)
            opened = s
            synchronized(this) {
                if (!isCurrent(attempt)) return false
                socket = s
            }
            s.connect()
            if (!isCurrent(attempt)) return false
            if (!canUse(address)) {
                changeState(attempt) { it.withoutLiveChildData(ClientStatus.REFUSED) }
                return false
            }
            changeState(attempt) { it.copy(status = ClientStatus.WAITING) }
            synchronized(s) {
                if (!isCurrent(attempt) || socket !== s || !canUse(address)) return false
                s.outputStream.write(Wire.encode(ClientMsg.Hello(name, "UNKNOWN")).toByteArray(Charsets.UTF_8))
                s.outputStream.flush()
            }
            val reader = LineReader()
            val buf = ByteArray(4096)
            val input = s.inputStream
            while (isCurrent(attempt) && socket === s) {
                val n = input.read(buf)
                if (n < 0) break
                for (line in reader.feed(buf, n)) {
                    if (!isCurrent(attempt) || socket !== s) break
                    if (!canUse(address)) {
                        changeState(attempt) { it.withoutLiveChildData(ClientStatus.REFUSED) }
                        return false
                    }
                    val message = Wire.decodeHost(line) ?: continue
                    val ticket = synchronized(this) {
                        if (isCurrent(attempt) && socket === s) onHostMessage(message, ageGate) else null
                    }
                    // No socket write while holding the client monitor; disconnect must be able to close it.
                    if (ticket != null) synchronized(s) {
                        fun authorized(): Boolean {
                            val current = _state.value
                            return isCurrent(attempt) && socket === s && canUse(address) &&
                                current.status == ClientStatus.CONNECTED && current.role == Role.KID &&
                                isOfflineChild()
                        }
                        if (ageGate.claim(ticket, authorized())) {
                            val age = currentAgeBand()
                            if (authorized() && age in setOf("MINI", "EXPLORER", "PRO")) {
                                s.outputStream.write(Wire.encode(ClientMsg.Age(age)).toByteArray(Charsets.UTF_8))
                                s.outputStream.flush()
                            }
                        }
                    }
                }
            }
        } catch (_: IOException) {
            // Expected for a disconnected/missing peer. Only the current associated attempt may retry.
        } catch (_: SecurityException) {
            changeState(attempt) { it.withoutLiveChildData(ClientStatus.REFUSED) }
            return false
        } catch (_: IllegalArgumentException) {
            changeState(attempt) { it.withoutLiveChildData(ClientStatus.REFUSED) }
            return false
        } finally {
            ageGate.invalidate()
            runCatching { opened?.close() }
            synchronized(this) { if (socket === opened) socket = null }
        }
        val terminal = _state.value.status in setOf(ClientStatus.REFUSED, ClientStatus.FULL, ClientStatus.VERSION)
        return isCurrent(attempt) && !terminal
    }

    private fun onHostMessage(m: HostMsg, ageGate: ChildAgeDisclosureGate): ChildAgeDisclosureGate.Ticket? {
        if (_state.value.status != ClientStatus.CONNECTED &&
            m !is HostMsg.Welcome && m !is HostMsg.Denied && m != HostMsg.Bye) return null
        when (m) {
            is HostMsg.Welcome -> {
                val current = _state.value
                val validPlayer = when (m.role) {
                    Role.KID -> m.player in 0..3
                    Role.COPILOT -> m.player == -1
                }
                val accepted = m.version == PROTOCOL_VERSION && validPlayer
                if (current.status == ClientStatus.CONNECTED && accepted &&
                    current.role == m.role && current.player == m.player) return null
                if (current.status != ClientStatus.WAITING || !accepted ||
                    (m.role == Role.KID && (!onChildLink() || !isOfflineChild()))) {
                    ageGate.invalidate()
                    wanted = false
                    val status = if (m.version != PROTOCOL_VERSION) ClientStatus.VERSION else ClientStatus.REFUSED
                    _state.update { ClientState(status = status, hostName = it.hostName) }
                    return null
                }
                ageGate.welcome(m.version, m.role, m.player, offlineConfirmed = m.role == Role.KID)
                _state.update {
                    val state = if (m.role == Role.KID) it.withoutLiveChildData(ClientStatus.CONNECTED, m.role)
                        else it.copy(status = ClientStatus.CONNECTED, role = m.role)
                    state.copy(player = m.player)
                }
            }
            is HostMsg.Denied -> {
                ageGate.invalidate()
                wanted = false
                val status = when (m.reason) { DenyReason.REFUSED -> ClientStatus.REFUSED; DenyReason.FULL -> ClientStatus.FULL; DenyReason.VERSION -> ClientStatus.VERSION }
                _state.update { it.withoutLiveChildData(status) }
            }
            is HostMsg.SnapshotMsg -> {
                _state.update {
                    it.copy(snapshot = m.snapshot.copy(
                        quest = m.snapshot.quest?.toQuest()?.toDto(),
                        plan = m.snapshot.plan.map { q -> q.toQuest().toDto() },
                    ))
                }
                return ageGate.snapshot(m.snapshot.yourPlayer)
            }
            is HostMsg.RouteMsg -> _state.update { it.copy(route = m.route) }
            is HostMsg.PositionMsg -> _state.update { it.copy(pos = m.pos) }
            is HostMsg.DriveMsg -> _state.update { it.copy(drive = m.drive) }
            is HostMsg.ExtrasMsg -> _state.update { it.copy(extras = m.extras.copy(stopoverStory = null)) }
            is HostMsg.PhotoRequest -> _state.update { it.copy(photoRequest = m) }
            HostMsg.Bye -> { ageGate.invalidate(); wanted = false; _state.update { ClientState() } }
        }
        return null
    }

    /** Foto-Bitte erledigt (Foto gemacht oder spaeter): Karte ausblenden und dem Hauptgeraet antworten. */
    fun answerPhoto(id: String, taken: Boolean) {
        _state.update { if (it.photoRequest?.id == id) it.copy(photoRequest = null) else it }
        send(ClientMsg.PhotoAnswer(id, taken))
    }

    fun send(msg: ClientMsg) {
        // Only the private one-shot child path may send a real band.
        if (msg is ClientMsg.Age || msg is ClientMsg.Hello) return
        val s = socket ?: return
        scope.launch(Dispatchers.IO) {
            try {
                synchronized(s) {
                    if (socket !== s || !wanted || !canUse(s.remoteDevice.address)) return@launch
                    if (_state.value.status != ClientStatus.CONNECTED) return@launch
                    s.outputStream.write(Wire.encode(msg).toByteArray(Charsets.UTF_8))
                    s.outputStream.flush()
                }
            } catch (_: IOException) { } catch (_: SecurityException) { }
        }
    }

    @Synchronized
    fun disconnect() {
        generation++
        wanted = false
        job?.cancel(); job = null
        runCatching { socket?.close() }; socket = null
        _state.value = ClientState()
    }
}
