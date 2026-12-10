package app.kiloquest.car

import app.kiloquest.UiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkedQuizActionTest {
    private val parked = UiState().let {
        it.copy(settings = it.settings.copy(carParkedGames = true), navigating = true, speedKmh = 0)
    }

    @Test fun delayedActionsFromTheParkedTemplateIgnoreMovementAndUnknownSpeed() {
        var current = parked
        var opened = 0
        var answered = 0
        var advanced = 0
        val open = parkedQuizAction({ true }, { current }) { opened++ }
        val answer = parkedQuizAction({ true }, { current }) { answered++ }
        val next = parkedQuizAction({ true }, { current }) { advanced++ }
        assertTrue(current.isParkedForGames())

        for (speed in listOf(20, PARKED_MAX_KMH, null)) {
            current = parked.copy(speedKmh = speed)
            open.onClick()
            answer.onClick()
            next.onClick()
        }
        assertEquals(listOf(0, 0, 0), listOf(opened, answered, advanced))

        current = parked
        open.onClick()
        answer.onClick()
        next.onClick()
        assertEquals(listOf(1, 1, 1), listOf(opened, answered, advanced))
    }

    @Test fun capturedCallbackReadsCurrentSettingsAndNavigation() {
        var current = parked
        var ran = 0
        val click = parkedQuizAction({ true }, { current }) { ran++ }
        current = parked.copy(settings = parked.settings.copy(carParkedGames = false))
        click.onClick()
        current = parked.copy(navigating = false)
        click.onClick()
        assertEquals(0, ran)
        current = parked
        click.onClick()
        assertEquals(1, ran)
    }

    @Test fun hiddenScreenOrRevokedSessionCannotRunAnOldCallback() {
        var online = true
        var visible = true
        var ran = 0
        val click = parkedQuizAction({ online && visible }, { parked }) { ran++ }
        visible = false
        click.onClick()
        visible = true
        online = false
        click.onClick()
        assertEquals(0, ran)
        online = true
        click.onClick()
        assertEquals(1, ran)
    }
}
