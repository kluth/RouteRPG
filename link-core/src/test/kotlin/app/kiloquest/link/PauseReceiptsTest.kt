package app.kiloquest.link

import kotlin.test.*

class PauseReceiptsTest {
    private val a = "3b61b1a7-6ed0-4889-8687-12a4b3131cd2"
    private val b = "f26ed2be-a340-4dd4-a597-39c49edbff29"

    @Test fun v1DefaultsOffAndWireRoundTripsNewFramesWithoutChangingLegacy() {
        assertFalse((Wire.decodeHost("""{"t":"welcome","role":"COPILOT","player":0}""") as HostMsg.Welcome).pauseReceipt)
        val newHello = HostMsg.Welcome(Role.COPILOT, 0, pauseReceipt = true)
        assertEquals(newHello, Wire.decodeHost(Wire.encode(newHello)))
        assertEquals(ClientMsg.BreakRequest, Wire.decodeClient("""{"t":"break_request"}"""))
        assertEquals(ClientMsg.PauseWish(a), Wire.decodeClient(Wire.encode(ClientMsg.PauseWish(a))))
    }

    @Test fun receiptBelongsOnlyToCurrentConnectionRequestAndDeadline() {
        val peer = Any()
        val pending = PauseAttempt(peer, b, 5_000)
        assertNull(pending.receipt(peer, HostMsg.PauseReceipt(a, true), 5_001))
        assertNull(pending.receipt(Any(), HostMsg.PauseReceipt(b, true), 5_001))
        assertEquals(PauseDelivery.RECEIVED, pending.receipt(peer, HostMsg.PauseReceipt(b, true), 14_999))
        assertEquals(PauseDelivery.UNAVAILABLE, pending.receipt(peer, HostMsg.PauseReceipt(b, false), 14_999))
        assertEquals(PauseDelivery.UNCONFIRMED, pending.receipt(peer, HostMsg.PauseReceipt(b, true), 15_000))
        assertFalse(pending.isPending(15_000))
    }

    @Test fun syntheticWireReceiptOnlyAfterInMemoryStoreAndOnlyForEligiblePassenger() {
        val inbox = PauseInbox<Any>()
        val peer = Any()
        val roleCheck = DeviceRoster()
        val wish = assertIs<ClientMsg.PauseWish>(Wire.decodeClient(Wire.encode(ClientMsg.PauseWish(a))))
        assertFalse(roleCheck.allows(Role.KID, wish))
        assertTrue(roleCheck.allows(Role.COPILOT, wish))
        assertNull(inbox.receive(peer, Any(), Role.COPILOT, true, wish))
        assertNull(inbox.receive(peer, peer, Role.KID, true, wish))
        assertNull(inbox.receive(peer, null, null, true, wish))
        assertEquals(HostMsg.PauseReceipt(a, false), inbox.receive(peer, peer, Role.COPILOT, false, wish))
        assertNull(inbox.receive(peer, peer, Role.COPILOT, true, ClientMsg.PauseWish("not-a-random-id")))
        assertEquals(0, inbox.count)
        val receipt = assertNotNull(inbox.receive(peer, peer, Role.COPILOT, true, wish))
        assertEquals(1, inbox.count)
        assertEquals(PauseDelivery.RECEIVED, PauseAttempt(peer, a, 0).receipt(
            peer, assertIs<HostMsg.PauseReceipt>(Wire.decodeHost(Wire.encode(receipt))), 1))
        inbox.receive(peer, peer, Role.COPILOT, true, wish)
        inbox.receive(peer, peer, Role.COPILOT, true, ClientMsg.PauseWish(b))
        assertEquals(1, inbox.count)
        val replacement = Any()
        inbox.receive(replacement, replacement, Role.COPILOT, true, wish)
        inbox.forget(peer)
        assertEquals(1, inbox.count)
        inbox.clear()
        assertEquals(0, inbox.count)
    }
}
