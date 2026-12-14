package app.kiloquest

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kiloquest.nav.LatLon
import app.kiloquest.nav.PlannedTrip
import java.text.NumberFormat

/** Ties the present UI comparison to the exact inputs of the completed calculation. Not persisted. */
data class RentalMileageSource(
    val planId: String,
    val startDay: Int,
    val origin: LatLon,
    val destination: LatLon,
    val stays: List<RentalMileageStay>,
    val dailyHours: Int,
)

data class RentalMileageStay(val label: String, val position: LatLon, val checkInDay: Int, val nights: Int)

internal fun rentalMileageSource(plan: PlannedTrip, dailyHours: Int): RentalMileageSource? {
    val origin = plan.origin?.position ?: return null
    val destination = plan.destination?.position ?: return null
    val ordered = plan.stays.sortedWith(compareBy({ it.checkInDay }, { it.name }))
    return RentalMileageSource(plan.id, plan.startDay, origin, destination,
        ordered.map { RentalMileageStay(it.name, it.position, it.checkInDay, it.nights) }, dailyHours)
}

internal enum class RentalMileageScope { TOTAL, PER_DAY }
internal enum class RentalMileageUnit(val metres: Double) { KM(1000.0), MILES(1609.344) }

internal sealed interface RentalMileageCheck {
    data object NeedRule : RentalMileageCheck
    data object UnknownRoute : RentalMileageCheck
    data object UnknownDays : RentalMileageCheck
    data class Compared(val distance: Double, val limit: Double, val over: Boolean) : RentalMileageCheck
}

private val mileageNumber = Regex("[0-9]{1,6}(?:[.,][0-9]{1,2})?")

internal fun compareRentalMileage(
    plan: PlannedTrip, result: PlanResult?, dailyHours: Int, scope: RentalMileageScope?,
    unit: RentalMileageUnit?, input: String, generation: Any?,
): RentalMileageCheck {
    val limit = input.takeIf(mileageNumber::matches)?.replace(',', '.')?.toDoubleOrNull()
        ?.takeIf { it in 0.0..999_999.99 }
    if (scope == null || unit == null || limit == null) return RentalMileageCheck.NeedRule
    val source = rentalMileageSource(plan, dailyHours)
    if (result == null || result.loading || result.error != null || source == null || result.mileageSource != source ||
        generation == null || result.mileageGeneration !== generation) {
        return RentalMileageCheck.UnknownRoute
    }
    val itinerary = result.itinerary ?: return RentalMileageCheck.UnknownRoute
    val legs = itinerary.legs
    if (legs.size != plan.stays.size + 1 || result.legRoutes.size != legs.size ||
        legs.withIndex().any { (i, leg) -> leg.index != i || !leg.lengthMeters.isFinite() ||
            leg.lengthMeters <= 0.0 || leg.lengthMeters != result.legRoutes[i].lengthMeters
        }) return RentalMileageCheck.UnknownRoute
    val metres = when (scope) {
        RentalMileageScope.TOTAL -> legs.sumOf { it.lengthMeters }
        RentalMileageScope.PER_DAY -> {
            if (!itinerary.ok || legs.any { it.driveDays != 1 || it.departDay != it.arriveDay }) {
                return RentalMileageCheck.UnknownDays
            }
            legs.groupBy { it.departDay }.values.maxOf { day -> day.sumOf { it.lengthMeters } }
        }
    }
    val distance = metres / unit.metres
    if (!distance.isFinite()) return RentalMileageCheck.UnknownRoute
    return RentalMileageCheck.Compared(distance, limit, distance > limit + 1e-8)
}

@Composable
internal fun RentalMileagePanel(plan: PlannedTrip, result: PlanResult?, dailyHours: Int, generation: Any?) {
    var open by remember(plan.id) { mutableStateOf(false) }
    var scope by remember(plan.id) { mutableStateOf<RentalMileageScope?>(null) }
    var unit by remember(plan.id) { mutableStateOf<RentalMileageUnit?>(null) }
    var value by remember(plan.id) { mutableStateOf("") }
    OutlinedButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(if (open) R.string.rental_mileage_close else R.string.rental_mileage_open))
    }
    if (!open) return
    Text(stringResource(R.string.rental_mileage_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.rental_mileage_note))
    RentalMileageChoice(scope == RentalMileageScope.TOTAL, R.string.rental_mileage_total) { scope = RentalMileageScope.TOTAL }
    RentalMileageChoice(scope == RentalMileageScope.PER_DAY, R.string.rental_mileage_day) { scope = RentalMileageScope.PER_DAY }
    RentalMileageChoice(unit == RentalMileageUnit.KM, R.string.rental_mileage_km) { unit = RentalMileageUnit.KM }
    RentalMileageChoice(unit == RentalMileageUnit.MILES, R.string.rental_mileage_miles) { unit = RentalMileageUnit.MILES }
    OutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.rental_mileage_limit)) })
    when (val check = compareRentalMileage(plan, result, dailyHours, scope, unit, value, generation)) {
        RentalMileageCheck.NeedRule -> Text(stringResource(R.string.rental_mileage_need_rule))
        RentalMileageCheck.UnknownRoute -> Text(stringResource(R.string.rental_mileage_unknown_route))
        RentalMileageCheck.UnknownDays -> Text(stringResource(R.string.rental_mileage_unknown_days))
        is RentalMileageCheck.Compared -> {
            val formatted = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply {
                maximumFractionDigits = 2
            }.format(check.distance)
            val chosen = stringResource(if (unit == RentalMileageUnit.KM) R.string.rental_mileage_km else R.string.rental_mileage_miles)
            Text(stringResource(if (scope == RentalMileageScope.TOTAL) R.string.rental_mileage_total_distance
                else R.string.rental_mileage_longest_day, formatted, chosen))
            Text(stringResource(if (check.over) R.string.rental_mileage_over else R.string.rental_mileage_within))
        }
    }
}

@Composable
private fun RentalMileageChoice(selected: Boolean, label: Int, action: () -> Unit) {
    FilterChip(selected = selected, onClick = action, label = { Text(stringResource(label)) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp))
}
