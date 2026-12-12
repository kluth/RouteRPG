package app.kiloquest.ui.kids

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kiloquest.KidsActions
import app.kiloquest.R
import app.kiloquest.SeriesPlaybackUi
import app.kiloquest.UiState

@Composable
internal fun KidsSeriesControls(state: UiState, nav: KidsActions, style: KidsStyle) {
    val latestNav by rememberUpdatedState(nav)
    val playingHere by rememberUpdatedState(!state.remote && state.seriesPlaybackUi == SeriesPlaybackUi.PLAYING)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && playingHere) latestNav.pauseSeries()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (playingHere) latestNav.pauseSeries()
        }
    }

    if (state.navigating && state.curvy) return
    val playback = if (state.remote) null else state.seriesPlaybackUi
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (playback) {
            SeriesPlaybackUi.PLAYING -> StoryControl(style, R.string.series_pause, nav::pauseSeries)
            SeriesPlaybackUi.RESUME -> {
                StoryControl(style, R.string.series_resume) { nav.continueSeries(fromBeginning = false) }
                StoryControl(style, R.string.series_restart) { nav.continueSeries(fromBeginning = true) }
            }
            SeriesPlaybackUi.EDITED -> {
                Text(stringResource(R.string.series_changed), style = kidsText(18), color = style.text)
                StoryControl(style, R.string.series_restart) { nav.continueSeries(fromBeginning = true) }
            }
            SeriesPlaybackUi.VOICE_MISSING -> {
                Text(stringResource(R.string.series_local_voice_missing), style = kidsText(18), color = style.text)
                if (state.seriesCanResume) {
                    StoryControl(style, R.string.series_resume) { nav.continueSeries(fromBeginning = false) }
                    StoryControl(style, R.string.series_restart) { nav.continueSeries(fromBeginning = true) }
                } else StoryControl(style, R.string.kids_tile_series) { nav.continueSeries(fromBeginning = false) }
            }
            SeriesPlaybackUi.READY, null -> StoryControl(style, R.string.kids_tile_series) {
                if (state.remote) nav.tellSeries() else nav.continueSeries(fromBeginning = false)
            }
        }
    }
}

@Composable
private fun StoryControl(style: KidsStyle, id: Int, action: () -> Unit) {
    BigActionButton(stringResource(id), action, style, Modifier.fillMaxWidth(), labelSp = 24)
}
