package ru.babycheck

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DoseBand(
    val minAgeMonths: Int,
    val maxAgeMonthsExclusive: Int,
    val minWeightKg: BigDecimal,
    val maxWeightKg: BigDecimal,
    val fixedMl: BigDecimal? = null,
    val mgPerKg: BigDecimal? = null,
    val maxSingleMg: BigDecimal? = null,
)

data class LiquidInstructions(
    val source: String,
    val indication: String,
    val strengthMg: BigDecimal,
    val strengthMl: BigDecimal,
    val frequency: String,
    val bands: List<DoseBand>,
)

internal data class RecordedWeight(val eventId: String, val timestamp: Long, val kg: BigDecimal)

private val medicineNumber = Regex("[0-9]{1,6}(?:[.,][0-9]{1,4})?")
internal fun String.positiveMedicineNumber(): BigDecimal? =
    trim().takeIf(medicineNumber::matches)?.replace(',', '.')?.toBigDecimalOrNull()
        ?.takeIf { it.signum() > 0 }?.stripTrailingZeros()

internal fun BigDecimal.medicineText() = stripTrailingZeros().toPlainString().replace('.', ',')

internal fun latestRecordedWeight(events: List<Event>, now: Long): RecordedWeight? {
    val last = events.asSequence().filter { it.kind == "Вес" && it.start <= now }
        .maxWithOrNull(compareBy(Event::start, Event::updated, Event::id)) ?: return null
    val kg = last.value?.takeIf { it.isFinite() && it > 0 } ?: return null
    return RecordedWeight(last.id, last.start, BigDecimal.valueOf(kg))
}

internal fun DoseBand.isValid(): Boolean {
    if (minAgeMonths !in 0..215 || maxAgeMonthsExclusive !in (minAgeMonths + 1)..216) return false
    if (minWeightKg.signum() <= 0 || maxWeightKg < minWeightKg) return false
    return if (fixedMl != null) fixedMl.signum() > 0 && mgPerKg == null && maxSingleMg == null
    else mgPerKg != null && mgPerKg.signum() > 0 && maxSingleMg != null && maxSingleMg.signum() > 0
}

internal fun DoseBand.overlaps(other: DoseBand): Boolean =
    minAgeMonths < other.maxAgeMonthsExclusive && other.minAgeMonths < maxAgeMonthsExclusive &&
        minWeightKg <= other.maxWeightKg && other.minWeightKg <= maxWeightKg

internal fun LiquidInstructions.isValid(): Boolean {
    if (source.isBlank() || source.length > 1000 || indication.isBlank() || indication.length > 500 ||
        frequency.isBlank() || frequency.length > 1000 || strengthMg.signum() <= 0 || strengthMl.signum() <= 0 ||
        bands.size !in 1..16 || bands.any { !it.isValid() }
    ) return false
    return bands.withIndex().none { (index, band) -> bands.take(index).any(band::overlaps) }
}

internal sealed interface DoseCheck {
    data class Dose(val ml: BigDecimal) : DoseCheck
    enum class Blocked : DoseCheck {
        MISSING_WEIGHT, MISSING_BIRTHDAY, EXPIRED, INVALID_INSTRUCTIONS, OUTSIDE_RANGE, ABOVE_LIMIT, VOLUME_NOT_EXACT
    }
}

internal fun calculateLiquidDose(
    instructions: LiquidInstructions,
    weight: RecordedWeight?,
    birth: LocalDate?,
    today: LocalDate,
    zone: ZoneId,
    expiresOn: LocalDate?,
): DoseCheck {
    if (expiresOn != null && today > expiresOn) return DoseCheck.Blocked.EXPIRED
    if (!instructions.isValid()) return DoseCheck.Blocked.INVALID_INSTRUCTIONS
    if (birth == null || birth > today) return DoseCheck.Blocked.MISSING_BIRTHDAY
    val recorded = weight ?: return DoseCheck.Blocked.MISSING_WEIGHT
    val measuredOn = Instant.ofEpochMilli(recorded.timestamp).atZone(zone).toLocalDate()
    if (measuredOn < birth || measuredOn > today) return DoseCheck.Blocked.MISSING_WEIGHT

    val matched = instructions.bands.singleOrNull { band ->
        today >= birth.plusMonths(band.minAgeMonths.toLong()) &&
            today < birth.plusMonths(band.maxAgeMonthsExclusive.toLong()) &&
            recorded.kg >= band.minWeightKg && recorded.kg <= band.maxWeightKg
    } ?: return DoseCheck.Blocked.OUTSIDE_RANGE
    matched.fixedMl?.let { return DoseCheck.Dose(it) }

    val mg = recorded.kg.multiply(checkNotNull(matched.mgPerKg))
    if (mg > checkNotNull(matched.maxSingleMg)) return DoseCheck.Blocked.ABOVE_LIMIT
    val ml = try {
        mg.multiply(instructions.strengthMl).divide(instructions.strengthMg).stripTrailingZeros()
    } catch (_: ArithmeticException) {
        return DoseCheck.Blocked.VOLUME_NOT_EXACT
    }
    return if (ml.scale() <= 3) DoseCheck.Dose(ml) else DoseCheck.Blocked.VOLUME_NOT_EXACT
}
