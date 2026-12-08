package app.kiloquest.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaneCenterSafetyTest {
    private fun lanes(vararg valid: Boolean) =
        LaneGuidance(120.0, valid.map { Lane(listOf("straight"), it, it) })

    @Test
    fun `outer lanes alone do not produce a middle instruction`() {
        val three = lanes(true, false, true)
        val four = lanes(true, false, false, true)
        assertEquals(LaneHint.ANY, three.hint())
        assertEquals(LaneHint.ANY, four.hint())
        val announcer = LaneAnnouncer(listOf(three))
        assertNull(announcer.next(50.0))
        assertEquals(three, announcer.current(50.0))
    }

    @Test
    fun `center and side controls are retained`() {
        assertEquals(LaneHint.MIDDLE, lanes(false, true, false).hint())
        assertEquals(LaneHint.MIDDLE, lanes(false, true, true, false).hint())
        assertEquals(LaneHint.LEFT, lanes(true, false).hint())
        assertEquals(LaneHint.RIGHT, lanes(false, true).hint())
    }

    @Test
    fun `middle always references usable center lanes`() {
        for (n in 2..8) for (mask in 0 until (1 shl n)) {
            val p = BooleanArray(n) { (mask and (1 shl it)) != 0 }
            if (lanes(*p).hint() == LaneHint.MIDDLE) {
                assertEquals(true, p[(n - 1) / 2], "lane count $n, mask $mask")
                assertEquals(true, p[n / 2], "lane count $n, mask $mask")
            }
        }
    }
}
