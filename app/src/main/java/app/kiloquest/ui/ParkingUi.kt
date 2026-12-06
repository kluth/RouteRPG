package app.kiloquest.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.NavController
import app.kiloquest.R
import app.kiloquest.UiState
import app.kiloquest.nav.Parking
import app.kiloquest.nav.ParkingAccuracy
import java.text.DateFormat
import java.util.Date

/**
 * Parkplatz-Merker (Issue #11) im Beifahrer-Menue: nur auf bewusste Aktion, nur im Stand, lokal, loeschbar.
 * Notiz und Position gleichberechtigt; die Notiz braucht keine Standortfreigabe. Genauigkeit wird angezeigt, nie vorgetaeuscht.
 */
@Composable
fun ParkingCard(state: UiState, nav: NavController) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmReplace by rememberSaveable { mutableStateOf(false) }
    val mark = state.parking
    val moving = !Parking.canSaveWhileMoving(state.speedKmh)
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.parking_title), style = MaterialTheme.typography.titleMedium)
            if (mark == null) {
                Text(stringResource(R.string.parking_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                mark.note?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                if (mark.position != null) {
                    Text(
                        mark.accuracyMeters?.let { stringResource(R.string.parking_saved_position_acc, Math.round(it).toInt()) } ?: stringResource(R.string.parking_saved_position_noacc),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(stringResource(R.string.parking_saved_note_only), style = MaterialTheme.typography.bodyMedium)
                }
                Text(stringResource(R.string.parking_saved_at, fmt.format(Date(mark.savedAtMs))), style = MaterialTheme.typography.bodySmall)
            }
            if (moving) Text(stringResource(R.string.parking_moving), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { if (mark != null) confirmReplace = true else editing = true },
                    enabled = !moving, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) { Text(stringResource(if (mark == null) R.string.parking_save else R.string.parking_replace)) }
                if (mark != null) OutlinedButton(onClick = nav::deleteParking, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(stringResource(R.string.parking_delete)) }
            }
            Text(stringResource(R.string.parking_local_hint), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmReplace) {
        AlertDialog(
            onDismissRequest = { confirmReplace = false },
            title = { Text(stringResource(R.string.parking_overwrite_title)) },
            text = { Text(stringResource(R.string.parking_overwrite_msg)) },
            confirmButton = { TextButton(onClick = { confirmReplace = false; editing = true }) { Text(stringResource(R.string.parking_overwrite_ok)) } },
            dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text(stringResource(R.string.dlg_cancel)) } },
        )
    }
    if (editing) ParkingEditor(state, nav, onDone = { editing = false })
}

@Composable
private fun ParkingEditor(state: UiState, nav: NavController, onDone: () -> Unit) {
    var note by rememberSaveable { mutableStateOf("") }
    var withPosition by rememberSaveable { mutableStateOf(false) }
    val hasPermission = nav.hasLocationPermission()
    // Alter des letzten Fixes jetzt; ohne Fix gibt es keine Position (die Notiz geht trotzdem)
    val ageMs = if (state.fixElapsedMs > 0) android.os.SystemClock.elapsedRealtime() - state.fixElapsedMs else null
    val accuracy = Parking.assess(state.accuracyMeters, ageMs)
    val positionUsable = hasPermission && state.position != null && ageMs != null && ageMs in 0..Parking.FIX_MAX_AGE_MS
    val canSave = note.isNotBlank() || (withPosition && positionUsable)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(stringResource(R.string.parking_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    note, { note = it.take(Parking.MAX_NOTE) }, label = { Text(stringResource(R.string.parking_note_label)) },
                    supportingText = { Text(stringResource(R.string.parking_note_hint)) }, modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val label = stringResource(R.string.parking_add_position)
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = withPosition && positionUsable, onCheckedChange = { withPosition = it }, enabled = positionUsable, modifier = Modifier.semantics { contentDescription = label })
                }
                val acc = state.accuracyMeters?.let { Math.round(it).toInt() }
                Text(
                    when {
                        !hasPermission -> stringResource(R.string.parking_no_permission)
                        accuracy == ParkingAccuracy.GOOD && acc != null -> stringResource(R.string.parking_acc_good, acc)
                        accuracy == ParkingAccuracy.WEAK && acc != null -> stringResource(R.string.parking_acc_weak, acc)
                        else -> stringResource(R.string.parking_acc_none)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (accuracy == ParkingAccuracy.WEAK) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        confirmButton = { TextButton(enabled = canSave, onClick = { if (nav.saveParking(note, withPosition && positionUsable)) onDone() }) { Text(stringResource(R.string.parking_save)) } },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.dlg_cancel)) } },
    )
}
