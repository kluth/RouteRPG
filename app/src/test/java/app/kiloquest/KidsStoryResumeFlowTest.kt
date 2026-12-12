package app.kiloquest

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.kiloquest.game.AgeBand
import app.kiloquest.ui.KiloQuestTheme
import app.kiloquest.ui.kids.KidsMore
import app.kiloquest.ui.kids.rememberKidsStyle
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w390dp-h844dp-port-notnight-xxhdpi")
class KidsStoryResumeFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun text(id: Int) = rule.onNodeWithText(rule.activity.getString(id))
    private fun nextTapReady() {
        rule.mainClock.advanceTimeBy(750)
        rule.runOnIdle { ShadowSystemClock.advanceBy(Duration.ofMillis(1000)) }
    }

    @Test fun realMoreStoryTileOffersExplicitContinueAndRestartAndStopsWhenLeaving() {
        val story = BundledStory(1, Locale.ENGLISH, "An owl. A key. A light.")
        var cursor: BundledStoryCursor? = BundledStoryCursor(1, story.key, 1)
        val state = mutableStateOf(UiState(ageBand = AgeBand.MINI, seriesPlaybackUi = SeriesPlaybackUi.RESUME))
        val visible = mutableStateOf(true)
        val spoken = mutableListOf<String>()
        var queueToken: String? = null
        var finished = false
        var stops = 0
        val player = BundledStoryPlayback({ cursor }, { cursor = it }, { line, _, token ->
            spoken += line; queueToken = token; true
        }, { stops++ }, { state.value = state.value.copy(seriesPlaybackUi = it) }, { finished = true })
        val nav = object : KidsActions {
            override fun answerQuest(choice: Int?) = Unit
            override fun skipQuest() = Unit
            override fun dismissFeedback() = Unit
            override fun showKids(show: Boolean) = Unit
            override fun requestToilet() = Unit
            override fun setAvatar(emoji: String) = Unit
            override fun setRealMap(on: Boolean) = Unit
            override fun pauseSeries() = player.pause()
            override fun continueSeries(fromBeginning: Boolean) = player.start(story, fromBeginning)
        }

        rule.setContent {
            KiloQuestTheme(dark = false) {
                if (visible.value) KidsMore(state.value, nav, rememberKidsStyle(AgeBand.MINI), {}, {}, {})
            }
        }
        nextTapReady()
        // The pre-existing More tile debounces System.currentTimeMillis(), not Compose's test clock.
        Thread.sleep(450)
        text(R.string.kids_tile_series).performScrollTo().performClick()
        text(R.string.series_resume).assertIsDisplayed()
        text(R.string.series_restart).assertIsDisplayed()
        rule.runOnIdle { assertTrue(spoken.isEmpty()) }
        nextTapReady()
        text(R.string.series_resume).performClick()
        text(R.string.series_pause).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(story.sections[1]), spoken)
            assertFalse(finished)
            visible.value = false
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertEquals(1, stops)
            player.callback(queueToken, done = true)
            assertEquals(1, cursor!!.next)
            assertFalse(finished)
            visible.value = true
        }
        nextTapReady()
        // The pre-existing More tile debounces System.currentTimeMillis(), not Compose's test clock.
        Thread.sleep(450)
        text(R.string.kids_tile_series).performScrollTo().performClick()
        nextTapReady()
        text(R.string.series_restart).performClick()
        text(R.string.series_pause).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(story.sections[1], story.sections[0]), spoken)
            assertNull(cursor)
            assertFalse(finished)
        }
    }

    @Test fun actualStoryPickerShowsNeutralCompletedTitleAndNeverStartsSoundUntilSelected() {
        val state = mutableStateOf(UiState(ageBand = AgeBand.MINI, seriesPlaybackUi = SeriesPlaybackUi.RESUME,
            seriesReplayCount = 1))
        val selected = mutableListOf<Int>()
        var stops = 0
        val nav = object : KidsActions {
            override fun answerQuest(choice: Int?) = Unit
            override fun skipQuest() = Unit
            override fun dismissFeedback() = Unit
            override fun showKids(show: Boolean) = Unit
            override fun requestToilet() = Unit
            override fun setAvatar(emoji: String) = Unit
            override fun setRealMap(on: Boolean) = Unit
            override fun replaySeries(episode: Int) {
                selected += episode
                state.value = state.value.copy(seriesPlaybackUi = SeriesPlaybackUi.PLAYING)
            }
            override fun pauseSeries() {
                stops++
                state.value = state.value.copy(seriesPlaybackUi = SeriesPlaybackUi.RESUME)
            }
        }
        rule.setContent {
            KiloQuestTheme(dark = false) {
                KidsMore(state.value, nav, rememberKidsStyle(AgeBand.MINI), {}, {}, {})
            }
        }
        nextTapReady()
        Thread.sleep(450)
        text(R.string.kids_tile_series).performScrollTo().performClick()
        text(R.string.series_replay_list).performScrollTo().performClick()
        text(R.string.series_replay_neutral).performScrollTo().assertIsDisplayed()
        val names = rule.activity.resources.getStringArray(R.array.series_replay_titles)
        fun episode(index: Int) = rule.onNodeWithText(rule.activity.getString(R.string.series_replay_episode, index, names[index - 1]))
        episode(2).assertDoesNotExist()
        rule.runOnIdle { assertTrue(selected.isEmpty()) }
        episode(1).performScrollTo().performClick()
        text(R.string.series_pause).performScrollTo().performClick()
        text(R.string.series_resume).performScrollTo().assertIsDisplayed()
        rule.runOnIdle { assertEquals(listOf(1), selected); assertEquals(1, stops) }
    }
}
