package app.kiloquest

import app.kiloquest.nav.MAX_PACKING_QUANTITY
import app.kiloquest.nav.PackItem
import app.kiloquest.nav.PackingQuantity
import java.math.BigDecimal
import java.math.RoundingMode

internal class PackingDailyAmount private constructor(
    val perDay: BigDecimal,
    val days: Int,
    val exactPieces: BigDecimal,
    val target: Int,
) {
    companion object {
        private val decimal = Regex("[0-9]{1,2}(?:[.,][0-9]{1,3})?")
        private val wholeDays = Regex("[0-9]{1,2}")
        private val maximum = BigDecimal.valueOf(MAX_PACKING_QUANTITY.toLong())

        fun parse(rateInput: String, daysInput: String): PackingDailyAmount? {
            // Bound length before parsing. No signed, exponent, or thousands formats.
            if (rateInput.length > 16 || daysInput.length > 16) return null
            val rate = rateInput.trim()
            val daysText = daysInput.trim()
            if (!decimal.matches(rate) || !wholeDays.matches(daysText)) return null
            val units = BigDecimal(rate.replace(',', '.'))
            val days = daysText.toInt()
            if (units.signum() <= 0 || units > maximum || days !in 1..99) return null
            val exact = units.multiply(BigDecimal.valueOf(days.toLong()))
            if (exact > maximum) return null
            return PackingDailyAmount(units, days, exact, exact.setScale(0, RoundingMode.CEILING).intValueExact())
        }
    }
}

/** Identity, not equality, authorizes a single explicit apply from the current editor. */
internal class PackingDailyPreview(
    val planId: String,
    val item: PackItem,
    val existing: PackingQuantity,
    val amount: PackingDailyAmount,
    val planResult: PlanResult?,
)
