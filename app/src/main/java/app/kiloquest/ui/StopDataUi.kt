package app.kiloquest.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.kiloquest.R
import app.kiloquest.nav.StopData
import java.text.DateFormat
import java.util.Date

/**
 * Datenstand eines Rastplatz-Vorschlags fuer Mitfahrende (Issue #10): Umweg, WC bekannt/unbekannt, Abrufzeit oder "gespeicherter Stand",
 * OSM-Datenstand und Pruefdatum getrennt, und immer der Hinweis, dass nichts live geprueft wurde. Keine Fahreransage, keine Umleitung.
 */
@Composable
fun StopDataLines(
    detourMinutes: Int,
    wcKnown: Boolean,
    fetchedAtMs: Long,
    osmBaseMs: Long,
    operatorData: Boolean,
    checkDate: String?,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis(),
) {
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val small = MaterialTheme.typography.bodySmall
    Column(modifier) {
        if (detourMinutes > 0) Text(stringResource(R.string.stopdata_detour, detourMinutes), style = small)
        Text(stringResource(if (wcKnown) R.string.stopdata_wc_known else R.string.stopdata_wc_unknown), style = small)
        if (fetchedAtMs > 0) {
            val stored = StopData.isStored(fetchedAtMs, nowMs)
            Text(stringResource(if (stored) R.string.stopdata_stored else R.string.stopdata_fetched, fmt.format(Date(fetchedAtMs))), style = small)
        } else {
            Text(stringResource(R.string.stopdata_time_unknown), style = small)
        }
        if (osmBaseMs > 0) Text(stringResource(R.string.stopdata_osm_base, fmt.format(Date(osmBaseMs))), style = small)
        if (operatorData) Text(stringResource(R.string.stopdata_operator), style = small)
        if (checkDate != null) Text(stringResource(R.string.stopdata_check_date, checkDate), style = small)
        Text(stringResource(R.string.stopdata_note), style = small)
    }
}
