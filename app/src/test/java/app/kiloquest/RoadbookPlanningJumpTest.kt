package app.kiloquest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoadbookPlanningJumpTest {
    @Test fun resolvesOnlyValidUnfinishedStagesInPlanning() {
        assertEquals(0, roadbookPlanningJumpIndex(3, 0, navigating = false, speedKmh = null))
        assertEquals(2, roadbookPlanningJumpIndex(3, 2, navigating = false, speedKmh = 0))
        assertNull(roadbookPlanningJumpIndex(0, 0, navigating = false, speedKmh = 0))
        assertNull(roadbookPlanningJumpIndex(3, 3, navigating = false, speedKmh = null))
        assertNull(roadbookPlanningJumpIndex(3, -1, navigating = false, speedKmh = null))
        assertNull(roadbookPlanningJumpIndex(3, null, navigating = false, speedKmh = null))
    }

    @Test fun hidesActionDuringLiveGuidanceAndKnownMotion() {
        assertNull(roadbookPlanningJumpIndex(3, 1, navigating = true, speedKmh = null))
        assertNull(roadbookPlanningJumpIndex(3, 1, navigating = false, speedKmh = 1))
    }
}
