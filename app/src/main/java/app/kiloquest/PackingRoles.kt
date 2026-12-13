package app.kiloquest

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingRole

internal fun packingRoleFor(roles: Map<String, String>, item: PackItem): PackingRole? =
    PackingRole.entries.firstOrNull { it.name == roles[item.name] }

internal fun packingRolesInList(available: List<PackItem>, roles: Map<String, String>): Set<PackingRole> =
    available.mapNotNull { packingRoleFor(roles, it) }.toSet()

internal fun packingRoleScope(
    selected: PackingRole?, available: List<PackItem>, roles: Map<String, String>, bagScope: Set<String>?,
): Set<String>? {
    if (selected == null) return bagScope
    return available.filter { (bagScope == null || it.name in bagScope) && packingRoleFor(roles, it) == selected }
        .map { it.name }.toSet()
}

@StringRes
internal fun packingRoleLabel(role: PackingRole): Int = when (role) {
    PackingRole.ADULTS -> R.string.packing_role_adults
    PackingRole.PASSENGERS -> R.string.packing_role_passengers
    PackingRole.TOGETHER -> R.string.packing_role_together
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackingRoleFilters(available: Set<PackingRole>, selected: PackingRole?, select: (PackingRole?) -> Unit) {
    Text(stringResource(R.string.packing_role_filter_title), style = MaterialTheme.typography.labelLarge)
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(selected == null, { select(null) }, label = { Text(stringResource(R.string.packing_role_all)) })
        PackingRole.entries.filter { it in available }.forEach { role ->
            FilterChip(selected == role, { select(role) }, label = { Text(stringResource(packingRoleLabel(role))) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackingRoleEditor(label: String, role: PackingRole?, editable: Boolean, change: (PackingRole?) -> Unit) {
    var open by remember(role, editable) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (role != null) {
            Text(
                stringResource(R.string.packing_role_assigned, stringResource(packingRoleLabel(role))),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (editable) {
            val a11y = stringResource(
                if (open) R.string.packing_role_close_item else R.string.packing_role_edit_item, label,
            )
            TextButton(
                onClick = { open = !open },
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = a11y },
            ) {
                Text(
                    stringResource(if (open) R.string.packing_role_close else R.string.packing_role_edit),
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
        if (editable && open) {
            Text(stringResource(R.string.packing_role_scope_note), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.selectableGroup()) {
                FilterChip(
                    selected = role == null,
                    onClick = { change(null); open = false },
                    label = { Text(stringResource(R.string.packing_role_none)) },
                )
                PackingRole.entries.forEach { option ->
                    val choice = stringResource(packingRoleLabel(option))
                    FilterChip(
                        selected = role == option,
                        onClick = { change(option); open = false },
                        label = { Text(choice, modifier = Modifier.clearAndSetSemantics { }) },
                        modifier = Modifier.semantics { contentDescription = choice },
                    )
                }
            }
        }
    }
}
