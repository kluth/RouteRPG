package app.kiloquest.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Roster candidate checks. The Android transport and persisted preferences are outside this suite. */
class HostAgePrivacyTest {
    @Test fun unknownReconnectPreservesApprovedChildAgeAndUpdatesName() {
        val roster = DeviceRoster()
        roster.onHello("child", ClientMsg.Hello("Old name", "MINI"))
        val approved = assertNotNull(roster.approve("child", Role.KID))
        assertEquals("MINI", approved.ageBand)
        assertEquals(0, approved.player)
        val reconnect = assertIs<DeviceRoster.HelloResult.Known>(
            roster.onHello("child", ClientMsg.Hello("New name", "UNKNOWN"))
        )
        assertEquals(approved.copy(name = "New name"), reconnect.device)
        assertEquals("PRO", assertNotNull(roster.setAge("child", "PRO")).ageBand)
        assertNull(roster.setAge("child", "UNKNOWN"))
        assertEquals(listOf("PRO"), roster.ageBands(1, "EXPLORER"))
    }

    @Test fun restoredAndNewCopilotsNeverRetainLegacyBandsInRoster() {
        val legacy = Device("legacy", "Navigation", Role.COPILOT, -1, "PRO")
        val child = Device("child", "Games", Role.KID, 0, "MINI")
        val roster = DeviceRoster()
        roster.restore(listOf(legacy, child))
        assertEquals(listOf(legacy.copy(ageBand = "UNKNOWN"), child), roster.devices())
        val reconnect = assertIs<DeviceRoster.HelloResult.Known>(
            roster.onHello("legacy", ClientMsg.Hello("New navigation", "PRO"))
        )
        assertEquals(legacy.copy(name = "New navigation", ageBand = "UNKNOWN"), reconnect.device)
        roster.onHello("new", ClientMsg.Hello("New tablet", "EXPLORER"))
        val approved = assertNotNull(roster.approve("new", Role.COPILOT))
        assertEquals(Device("new", "New tablet", Role.COPILOT, -1, "UNKNOWN"), approved)
        assertNull(roster.setAge("new", "PRO"))
        assertEquals("UNKNOWN", roster.device("new")?.ageBand)
        assertEquals(listOf("MINI"), roster.ageBands(1, "EXPLORER"))
    }

    @Test fun pendingHandleIsStableOnlyWhileNameAndLegacyBandAreUnchanged() {
        val roster = DeviceRoster()
        fun join(name: String, band: String): JoinRequest {
            assertEquals(DeviceRoster.HelloResult.Pending, roster.onHello("fixture", ClientMsg.Hello(name, band)))
            return roster.pendingRequests().single()
        }
        val original = join("A".repeat(45), "MINI")
        assertEquals("A".repeat(40), original.name)
        assertEquals("fixture", original.address)
        assertFailsWith<NoSuchMethodException> { JoinRequest::class.java.getMethod("getAgeBand") }
        assertSame(original, join("A".repeat(45), "MINI"))
        val revised = join("A".repeat(45), "EXPLORER")
        assertNotSame(original, revised)
        val renamed = join("B", "EXPLORER")
        assertNotSame(revised, renamed)
        assertEquals("B", renamed.name)
        assertEquals("EXPLORER", assertNotNull(roster.approve("fixture", Role.KID)).ageBand)
    }
}
