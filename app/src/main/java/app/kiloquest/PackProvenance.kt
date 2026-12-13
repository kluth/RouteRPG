package app.kiloquest

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.kiloquest.nav.OfflinePackMeta
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal sealed interface PackCreationDay {
    data object Missing : PackCreationDay
    data object ClockMismatch : PackCreationDay
    data class Reported(val day: LocalDate) : PackCreationDay
}

/** Packs store a local calendar day only. It is not a map/route/POI source timestamp. */
internal fun packCreationDay(epochDay: Int, deviceDay: LocalDate): PackCreationDay = when {
    epochDay == 0 -> PackCreationDay.Missing
    epochDay < 0 || epochDay.toLong() > deviceDay.toEpochDay() -> PackCreationDay.ClockMismatch
    else -> PackCreationDay.Reported(LocalDate.ofEpochDay(epochDay.toLong()))
}

@Composable
internal fun SavedPackProvenance(pack: OfflinePackMeta, duplicate: Boolean, deviceDay: LocalDate = LocalDate.now()) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val stamp = packCreationDay(pack.createdDay, deviceDay)
    val day = when (stamp) {
        PackCreationDay.Missing -> stringResource(R.string.pack_age_not_recorded)
        PackCreationDay.ClockMismatch -> stringResource(R.string.pack_age_inconsistent)
        is PackCreationDay.Reported -> stamp.day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale))
    }
    Text(
        if (duplicate) stringResource(R.string.pack_alias_duplicate, pack.destinationName, day, pack.id)
        else stringResource(R.string.pack_alias_original, pack.destinationName, day),
        style = MaterialTheme.typography.bodySmall,
    )
    if (stamp == PackCreationDay.ClockMismatch) {
        Text(stringResource(R.string.pack_age_check_clock), style = MaterialTheme.typography.bodySmall)
    }
    Text(stringResource(R.string.pack_age_source_unknown), style = MaterialTheme.typography.bodySmall)
}
