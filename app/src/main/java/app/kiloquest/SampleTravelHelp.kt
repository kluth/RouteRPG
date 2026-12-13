package app.kiloquest

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.ui.KiloCard
import app.kiloquest.ui.screenColumn

internal fun canOpenSampleTravel(state: UiState): Boolean =
    state.settingsScreen && !state.navigating && !state.kidsScreen && !state.remote &&
        (state.speedKmh?.let { it == 0 } != false)

private enum class SampleSection(@StringRes val title: Int, @StringRes val example: Int) {
    DRIVER(R.string.sample_trip_driver, R.string.sample_trip_driver_example),
    PASSENGER(R.string.sample_trip_passenger, R.string.sample_trip_passenger_example),
}

/** A local walkthrough, with no route, role, clock, device or navigation callbacks. */
@Composable
internal fun SampleTravelHelp(onClose: () -> Unit) {
    var section by remember { mutableStateOf<SampleSection?>(null) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.screenColumn().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sample_trip_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.sample_trip_fictional))
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.sample_trip_close))
            }
            SampleSection.entries.forEach { option ->
                if (section != option) {
                    OutlinedButton(onClick = { section = option }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(option.title))
                    }
                }
            }
            section?.let { current ->
                KiloCard(Modifier.fillMaxWidth()) {
                    Text(stringResource(current.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(current.example))
                }
            }
        }
    }
}
