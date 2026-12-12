package app.kiloquest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingBag
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackingBagFilters(bags: List<PackingBag>, selected: String, onSelect: (String) -> Unit) {
    Text(stringResource(R.string.packing_bags_filter), Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected == ALL_PACKING_BAGS, { onSelect(ALL_PACKING_BAGS) },
            label = { Text(stringResource(R.string.packing_bags_all)) })
        FilterChip(selected == UNASSIGNED_PACKING_BAG, { onSelect(UNASSIGNED_PACKING_BAG) },
            label = { Text(stringResource(R.string.packing_bags_unassigned)) })
        bags.forEach { bag ->
            key(bag.id) {
                FilterChip(selected == bag.id, { onSelect(bag.id) }, label = { Text(bag.name) })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManagePackingBags(
    available: List<PackItem>,
    saved: List<PackingBag>,
    label: (PackItem) -> Int,
    save: (List<PackingBag>, List<PackingBag>) -> Boolean,
) {
    var before by remember { mutableStateOf<List<PackingBag>?>(null) }
    var draft by remember { mutableStateOf(emptyList<PackingBag>()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    OutlinedButton(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = before == null, onClick = {
        before = saved
        draft = saved
        selected = draft.firstOrNull()?.id
        name = ""
        failed = false
    }) { Text(stringResource(R.string.packing_bags_title)) }
    val expected = before ?: return
    val current = draft.firstOrNull { it.id == selected }
    val stale = failed || expected != saved
    val goodName = canAddPackingBag(name, draft)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    enabled = !stale && expected != draft,
                    onClick = { if (save(expected, draft)) before = null else failed = true },
                ) { Text(stringResource(R.string.packing_bags_save)) }
                TextButton(onClick = { before = null }) { Text(stringResource(R.string.packing_bags_cancel)) }
            }
            Text(stringResource(R.string.packing_bags_hint))
            if (stale) Text(stringResource(R.string.packing_bags_stale), color = MaterialTheme.colorScheme.error)
            if (draft.size < MAX_PACKING_BAGS) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(96) },
                    enabled = !stale, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(stringResource(R.string.packing_bags_name)) },
                    isError = name.isNotBlank() && !goodName,
                    supportingText = {
                        if (name.isNotBlank() && !goodName) Text(stringResource(R.string.packing_bags_name_error, MAX_PACKING_BAG_NAME))
                    },
                )
                TextButton(enabled = !stale && goodName, onClick = {
                    val entered = packingBagName(name) ?: return@TextButton
                    val newBag = PackingBag(UUID.randomUUID().toString(), entered)
                    draft = draft + newBag
                    selected = newBag.id
                    name = ""
                }) { Text(stringResource(R.string.packing_bags_add)) }
            } else Text(stringResource(R.string.packing_bags_limit, MAX_PACKING_BAGS))
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                draft.forEach { bag ->
                    key(bag.id) {
                        FilterChip(selected == bag.id, { selected = bag.id },
                            label = { Text(bag.name) }, enabled = !stale)
                    }
                }
            }
            if (current != null) {
                TextButton(enabled = !stale, onClick = {
                    draft = draft.filterNot { it.id == current.id }
                    selected = draft.firstOrNull()?.id
                }) { Text(stringResource(R.string.packing_bags_remove)) }
                available.forEach { item ->
                    key(item) {
                        val checked = item.name in current.items
                        val other = draft.firstOrNull { it.id != current.id && item.name in it.items }
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = !stale, role = Role.Checkbox) {
                                draft = togglePackingBagItem(draft, current.id, item)
                            }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked, onCheckedChange = null, enabled = !stale)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(label(item)))
                                if (other != null) Text(stringResource(R.string.packing_bags_assigned_to, other.name),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
