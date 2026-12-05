package app.kiloquest.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID

/** Dienst-Kennung fuer KiloQuest-Kopplung (beide Seiten muessen sie kennen). */
val LINK_UUID: UUID = UUID.fromString("6b1f0f3e-5d3a-4d1e-9a52-4b17c0de0001")

/**
 * Hauptgeraet: nimmt Bluetooth-Verbindungen (RFCOMM, mit System-Kopplung/Verschluesselung) an und
 * tauscht zeilenweise JSON-Nachrichten aus (siehe :link-core). Freie Framework-API, keine Play-Services.
 * Bluetooth-Rechte prueft die Oberflaeche vor dem Start ([hasPermissions]).
 */
@SuppressLint("MissingPermission")
class BtHost(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val cb: Callback,
    private val mayHost: () -> Boolean,
) {
    /** One accepted connection, not just the address of a previously paired device. */
    class Peer internal constructor(val address: String)

    interface Callback {
        fun onMessage(peer: Peer, msg: ClientMsg)
        fun onConnected(peer: Peer)
        fun onDisconnected(peer: Peer)
        fun onListenerEnded()
    }

    private class Conn(val peer: Peer, val socket: BluetoothSocket) {
        val lock = Any()
        @Volatile var welcomed = false
    }

    private val epoch = HostEpoch<Conn>()
    private var server: BluetoothServerSocket? = null
    private var acceptJob: Job? = null

    val isRunning: Boolean get() = epoch.isRunning()
    fun connectedAddresses(): Set<String> =
        if (mayHost()) epoch.entries().filterValues { it.welcomed }.keys else emptySet()

    private fun current(peer: Peer): Conn? =
        if (mayHost()) epoch.current(peer.address)?.takeIf { it.peer === peer } else null

    fun isCurrent(peer: Peer): Boolean = current(peer) != null
    fun welcomedPeer(address: String): Peer? =
        if (mayHost()) epoch.current(address)?.takeIf { it.welcomed }?.peer else null

    @Synchronized
    fun start(): Boolean {
        if (!mayHost() || !canConnect(ctx)) return false
        if (isRunning) return true
        val srv = try {
            val adapter = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
            if (!adapter.isEnabled) return false
            adapter.listenUsingRfcommWithServiceRecord("KiloQuest", LINK_UUID)
        } catch (_: IOException) { return false } catch (_: SecurityException) { return false }
        val token = checkNotNull(epoch.begin())
        server = srv
        // Capture the exact listener. Accepted sockets are registered before their
        // child coroutine is launched, so stop can close even not-yet-dispatched peers.
        acceptJob = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                while (isActive && mayHost() && epoch.isActive(token)) {
                    val socket = try { srv.accept() }
                    catch (_: IOException) { break }
                    catch (_: SecurityException) { break }
                    val conn = register(token, socket) ?: continue
                    launch { serve(conn) }
                }
            } finally {
                if (stopEpoch(token)) cb.onListenerEnded()
            }
        }
        if (acceptJob?.start() != true) {
            stopEpoch(token)
            return false
        }
        return true
    }

    private fun register(token: HostEpoch.Token, socket: BluetoothSocket): Conn? {
        val address = try { socket.remoteDevice.address } catch (_: SecurityException) { null }
        val conn = address?.let { Conn(Peer(it), socket) }
        var old: Conn? = null
        if (conn == null || !mayHost() || !epoch.attach(token, conn.peer.address, conn) { old = it }) {
            runCatching { socket.close() }
            return null
        }
        runCatching { old?.socket?.close() }
        return conn
    }

    private fun serve(conn: Conn) {
        val peer = conn.peer
        val socket = conn.socket
        val reader = LineReader()
        val buf = ByteArray(4096)
        try {
            if (!isCurrent(peer)) return
            cb.onConnected(peer)
            val input = socket.inputStream
            while (isCurrent(peer)) {
                val n = input.read(buf)
                if (n < 0) break
                for (line in reader.feed(buf, n)) {
                    if (!isCurrent(peer)) break
                    val msg = Wire.decodeClient(line) ?: continue
                    if (conn.welcomed || mayReceiveFromUnwelcomedGuest(msg)) cb.onMessage(peer, msg)
                }
            }
        } catch (_: IOException) {
        } catch (_: SecurityException) {
        } finally {
            val wasCurrent = epoch.detach(peer.address, conn)
            runCatching { socket.close() }
            if (wasCurrent) cb.onDisconnected(peer)
        }
    }

    fun send(address: String, msg: HostMsg): Boolean =
        welcomedPeer(address)?.let { send(it, msg) } ?: false

    /** Exact peer writes cannot be redirected to a replacement, even at the same address. */
    fun send(peer: Peer, msg: HostMsg): Boolean {
        val conn = current(peer) ?: return false
        return try {
            synchronized(conn.lock) {
                if (current(peer) !== conn) return false
                if (!conn.welcomed && !maySendToUnwelcomedGuest(msg)) return false
                conn.socket.outputStream.write(Wire.encode(msg).toByteArray(Charsets.UTF_8))
                conn.socket.outputStream.flush()
                if (current(peer) !== conn) return false
                if (msg is HostMsg.Welcome) conn.welcomed = true
            }
            true
        } catch (_: IOException) {
            runCatching { conn.socket.close() }
            false
        } catch (_: SecurityException) {
            runCatching { conn.socket.close() }
            false
        }
    }

    fun disconnect(address: String) {
        epoch.current(address)?.peer?.let(::disconnect)
    }

    fun disconnect(peer: Peer) {
        val conn = epoch.current(peer.address)?.takeIf { it.peer === peer } ?: return
        send(peer, HostMsg.Bye)
        if (epoch.detach(peer.address, conn)) {
            runCatching { conn.socket.close() }
            cb.onDisconnected(peer)
        }
    }

    fun stop() { stopEpoch() }

    @Synchronized
    private fun stopEpoch(token: HostEpoch.Token? = null): Boolean {
        val detached = epoch.invalidate(token) ?: return false
        acceptJob?.cancel(); acceptJob = null
        runCatching { server?.close() }; server = null
        detached.forEach { runCatching { it.socket.close() } }
        return true
    }

    companion object {
        /** Welche Laufzeit-Rechte fehlen? Vor Android 12 reichen die normalen Bluetooth-Rechte aus dem Manifest. */
        fun missingPermissions(ctx: Context): List<String> {
            if (android.os.Build.VERSION.SDK_INT < 31) return emptyList()
            return listOf(
                android.Manifest.permission.BLUETOOTH_CONNECT,
                android.Manifest.permission.BLUETOOTH_ADVERTISE,
            ).filter { androidx.core.content.ContextCompat.checkSelfPermission(ctx, it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        }

        fun hasPermissions(ctx: Context) = missingPermissions(ctx).isEmpty()

        fun canConnect(ctx: Context): Boolean = connectPermissions(ctx).isEmpty()

        fun connectPermissions(ctx: Context): List<String> = missingPermissions(ctx)
            .filter { it == android.Manifest.permission.BLUETOOTH_CONNECT }

        /** Rechte, die beim Start abgefragt werden: Bluetooth (noetig) plus Benachrichtigungen (optional, fuer die Dienst-Anzeige). */
        fun permissionsToRequest(ctx: Context): List<String> {
            val notif = android.Manifest.permission.POST_NOTIFICATIONS
            val needNotif = android.os.Build.VERSION.SDK_INT >= 33 &&
                androidx.core.content.ContextCompat.checkSelfPermission(ctx, notif) != android.content.pm.PackageManager.PERMISSION_GRANTED
            return missingPermissions(ctx) + if (needNotif) listOf(notif) else emptyList()
        }
    }
}
