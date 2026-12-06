package app.kiloquest.link

data class Device(val address: String, val name: String, val role: Role, val player: Int, val ageBand: String)
/** Display-only pending request. Identity replaces equality over the private legacy age field. */
class JoinRequest(val address: String, val name: String)

/**
 * Verwaltet gekoppelte Geraete auf dem Hauptgeraet: Anfragen, Erlauben/Ablehnen, Spieler-Nummern, Rechte.
 * Rechte vergibt nur das Hauptgeraet; jede Nachricht wird gegen die Rolle geprueft ([allows]).
 */
class DeviceRoster(private val maxKids: Int = 4, private val maxCopilots: Int = 2, private val maxPending: Int = 8) {
    private data class Pending(val request: JoinRequest, val legacyBand: String)

    private val pending = LinkedHashMap<String, Pending>()
    private val paired = LinkedHashMap<String, Device>()

    fun pendingRequests(): List<JoinRequest> = pending.values.map { it.request }
    fun devices(): List<Device> = paired.values.toList()
    fun kids(): List<Device> = paired.values.filter { it.role == Role.KID }.sortedBy { it.player }
    fun device(address: String): Device? = paired[address]

    /** Ergebnis einer Hello-Nachricht. */
    sealed interface HelloResult {
        data object Pending : HelloResult
        data class Known(val device: Device) : HelloResult
        data class Rejected(val reason: DenyReason) : HelloResult
    }

    fun onHello(address: String, hello: ClientMsg.Hello): HelloResult {
        if (hello.version != PROTOCOL_VERSION) return HelloResult.Rejected(DenyReason.VERSION)
        val known = paired[address]
        if (known != null) {
            val incoming = knownBand(hello.ageBand)
            val band = if (known.role == Role.KID) incoming ?: known.ageBand else UNKNOWN_BAND
            val updated = known.copy(name = hello.name, ageBand = band)
            paired[address] = updated
            return HelloResult.Known(updated)
        }
        // Schutz vor Anfragen-Flut: wer nicht mehr in die Warteliste passt, wird abgewiesen
        if (address !in pending && pending.size >= maxPending) return HelloResult.Rejected(DenyReason.FULL)
        val name = hello.name.take(40)
        val band = knownBand(hello.ageBand) ?: UNKNOWN_BAND
        val previous = pending[address]
        if (previous?.request?.name != name || previous.legacyBand != band) {
            // An identical Hello keeps the current approval handle. A changed request invalidates it.
            pending[address] = Pending(JoinRequest(address, name), band)
        }
        return HelloResult.Pending
    }

    /** Beifahrer erlaubt die Anfrage als [role]; null, wenn es keine Anfrage gibt oder das Limit erreicht ist. */
    fun approve(address: String, role: Role): Device? {
        val req = pending[address] ?: return null
        val count = paired.values.count { it.role == role }
        if (count >= (if (role == Role.KID) maxKids else maxCopilots)) return null
        pending.remove(address)
        val player = if (role == Role.KID) firstFreePlayer() else -1
        val band = if (role == Role.KID) req.legacyBand else UNKNOWN_BAND
        return Device(address, req.request.name, role, player, band).also { paired[address] = it }
    }

    /** Gespeicherte Kopplungen nach einem App-Neustart wiederherstellen. */
    fun restore(devices: List<Device>) {
        paired.clear()
        devices.forEach { device ->
            val band = if (device.role == Role.KID) knownBand(device.ageBand) ?: UNKNOWN_BAND else UNKNOWN_BAND
            paired[device.address] = device.copy(ageBand = band)
        }
    }

    fun deny(address: String): Boolean = pending.remove(address) != null
    fun remove(address: String): Boolean = paired.remove(address) != null
    fun clear() { pending.clear(); paired.clear() }

    fun setAge(address: String, band: String): Device? {
        val d = paired[address] ?: return null
        if (d.role != Role.KID) return null
        val approvedBand = knownBand(band) ?: return null
        return d.copy(ageBand = approvedBand).also { paired[address] = it }
    }

    private fun firstFreePlayer(): Int {
        val used = paired.values.filter { it.role == Role.KID }.map { it.player }.toSet()
        return generateSequence(0) { it + 1 }.first { it !in used }
    }

    /** Altersstufe je Spielernummer (Kinder-Geraete); fehlende Spieler bekommen [default]. */
    fun ageBands(players: Int, default: String): List<String> =
        List(players) { p -> paired.values.firstOrNull { it.role == Role.KID && it.player == p }?.ageBand ?: default }

    private companion object {
        const val UNKNOWN_BAND = "UNKNOWN"
        // Wire v1 uses enum names but link-core cannot depend on the game module.
        fun knownBand(value: String): String? = value.takeIf {
            it == "MINI" || it == "EXPLORER" || it == "PRO"
        }
    }

    /** Darf ein Geraet mit dieser Rolle die Nachricht ausloesen? */
    fun allows(role: Role, msg: ClientMsg): Boolean = when (msg) {
        is ClientMsg.Answer, ClientMsg.Skip, ClientMsg.Next -> role == Role.KID
        is ClientMsg.Reroute, is ClientMsg.Break -> role == Role.COPILOT
        is ClientMsg.Age -> role == Role.KID
        ClientMsg.ToiletAlarm, ClientMsg.ToiletResume, ClientMsg.ToiletDismiss, ClientMsg.BreakRequest, is ClientMsg.PhotoAnswer -> role == Role.COPILOT
        ClientMsg.ToiletRequest -> role == Role.KID
        // Beifahrer duerfen alle Befehle, Kinder nur Hoerspiele und Hoerserie
        is ClientMsg.Cmd -> msg.name in Cmds.all && (role == Role.COPILOT || msg.name in Cmds.kids)
        ClientMsg.Ping, is ClientMsg.Hello -> true
    }
}
