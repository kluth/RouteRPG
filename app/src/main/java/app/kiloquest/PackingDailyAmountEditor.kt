package app.kiloquest

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.text.DecimalFormatSymbols

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PackingDailyAmountEditor(
    itemLabel: String,
    packed: Int,
    makePreview: (PackingDailyAmount) -> PackingDailyPreview?,
    applyPreview: (PackingDailyPreview) -> Boolean,
    discardPreview: (PackingDailyPreview) -> Unit,
    dismiss: () -> Unit,
) {
    var rate by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PackingDailyPreview?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    val focus = LocalFocusManager.current
    val separator = DecimalFormatSymbols.getInstance(LocalConfiguration.current.locales[0]).decimalSeparator
    fun decimal(value: BigDecimal) = value.stripTrailingZeros().toPlainString().replace('.', separator)
    fun edited() {
        preview?.let(discardPreview)
        preview = null
        error = null
    }
    fun close() {
        edited()
        dismiss()
    }
    BackHandler { close() }
    DisposableEffect(preview) {
        val token = preview
        onDispose { token?.let(discardPreview) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.packing_daily_title, itemLabel),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(stringResource(R.string.packing_daily_explain))
            OutlinedTextField(
                value = rate,
                onValueChange = { edited(); rate = it.take(17) },
                label = { Text(stringResource(R.string.packing_daily_rate)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            OutlinedTextField(
                value = days,
                onValueChange = { edited(); days = it.take(17) },
                label = { Text(stringResource(R.string.packing_daily_days)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            val token = preview
            token?.let {
                val amount = it.amount
                Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    val duration = pluralStringResource(R.plurals.packing_daily_day_count, amount.days, amount.days)
                    // Fractions take the plural even when their rounded target is one.
                    val rateQuantity = if (amount.perDay.compareTo(BigDecimal.ONE) == 0) 1 else 2
                    val exactQuantity = if (amount.exactPieces.compareTo(BigDecimal.ONE) == 0) 1 else 2
                    val ratePieces = pluralStringResource(R.plurals.packing_daily_piece_count, rateQuantity, decimal(amount.perDay))
                    val pieces = pluralStringResource(R.plurals.packing_daily_piece_count, exactQuantity, decimal(amount.exactPieces))
                    val targetPieces = pluralStringResource(R.plurals.packing_daily_piece_count, amount.target, amount.target.toString())
                    Text(stringResource(R.string.packing_daily_formula, ratePieces, duration, pieces, amount.target))
                    Text(stringResource(R.string.packing_daily_change, it.existing.target, targetPieces, it.existing.count))
                }
            }
            error?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (token == null) {
                    TextButton(onClick = {
                        focus.clearFocus()
                        val amount = PackingDailyAmount.parse(rate, days)
                        if (amount == null) error = R.string.packing_daily_invalid
                        else if (amount.target < packed) error = R.string.packing_daily_below_packed
                        else {
                            preview = makePreview(amount)
                            error = if (preview == null) R.string.packing_daily_stale else null
                        }
                    }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.packing_daily_preview))
                    }
                } else {
                    TextButton(
                        onClick = {
                            if (applyPreview(token)) close()
                            else { edited(); error = R.string.packing_daily_stale }
                        },
                        enabled = token.amount.target != token.existing.target,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.packing_daily_apply))
                    }
                }
                TextButton(onClick = { close() }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.dlg_cancel))
                }
            }
        }
    }
}
