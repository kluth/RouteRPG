package app.kiloquest

import app.kiloquest.link.*
import org.junit.Assert.*
import org.junit.Test

class ChildLinkStateTest {
    @Test fun reconnectDoesNotExposeAStalePositionOrEnableToiletRequest() {
        val state = ClientState(status = ClientStatus.CONNECTED, role = Role.KID, hostName = "Test",
            pos = PosDto(1.0, 2.0, null, 0.0, 1))
        val lost = state.withoutLiveChildData(ClientStatus.LOST)
        assertEquals(Role.KID, lost.role)
        assertEquals("Test", lost.hostName)
        assertNull(lost.pos)
        assertFalse(lost.hasLiveChildSnapshot)
        assertFalse(lost.withoutLiveChildData(ClientStatus.CONNECTED).hasLiveChildSnapshot)
    }
}
