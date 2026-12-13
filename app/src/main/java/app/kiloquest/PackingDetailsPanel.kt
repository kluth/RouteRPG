package app.kiloquest

import android.content.ClipData
import android.content.ClipboardManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.CustomPackingItem
import app.kiloquest.nav.MAX_CUSTOM_PACKING
import app.kiloquest.nav.MAX_CUSTOM_PACKING_LABEL
import app.kiloquest.nav.PackCategory
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingItemNotes
import app.kiloquest.nav.PackingSymbol
import app.kiloquest.nav.PlannedTrip
import app.kiloquest.nav.packingDayIsSupported
import java.time.LocalDate

private enum class PackingDetailView { CUSTOM, NEED, EXPIRY }

@Composable
internal fun PackingDetailsPanel(nav: NavController, plan: PlannedTrip, checklist: PackingChecklist, editable: Boolean) {
    var view by remember(plan.id) { mutableStateOf<PackingDetailView?>(null) }
    val apply: ((PlannedTrip) -> PlannedTrip?) -> Boolean = { nav.editPackingDetails(plan, it) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DetailButton(R.string.packing_detail_custom) {
            view = if (view == PackingDetailView.CUSTOM) null else PackingDetailView.CUSTOM
        }
        DetailButton(R.string.packing_detail_need) {
            view = if (view == PackingDetailView.NEED) null else PackingDetailView.NEED
        }
        DetailButton(R.string.packing_detail_expiry) {
            view = if (view == PackingDetailView.EXPIRY) null else PackingDetailView.EXPIRY
        }
        when (view) {
            PackingDetailView.CUSTOM -> OwnPacking(plan, editable, apply)
            PackingDetailView.NEED, PackingDetailView.EXPIRY -> key(view) {
                PackingNotesPanel(plan, checklist, view == PackingDetailView.EXPIRY, editable, apply)
            }
            null -> Unit
        }
    }
}

@Composable
private fun OwnPacking(plan: PlannedTrip, editable: Boolean, apply: ((PlannedTrip) -> PlannedTrip?) -> Boolean) {
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(PackCategory.CAR) }
    var categories by remember { mutableStateOf(false) }
    var symbol by remember { mutableStateOf<PackingSymbol?>(null) }
    Text(stringResource(R.string.packing_detail_custom), Modifier.semantics { heading() })
    if (plan.customPacking.isEmpty()) Text(stringResource(R.string.packing_custom_empty))
    if (editable && plan.customPacking.size < MAX_CUSTOM_PACKING && !adding) {
        DetailButton(R.string.packing_custom_add) {
            adding = true
            name = ""
            category = PackCategory.CAR
            categories = false
            symbol = null
        }
    }
    if (adding && editable) {
        OutlinedTextField(
            value = name, onValueChange = { name = it.filterNot(Char::isISOControl).take(MAX_CUSTOM_PACKING_LABEL) },
            label = { Text(stringResource(R.string.packing_custom_name)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        DetailButton(stringResource(R.string.packing_custom_category, stringResource(packCategoryLabel(category)))) {
            categories = !categories
        }
        if (categories) PackCategory.entries.forEach { choice ->
            DetailButton(packCategoryLabel(choice)) { category = choice; categories = false }
        }
        SymbolChoices(symbol) { symbol = it }
        DetailButton(R.string.packing_custom_save, enabled = name.isNotBlank()) {
            if (apply { packingAddCustom(it, name, category, symbol) }) adding = false
        }
        DetailButton(R.string.dlg_cancel) { adding = false }
    }
    for (item in plan.customPacking) key(item.id) { OwnPackingRow(item, editable, apply) }
}

@Composable
private fun OwnPackingRow(item: CustomPackingItem, editable: Boolean, apply: ((PlannedTrip) -> PlannedTrip?) -> Boolean) {
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val symbol = PackingSymbol.entries.firstOrNull { it.name == item.symbol }
    val category = stringResource(packCategoryLabel(item.category))
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val badge: (@Composable () -> Unit)? = symbol?.let { icon ->
                {
                    val desc = stringResource(symbolLabel(icon))
                    Text(symbolGlyph(icon), Modifier.clearAndSetSemantics { contentDescription = desc })
                }
            }
            Text(category)
            if (editable) {
                PackingItemRow(item.label, item.packed, leading = badge) { apply { packingToggleCustom(it, item.id) } }
                DetailButton(R.string.packing_custom_symbol) { editing = !editing }
                if (editing) SymbolChoices(symbol) { choice ->
                    if (apply { packingSetSymbol(it, item.id, choice) }) editing = false
                }
                DetailButton(R.string.packing_custom_remove) { deleting = !deleting }
                if (deleting) {
                    Text(stringResource(R.string.packing_custom_remove_prompt, item.label))
                    DetailButton(R.string.packing_custom_remove_confirm) {
                        if (apply { packingRemoveCustom(it, item.id) }) deleting = false
                    }
                    DetailButton(R.string.dlg_cancel) { deleting = false }
                }
            } else {
                badge?.invoke()
                Text(item.label, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(if (item.packed) R.string.pack_checklist_packed else R.string.pack_checklist_open))
            }
        }
    }
}

@Composable
private fun SymbolChoices(current: PackingSymbol?, onChoose: (PackingSymbol?) -> Unit) {
    for (choice in listOf(null) + PackingSymbol.entries) {
        val label = stringResource(symbolLabel(choice))
        val caption = choice?.let { "${symbolGlyph(it)}  $label" } ?: label
        DetailButton(
            if (choice == current) stringResource(R.string.packing_detail_selected, caption) else caption,
        ) { onChoose(choice) }
    }
}

private fun symbolGlyph(symbol: PackingSymbol): String = when (symbol) {
    PackingSymbol.CLOTHING -> "▲"
    PackingSymbol.WATER -> "●"
    PackingSymbol.CABLE -> "↯"
    PackingSymbol.DOCUMENT -> "▤"
}
@StringRes
private fun symbolLabel(symbol: PackingSymbol?): Int = when (symbol) {
    PackingSymbol.CLOTHING -> R.string.packing_symbol_clothing
    PackingSymbol.WATER -> R.string.packing_symbol_water
    PackingSymbol.CABLE -> R.string.packing_symbol_cable
    PackingSymbol.DOCUMENT -> R.string.packing_symbol_document
    null -> R.string.packing_symbol_none
}

@Composable
internal fun PackingExpirySummary(plan: PlannedTrip, checklist: PackingChecklist, editable: Boolean, nav: NavController) {
    val items = activePackingDetails(plan, checklist)
    val expires = items.mapNotNull { (id, _, _) -> plan.packingNotes[id]?.validThroughDay?.let { id to it } }.toMap()
    if (expires.isEmpty()) return
    Text(stringResource(R.string.packing_expiry_summary), Modifier.semantics { heading() })
    if (!plan.packingDepartureConfirmed && editable && packingDayIsSupported(plan.startDay)) {
        DetailButton(stringResource(R.string.packing_expiry_confirm_departure, dateText(plan.startDay))) {
            nav.editPackingDetails(plan) { it.copy(packingDepartureConfirmed = true) }
        }
    }
    for ((id, builtIn, custom) in items) {
        val day = expires[id] ?: continue
        val label = builtIn?.let { stringResource(packLabel(it)) } ?: custom?.label ?: continue
        Text("$label: ${expiryLabel(plan, day)}")
    }
}

private data class PackingDetailItem(val id: String, val item: PackItem?, val custom: CustomPackingItem?)
private fun activePackingDetails(plan: PlannedTrip, checklist: PackingChecklist) =
    checklist.visibleItems(PackingFilter.ALL).map { PackingDetailItem(it.name, it, null) } +
        plan.customPacking.map { PackingDetailItem(it.id, null, it) }

@Composable
private fun PackingNotesPanel(
    plan: PlannedTrip, checklist: PackingChecklist, expiry: Boolean, editable: Boolean,
    apply: ((PlannedTrip) -> PlannedTrip?) -> Boolean,
) {
    var chosen by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }
    var invalid by remember(chosen) { mutableStateOf(false) }
    val items = activePackingDetails(plan, checklist)
    Text(
        stringResource(if (expiry) R.string.packing_detail_expiry else R.string.packing_detail_need),
        Modifier.semantics { heading() },
    )
    if (!expiry) {
        val assigned = items.mapNotNull { item -> plan.packingNotes[item.id]?.let { note ->
            packingNeed(plan, note)?.let { item to it }
        } }.groupBy({ it.second }, { it.first })
        if (assigned.isEmpty()) Text(stringResource(R.string.packing_need_empty))
        assigned.entries.sortedBy { entry ->
            when (val need = entry.key) {
                is PackingNeed.Day -> need.value
                is PackingNeed.Stay -> need.value.checkInDay
                PackingNeed.Unknown -> Int.MAX_VALUE
            }
        }.forEach { (need, group) ->
            Text(needLabel(need), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
            group.forEach { Text(detailItemName(it)) }
        }
    } else {
        Text(stringResource(R.string.packing_expiry_personal))
    }
    if (!editable) return
    val current = items.firstOrNull { it.id == chosen }
    DetailButton(current?.let { stringResource(R.string.packing_detail_item, detailItemName(it)) }
        ?: stringResource(R.string.packing_detail_choose)) { picker = !picker }
    if (picker) items.forEach { item ->
        DetailButton(detailItemName(item)) { chosen = item.id; picker = false }
    }
    if (current != null) {
        val note = plan.packingNotes[current.id] ?: PackingItemNotes()
        val fallbackDay = plan.startDay.takeIf(::packingDayIsSupported) ?: LocalDate.now().toEpochDay().toInt()
        if (expiry) {
            note.validThroughDay?.let { Text(expiryLabel(plan, it)) }
            DateField(stringResource(R.string.packing_expiry_valid_through), note.validThroughDay ?: fallbackDay,
                { day -> invalid = !apply { packingEditExpiry(it, current.id, day) } },
                Modifier.fillMaxWidth().heightIn(min = 48.dp), multiline = true)
            if (note.validThroughDay != null) DetailButton(R.string.packing_expiry_clear) {
                invalid = !apply { packingEditExpiry(it, current.id, null) }
            }
        } else {
            packingNeed(plan, note)?.let { Text(needLabel(it)) }
            DateField(stringResource(R.string.packing_need_day), note.firstNeedDay ?: fallbackDay,
                { day -> invalid = !apply { packingEditNeed(it, current.id, PackingNeedEdit.Day(day)) } },
                Modifier.fillMaxWidth().heightIn(min = 48.dp), multiline = true)
            plan.stays.forEachIndexed { index, stay ->
                DetailButton(stringResource(R.string.packing_need_pick_stay, index + 1, stay.name, dateText(stay.checkInDay))) {
                    invalid = !apply { packingEditNeed(it, current.id, PackingNeedEdit.Stay(index, stay)) }
                }
            }
            if (note.firstNeedDay != null || note.firstNeedStayId != null) DetailButton(R.string.packing_need_clear) {
                invalid = !apply { packingEditNeed(it, current.id, PackingNeedEdit.Clear) }
            }
        }
        if (invalid) Text(stringResource(R.string.packing_detail_rejected))
    }
    if (expiry) CopySelectedExpiryNotes(plan, items)
}

@Composable
private fun CopySelectedExpiryNotes(plan: PlannedTrip, items: List<PackingDetailItem>) {
    var choosing by remember(plan.id) { mutableStateOf(false) }
    // A changed trip or item list also invalidates old export selections.
    var selected by remember(plan, items) { mutableStateOf(emptySet<String>()) }
    val context = LocalContext.current
    val eligible = items.filter { plan.packingNotes[it.id]?.validThroughDay != null }
    if (eligible.isEmpty()) return
    DetailButton(R.string.packing_expiry_copy_choose) {
        choosing = !choosing
        selected = emptySet()
    }
    if (!choosing) return
    val lines = eligible.associate { item ->
        item.id to "${detailItemName(item)}: ${dateText(checkNotNull(plan.packingNotes[item.id]?.validThroughDay))}"
    }
    for ((id, line) in lines) {
        PackingItemRow(line, id in selected) {
            selected = if (id in selected) selected - id else selected + id
        }
    }
    val title = stringResource(R.string.packing_expiry_copy_selected)
    DetailButton(title, enabled = selected.isNotEmpty()) {
        val text = lines.filterKeys { it in selected }.values.joinToString("\n")
        if (text.isNotBlank()) context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(title, text))
        choosing = false
        selected = emptySet()
    }
}

@Composable
private fun detailItemName(item: PackingDetailItem): String =
    item.item?.let { stringResource(packLabel(it)) } ?: item.custom?.label.orEmpty()

@Composable
private fun needLabel(need: PackingNeed): String = when (need) {
    is PackingNeed.Day -> stringResource(R.string.packing_need_day_display, dateText(need.value))
    is PackingNeed.Stay -> stringResource(R.string.packing_need_stay, need.value.name, dateText(need.value.checkInDay))
    PackingNeed.Unknown -> stringResource(R.string.packing_need_unresolved)
}

@Composable
private fun expiryLabel(plan: PlannedTrip, day: Int): String = stringResource(
    when (packingExpiry(plan, day)) {
        PackingExpiry.UNKNOWN -> R.string.packing_expiry_unknown
        PackingExpiry.BEFORE -> R.string.packing_expiry_before
        PackingExpiry.ON_OR_AFTER -> R.string.packing_expiry_on_after
    }, dateText(day),
)

@Composable
private fun DetailButton(@StringRes res: Int, enabled: Boolean = true, onClick: () -> Unit) =
    DetailButton(stringResource(res), enabled, onClick)

@Composable
private fun DetailButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(text)
    }
}
