package app.kiloquest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackItem

@Composable
internal fun ManagePackingPins(
    available: List<PackItem>,
    pinned: List<String>,
    label: (PackItem) -> Int,
    save: (List<String>, List<String>) -> Boolean,
) {
    var before by remember { mutableStateOf<List<String>?>(null) }
    var selected by remember { mutableStateOf(emptyList<String>()) }
    var failed by remember { mutableStateOf(false) }
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        onClick = {
            before = pinned.toList()
            selected = pinned.distinct().filter { name -> PackItem.entries.any { it.name == name } }.take(MAX_PACKING_PINS)
            failed = false
        },
    ) { Text(stringResource(R.string.pack_pins_action)) }
    val expected = before ?: return
    // Keep an existing pin removable when trip conditions remove its row, e.g. after changing camping.
    val options = (available + PackItem.entries.filter { it.name in expected }).distinct()
    val stale = pinned != expected || failed
    AlertDialog(
        onDismissRequest = { before = null },
        title = { Text(stringResource(R.string.pack_pins_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.pack_pins_hint, MAX_PACKING_PINS))
                if (stale) Text(stringResource(R.string.pack_pins_stale), color = MaterialTheme.colorScheme.error)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    options.forEach { item ->
                        val chosen = item.name in selected
                        val applicable = item in available
                        val enabled = !stale && (chosen || (applicable && selected.size < MAX_PACKING_PINS))
                        val name = stringResource(label(item))
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(chosen, enabled = enabled, role = Role.Checkbox) {
                                selected = if (chosen) selected - item.name else selected + item.name
                            }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked = chosen, onCheckedChange = null, enabled = enabled)
                            Text(if (applicable) name else stringResource(R.string.pack_pins_unavailable, name))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !stale && selected != expected,
                onClick = { if (save(expected, selected)) before = null else failed = true },
            ) { Text(stringResource(R.string.pack_pins_save)) }
        },
        dismissButton = { TextButton(onClick = { before = null }) { Text(stringResource(R.string.pack_pins_cancel)) } },
    )
}
