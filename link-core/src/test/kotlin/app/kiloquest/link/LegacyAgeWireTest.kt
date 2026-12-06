package app.kiloquest.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** v1 compatibility fixtures, not a test of what the Android client actually sends. */
class LegacyAgeWireTest {
    @Test fun v1HostAcceptsNeutralHelloWithImplicitVersion() {
        val frame = """{"t":"hello","name":"Fixture tablet","ageBand":"UNKNOWN"}""" + "\n"
        val hello = assertIs<ClientMsg.Hello>(Wire.decodeClient(frame))
        assertEquals(1, hello.version)
        assertEquals("Fixture tablet", hello.name)
        assertEquals("UNKNOWN", hello.ageBand)
        assertEquals(frame, Wire.encode(ClientMsg.Hello("Fixture tablet", "UNKNOWN")))

        val roster = DeviceRoster()
        assertEquals(DeviceRoster.HelloResult.Pending, roster.onHello("fixture", hello))
        assertNull(roster.device("fixture"), "Hello does not itself approve a role")
        assertEquals(Role.COPILOT, assertNotNull(roster.approve("fixture", Role.COPILOT)).role)
    }

    @Test fun v1HelloRequiresNonNullAgeField() {
        assertNull(Wire.decodeClient("""{"t":"hello","name":"Fixture tablet"}"""))
        assertNull(Wire.decodeClient("""{"t":"hello","name":"Fixture tablet","ageBand":null}"""))
    }

    @Test fun onlyApprovedChildRoleAllowsAgeUpdatesAndAffectsPlayerBands() {
        val hello = assertIs<ClientMsg.Hello>(
            Wire.decodeClient("""{"t":"hello","name":"Fixture tablet","ageBand":"UNKNOWN"}""")
        )
        val age = assertIs<ClientMsg.Age>(Wire.decodeClient("""{"t":"age","band":"PRO"}"""))
        val roster = DeviceRoster()
        assertEquals(DeviceRoster.HelloResult.Pending, roster.onHello("child-fixture", hello))
        assertEquals(DeviceRoster.HelloResult.Pending, roster.onHello("copilot-fixture", hello))
        assertNull(roster.setAge("child-fixture", age.band), "pending devices are not players")
        assertNull(roster.setAge("copilot-fixture", age.band), "pending devices are not players")
        val child = assertNotNull(roster.approve("child-fixture", Role.KID))
        val copilot = assertNotNull(roster.approve("copilot-fixture", Role.COPILOT))
        assertEquals(0, child.player)
        assertEquals(-1, copilot.player)
        assertTrue(roster.allows(child.role, age))
        assertFalse(roster.allows(copilot.role, age))
        // DeviceRoster.setAge is a mutation helper; the host checks allows() before invoking it.
        assertNotNull(roster.setAge(child.address, age.band))
        assertEquals(listOf("PRO", "EXPLORER"), roster.ageBands(2, "EXPLORER"))
    }
}
