package app.kiloquest.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkTest {
    @Test fun clientMessagesRoundTrip() {
        for (m in listOf<ClientMsg>(ClientMsg.Hello("Mias Tablet", "EXPLORER"), ClientMsg.Answer(2), ClientMsg.Answer(null), ClientMsg.Skip, ClientMsg.Next, ClientMsg.Reroute(true), ClientMsg.Break(false), ClientMsg.Age("MINI"), ClientMsg.ToiletAlarm, ClientMsg.ToiletResume, ClientMsg.ToiletDismiss, ClientMsg.ToiletRequest, ClientMsg.Ping)) {
            val line = Wire.encode(m)
            assertTrue(line.endsWith("\n") && line.count { it == '\n' } == 1, line)
            assertEquals(m, Wire.decodeClient(line))
        }
    }

    @Test fun hostMessagesRoundTripAndHideCorrectAnswer() {
        val q = QuestDto("quiz_x", "quest_quiz_x", "QUIZ", "CHOICE", listOf("a", "b"), emptyList(), 15, 1200.0)
        val snap = Snapshot(seq = 5, quest = q, scores = listOf(10, 5), plan = listOf(q), reroute = RerouteDto(8, false, "JAM", "A1"))
        for (m in listOf<HostMsg>(HostMsg.Welcome(Role.KID, 0), HostMsg.Denied(DenyReason.FULL), HostMsg.SnapshotMsg(snap), HostMsg.RouteMsg(RouteDto(7, "_p~iF~ps|U", 1234.0, 51.0, 7.0)), HostMsg.RouteMsg(null), HostMsg.PositionMsg(PosDto(51.4, 6.7, 90f, 500.0, 7)), HostMsg.PositionMsg(null), HostMsg.Bye)) {
            assertEquals(m, Wire.decodeHost(Wire.encode(m)))
        }
        assertFalse("correct" in Wire.encode(HostMsg.SnapshotMsg(snap)).substringBefore("feedback"), "open quest must not carry the answer")
    }

    @Test fun garbageIsIgnored() {
        assertNull(Wire.decodeClient("not json"))
        assertNull(Wire.decodeClient("""{"t":"hack","x":1}"""))
        assertNull(Wire.decodeHost(""))
    }

    @Test fun lineReaderSplitsAcrossChunksAndDropsOversize() {
        val r = LineReader(maxBytes = 16)
        assertEquals(emptyList(), r.feed("{\"t\":\"pi".toByteArray()))
        assertEquals(listOf("{\"t\":\"ping\"}"), r.feed("ng\"}\n".toByteArray()))
        val big = ByteArray(100) { 'x'.code.toByte() } + "\nok\n".toByteArray()
        assertEquals(listOf("ok"), r.feed(big))
        assertEquals(listOf("a", "b"), LineReader().feed("a\nb\n".toByteArray()))
    }

    private fun hello(n: String = "Tab", age: String = "MINI", v: Int = PROTOCOL_VERSION) = ClientMsg.Hello(n, age, v)

    @Test fun rosterApprovalFlowAndPlayerNumbers() {
        val r = DeviceRoster(maxKids = 2, maxCopilots = 1)
        assertEquals(DeviceRoster.HelloResult.Pending, r.onHello("A", hello("A", "MINI")))
        assertEquals(1, r.pendingRequests().size)
        val a = assertNotNull(r.approve("A", Role.KID))
        assertEquals(0, a.player)
        r.onHello("B", hello("B", "PRO")); assertEquals(1, assertNotNull(r.approve("B", Role.KID)).player)
        r.onHello("C", hello("C")); assertNull(r.approve("C", Role.KID), "kid limit")
        assertNotNull(r.approve("C", Role.COPILOT))
        assertTrue(r.remove("A"))
        r.onHello("D", hello("D")); assertEquals(0, assertNotNull(r.approve("D", Role.KID)).player, "freed player number is reused")
        assertEquals(listOf("MINI", "PRO"), r.ageBands(2, "EXPLORER"))
    }

    @Test fun knownDeviceReconnectsWithoutAskingAgain() {
        val r = DeviceRoster()
        r.onHello("A", hello("A")); r.approve("A", Role.KID)
        val res = r.onHello("A", hello("Neu", "EXPLORER"))
        assertTrue(res is DeviceRoster.HelloResult.Known && res.device.name == "Neu" && res.device.ageBand == "EXPLORER")
        assertTrue(r.pendingRequests().isEmpty())
    }

    @Test fun wrongVersionAndDeny() {
        val r = DeviceRoster()
        assertEquals(DeviceRoster.HelloResult.Rejected(DenyReason.VERSION), r.onHello("A", hello(v = 99)))
        r.onHello("B", hello()); assertTrue(r.deny("B")); assertNull(r.approve("B", Role.KID))
    }

    @Test fun permissionsPerRole() {
        val r = DeviceRoster()
        assertTrue(r.allows(Role.KID, ClientMsg.Answer(1)))
        assertFalse(r.allows(Role.KID, ClientMsg.Reroute(true)), "kids cannot decide detours")
        assertFalse(r.allows(Role.COPILOT, ClientMsg.Answer(1)))
        assertTrue(r.allows(Role.COPILOT, ClientMsg.Break(true)))
        assertTrue(r.allows(Role.KID, ClientMsg.Ping))
    }

    @Test fun ageBandsFallBackToDefault() {
        val r = DeviceRoster()
        r.onHello("A", hello("A", "PRO")); r.approve("A", Role.KID)
        assertEquals(listOf("PRO", "EXPLORER", "EXPLORER"), r.ageBands(3, "EXPLORER"))
    }

    @Test fun restoreKeepsPairingsAcrossRestart() {
        val r = DeviceRoster()
        r.onHello("A", hello("A", "PRO")); val a = r.approve("A", Role.KID)!!
        val r2 = DeviceRoster(); r2.restore(listOf(a))
        assertTrue(r2.onHello("A", hello("A")) is DeviceRoster.HelloResult.Known)
    }

    @Test fun pendingListIsCapped() {
        val r = DeviceRoster(maxPending = 2)
        r.onHello("A", hello()); r.onHello("B", hello())
        assertEquals(DeviceRoster.HelloResult.Rejected(DenyReason.FULL), r.onHello("C", hello()))
        assertEquals(DeviceRoster.HelloResult.Pending, r.onHello("A", hello("A2"))) // bekannte Anfrage darf aktualisieren
        assertEquals(2, r.pendingRequests().size)
    }

    @Test fun toiletPermissions() {
        val r = DeviceRoster()
        assertTrue(r.allows(Role.COPILOT, ClientMsg.ToiletAlarm))
        assertTrue(r.allows(Role.COPILOT, ClientMsg.ToiletResume))
        assertFalse(r.allows(Role.KID, ClientMsg.ToiletAlarm), "kids only ask, the co-driver decides")
        assertTrue(r.allows(Role.KID, ClientMsg.ToiletRequest))
        assertFalse(r.allows(Role.COPILOT, ClientMsg.ToiletRequest))
    }

    @Test fun snapshotCarriesToiletState() {
        val snap = Snapshot(seq = 1, toilet = ToiletDto("HEADING", "Rastplatz", 240.0, 3200.0), toiletRequest = "Mias Tablet")
        assertEquals(snap, (Wire.decodeHost(Wire.encode(HostMsg.SnapshotMsg(snap))) as HostMsg.SnapshotMsg).snapshot)
    }

    @Test fun driveMessageRoundTripsAndAllowsNoTrip() {
        val d = DriveDto("Rovaniemi", 3_000_000.0, 1_234_567.0, 41_000.0, 83, 80, "DK", "Biegen Sie rechts ab", 480.0)
        assertEquals(d, (Wire.decodeHost(Wire.encode(HostMsg.DriveMsg(d))) as HostMsg.DriveMsg).drive)
        assertEquals(null, (Wire.decodeHost(Wire.encode(HostMsg.DriveMsg(null))) as HostMsg.DriveMsg).drive)
    }

    @Test fun driveRoundingKeepsMessagesStable() {
        val a = DriveDto("X", 1000.0, 1234.0, 3_100.0, 83, 80, "DE", "a", 480.0).rounded()
        val b = DriveDto("X", 1000.0, 1240.0, 3_130.0, 84, 80, "DE", "a", 490.0).rounded()
        assertEquals(a, b, "kleine Aenderungen duerfen keine neue Nachricht ausloesen")
        assertEquals(1200.0, a.remainingMeters)
        assertEquals(85, a.speedKmh)
        assertEquals(3_120.0, a.remainingSeconds)
        assertEquals(500.0, a.nextMeters)
    }

    @Test fun driveProgressIsClamped() {
        assertEquals(0f, DriveDto(totalMeters = 0.0).progress)
        assertEquals(0.25f, DriveDto(totalMeters = 1000.0, remainingMeters = 750.0).progress, 1e-6f)
        assertEquals(0f, DriveDto(totalMeters = 1000.0, remainingMeters = 5000.0).progress)
        assertEquals(1f, DriveDto(totalMeters = 1000.0, remainingMeters = -5.0).progress)
    }

    @Test fun oldHostWithoutDriveStillDecodes() {
        // Ein aelteres Hauptgeraet kennt "drive" nicht; ein neueres Geraet ignoriert unbekannte Nachrichten ohne Absturz
        assertEquals(null, Wire.decodeHost("""{"t":"unknown_future_msg"}"""))
    }

    @Test fun breakRequestIsForCopilotsOnly() {
        val r = DeviceRoster()
        assertTrue(r.allows(Role.COPILOT, ClientMsg.BreakRequest()))
        assertTrue(r.allows(Role.COPILOT, ClientMsg.BreakRequest("a1")))
        assertFalse(r.allows(Role.KID, ClientMsg.BreakRequest("a1")))
        assertEquals(ClientMsg.BreakRequest("a1"), Wire.decodeClient(Wire.encode(ClientMsg.BreakRequest("a1"))))
        assertEquals(ClientMsg.BreakRequest(), Wire.decodeClient(Wire.encode(ClientMsg.BreakRequest())))
    }

    @Test fun photoMessagesRoundTripAndPermissions() {
        val req = HostMsg.PhotoRequest("p1", "SCENIC", "Kullaberg")
        assertEquals(req, Wire.decodeHost(Wire.encode(req)))
        assertEquals(HostMsg.PhotoRequest("p2", "RANDOM"), Wire.decodeHost(Wire.encode(HostMsg.PhotoRequest("p2", "RANDOM"))))
        val ans = ClientMsg.PhotoAnswer("p1", true)
        assertEquals(ans, Wire.decodeClient(Wire.encode(ans)))
        val r = DeviceRoster()
        assertTrue(r.allows(Role.COPILOT, ans))
        assertFalse(r.allows(Role.KID, ans), "nur der Beifahrer beantwortet Foto-Bitten")
    }

    @Test fun extrasAndCommandsRoundTripAndRoles() {
        val ex = ExtrasDto(
            tolls = listOf("DK", "SE"), remote = listOf(RemoteDto(450, 620)), goalCollected = 40, goalTarget = 400, nextBreakMin = 25,
            spots = listOf(SpotDto("ICE_CREAM", "Eis Rossi", 12_000.0, 4, "OPEN")), stopoverLabel = "Burg", emergency = EmergencyDto("112", "A40\n51.4, 6.7", listOf(HospitalDto("Klinik", 5))),
        )
        val back = Wire.decodeHost(Wire.encode(HostMsg.ExtrasMsg(ex)))
        assertEquals(HostMsg.ExtrasMsg(ex), back)
        val cmd = ClientMsg.Cmd(Cmds.GO_SPOT, 2)
        assertEquals(cmd, Wire.decodeClient(Wire.encode(cmd)))
        val r = DeviceRoster()
        assertTrue(r.allows(Role.COPILOT, cmd))
        assertFalse(r.allows(Role.KID, cmd), "Kinder duerfen keine Navigationsbefehle geben")
        assertTrue(r.allows(Role.KID, ClientMsg.Cmd(Cmds.GAME, arg = "RHYME")))
        assertTrue(r.allows(Role.KID, ClientMsg.Cmd(Cmds.SERIES)))
        assertFalse(r.allows(Role.KID, ClientMsg.Cmd(Cmds.EMERGENCY)))
        assertFalse(r.allows(Role.COPILOT, ClientMsg.Cmd("rm_rf")), "unbekannte Befehle werden abgelehnt")
    }
}

class LiveFreshnessTest {
    @kotlin.test.Test fun freshStaleAndNeverSeen() {
        kotlin.test.assertFalse(LiveFreshness.isStale(100_000, 110_000, navigating = true))
        kotlin.test.assertFalse(LiveFreshness.isStale(100_000, 115_000, navigating = true)) // genau 15 s: noch aktuell
        kotlin.test.assertTrue(LiveFreshness.isStale(100_000, 115_001, navigating = true))
        kotlin.test.assertTrue(LiveFreshness.isStale(0, 1_000, navigating = true)) // noch nie etwas empfangen
    }

    @kotlin.test.Test fun withoutNavigationNeverStale() {
        kotlin.test.assertFalse(LiveFreshness.isStale(1, 10_000_000, navigating = false))
        kotlin.test.assertFalse(LiveFreshness.isStale(0, 10_000_000, navigating = false))
    }
}

class BreakRequestTest {
    private val send = "{\"t\":\"break_request\",\"id\":\"x1\"}"

    @kotlin.test.Test fun wireCompatibilityBothWays() {
        // alte Anfrage ohne Nummer wird weiter gelesen (id = null)
        kotlin.test.assertEquals(ClientMsg.BreakRequest(null), Wire.decodeClient("{\"t\":\"break_request\"}"))
        // neue Anfrage und unbekannte kuenftige Felder werden toleriert
        kotlin.test.assertEquals(ClientMsg.BreakRequest("x1"), Wire.decodeClient(send))
        kotlin.test.assertEquals(ClientMsg.BreakRequest("x1"), Wire.decodeClient("{\"t\":\"break_request\",\"id\":\"x1\",\"future\":1}"))
        // ohne Nummer wird nichts Ueberfluessiges gesendet
        kotlin.test.assertFalse(Wire.encode(ClientMsg.BreakRequest()).contains("\"id\""))
    }

    @kotlin.test.Test fun replyRoundtripAndUnknownHostMessageIsIgnored() {
        val m = HostMsg.BreakReply("x1", BreakStatus.BUSY)
        kotlin.test.assertEquals(m, Wire.decodeHost(Wire.encode(m)))
        // ein aelteres Geraet kennt den Typ nicht: der Dekoder liefert null statt zu scheitern
        kotlin.test.assertNull(Wire.decodeHost("{\"t\":\"break_reply_from_the_future\",\"id\":\"x\"}"))
    }

    @kotlin.test.Test fun deliveredOnlyAfterMatchingReply() {
        var s = BreakRequestState().send("a", 1_000)
        kotlin.test.assertEquals(BreakPhase.WAITING, s.phase)
        s = s.reply("zzz", BreakStatus.ACCEPTED) // falsche Nummer
        kotlin.test.assertEquals(BreakPhase.WAITING, s.phase)
        s = s.reply("a", BreakStatus.ACCEPTED)
        kotlin.test.assertEquals(BreakPhase.DELIVERED, s.phase)
    }

    @kotlin.test.Test fun busyAndUnavailableAreShownHonestly() {
        kotlin.test.assertEquals(BreakPhase.BUSY, BreakRequestState().send("a", 0).reply("a", BreakStatus.BUSY).phase)
        kotlin.test.assertEquals(BreakPhase.UNAVAILABLE, BreakRequestState().send("a", 0).reply("a", BreakStatus.UNAVAILABLE).phase)
    }

    @kotlin.test.Test fun timeoutAfterTenSecondsAndNoLateConfirmation() {
        var s = BreakRequestState().send("a", 5_000)
        kotlin.test.assertEquals(BreakPhase.WAITING, s.tick(14_999).phase)
        s = s.tick(15_000)
        kotlin.test.assertEquals(BreakPhase.TIMED_OUT, s.phase)
        // eine verspaetete Bestaetigung der alten Anfrage zaehlt nicht
        kotlin.test.assertEquals(BreakPhase.TIMED_OUT, s.reply("a", BreakStatus.ACCEPTED).phase)
    }

    @kotlin.test.Test fun noSilentReplacementWhileWaitingButManualRetryWithNewId() {
        val waiting = BreakRequestState().send("a", 0)
        kotlin.test.assertFalse(waiting.canSend)
        kotlin.test.assertSame(waiting, waiting.send("b", 1))
        val timedOut = waiting.tick(10_000)
        kotlin.test.assertTrue(timedOut.canSend)
        val retry = timedOut.send("b", 20_000)
        kotlin.test.assertEquals("b", retry.id)
        kotlin.test.assertEquals(BreakPhase.WAITING, retry.phase)
        // eine Antwort mit der alten Nummer erledigt die neue Anfrage nicht
        kotlin.test.assertEquals(BreakPhase.WAITING, retry.reply("a", BreakStatus.ACCEPTED).phase)
    }

    @kotlin.test.Test fun replyWithoutOpenRequestIsIgnored() {
        kotlin.test.assertEquals(BreakPhase.IDLE, BreakRequestState().reply("a", BreakStatus.ACCEPTED).phase)
    }
}

class BreakDtoCompatTest {
    @kotlin.test.Test fun oldBreakDtoWithoutDataStampStillDecodes() {
        // Ein aelteres Geraet sendet nur die zwei Pflichtfelder; neue Felder haben sichere Vorgaben
        val dto = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(BreakDto.serializer(), "{\"aheadMeters\":5000.0,\"stopText\":\"Rastplatz\"}")
        kotlin.test.assertEquals(0, dto.detourMinutes)
        kotlin.test.assertFalse(dto.wcKnown) // unbekannt, nie "kein WC"
        kotlin.test.assertEquals(0L, dto.fetchedAtMs)
        kotlin.test.assertNull(dto.checkDate)
    }

    @kotlin.test.Test fun dataStampRoundtrip() {
        val d = BreakDto(5000.0, "Rastplatz", detourMinutes = 3, wcKnown = true, fetchedAtMs = 1_700_000_000_000, osmBaseMs = 1_699_999_000_000, operatorData = false, checkDate = "2026-11-02")
        val json = kotlinx.serialization.json.Json { encodeDefaults = false }
        kotlin.test.assertEquals(d, json.decodeFromString(BreakDto.serializer(), json.encodeToString(BreakDto.serializer(), d)))
    }
}
