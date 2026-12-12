package app.kiloquest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem

@Composable
internal fun ManagePackingOrder(
    available: List<PackItem>,
    savedOrder: List<String>,
    label: (PackItem) -> Int,
    groupLabel: (PackCategory) -> Int,
    save: (List<String>, Set<String>, List<String>) -> Boolean,
) {
    var expected by remember { mutableStateOf<List<String>?>(null) }
    var expectedIds by remember { mutableStateOf(emptySet<String>()) }
    var baseline by remember { mutableStateOf(emptyList<String>()) }
    var draft by remember { mutableStateOf(emptyList<String>()) }
    var failed by remember { mutableStateOf(false) }
    val ids = available.map { it.name }.toSet()
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        enabled = available.groupingBy { it.category }.eachCount().values.any { it > 1 },
        onClick = {
            expected = savedOrder.toList()
            expectedIds = ids
            baseline = packingOrderIds(available, savedOrder)
            draft = baseline
            failed = false
        },
    ) { Text(stringResource(R.string.pack_order_action)) }
    val before = expected ?: return
    val stale = failed || before != savedOrder || expectedIds != ids
    val byId = available.associateBy { it.name }
    val groups = draft.mapNotNull(byId::get).groupBy { it.category }
    AlertDialog(
        title = { Text(stringResource(R.string.pack_order_title)) },
        onDismissRequest = { expected = null },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.pack_order_hint))
                if (stale) Text(stringResource(R.string.pack_order_stale), color = MaterialTheme.colorScheme.error)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    PackCategory.entries.forEach { category ->
                        val group = groups[category].orEmpty()
                        if (group.isNotEmpty()) {
                            Text(stringResource(groupLabel(category)), Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleSmall)
                        }
                        group.forEachIndexed { index, item ->
                            key(item) {
                                val name = stringResource(label(item))
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(name, Modifier.weight(1f))
                                    val up = stringResource(R.string.pack_order_up, name)
                                    val down = stringResource(R.string.pack_order_down, name)
                                    IconButton(
                                        onClick = { movePackingOrder(draft, available, item, -1)?.let { draft = it } },
                                        enabled = !stale && index > 0,
                                        modifier = Modifier.semantics { contentDescription = up },
                                    ) { Text(stringResource(R.string.pack_order_up_arrow), Modifier.clearAndSetSemantics {}) }
                                    IconButton(
                                        onClick = { movePackingOrder(draft, available, item, 1)?.let { draft = it } },
                                        enabled = !stale && index < group.lastIndex,
                                        modifier = Modifier.semantics { contentDescription = down },
                                    ) { Text(stringResource(R.string.pack_order_down_arrow), Modifier.clearAndSetSemantics {}) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !stale && draft != baseline,
                onClick = { if (save(before, expectedIds, draft)) expected = null else failed = true },
            ) { Text(stringResource(R.string.pack_order_save)) }
        },
        dismissButton = { TextButton(onClick = { expected = null }) { Text(stringResource(R.string.pack_order_cancel)) } },
    )
}
