package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneOffset

class MedicineDoseTest {
    private val zone = ZoneOffset.UTC
    private val birth = LocalDate.of(2026, 1, 31)
    private val today = LocalDate.of(2026, 10, 31)
    private val now = today.atStartOfDay().toInstant(zone).toEpochMilli()
    private val oldWeight = Event("older", "Вес", now - 20_000, value = 7.0)
    private val lastWeight = Event("newer", "Вес", now - 10_000, value = 9.0)
    private val futureWeight = Event("future", "Вес", now + 60_000, value = 12.0)
    private val band = DoseBand(3, 12, amount("5"), amount("11"), fixedMl = amount("1.25"))

    @Test fun resultUsesLatestRecordedWeightAndTheUniqueMatchingRow() {
        val lighter = band.copy(maxWeightKg = amount("8"), fixedMl = amount("1"))
        val heavier = band.copy(minWeightKg = amount("8.5"))
        val instruction = instructions(lighter, heavier)
        val all = listOf(oldWeight, futureWeight, lastWeight)
        val weight = latestRecordedWeight(all, now)
        assertEquals(lastWeight.id, weight?.eventId)
        assertEquals(DoseCheck.Dose(amount("1.25")), evaluate(instruction, weight))
        assertEquals(DoseCheck.Dose(amount("1")), evaluate(instruction, latestRecordedWeight(all - lastWeight, now)))
        assertNull(latestRecordedWeight(all + lastWeight.copy(updated = lastWeight.updated + 1, value = -1.0), now))
    }

    @Test fun birthAgeWeightAndExpirationMustMatch() {
        val instruction = instructions(band)
        val weight = latestRecordedWeight(listOf(lastWeight), now)
        assertEquals(DoseCheck.Blocked.MISSING_WEIGHT, evaluate(instruction, null))
        assertEquals(DoseCheck.Blocked.MISSING_BIRTHDAY, calculateLiquidDose(instruction, weight, null, today, zone, null))
        assertEquals(DoseCheck.Blocked.OUTSIDE_RANGE, evaluate(instruction, weight?.copy(kg = amount("11.01"))))
        assertEquals(DoseCheck.Blocked.OUTSIDE_RANGE, calculateLiquidDose(instruction, weight, birth, birth.plusMonths(12), zone, null))
        assertEquals(DoseCheck.Blocked.EXPIRED, calculateLiquidDose(instruction, weight, birth, today, zone, today.minusDays(1)))
        assertEquals(DoseCheck.Dose(amount("1.25")), calculateLiquidDose(instruction, weight, birth, today, zone, today))
    }

    @Test fun formulaChecksMaximumAndAvoidsRoundingAnInexactVolume() {
        val formula = band.copy(fixedMl = null, mgPerKg = amount("2"), maxSingleMg = amount("20"))
        val instruction = instructions(formula)
        val weight = latestRecordedWeight(listOf(lastWeight), now)

        assertEquals(DoseCheck.Dose(amount("1.8")), evaluate(instruction, weight))
        assertEquals(DoseCheck.Blocked.ABOVE_LIMIT, evaluate(instruction, weight?.copy(kg = amount("11"))))
        assertEquals(DoseCheck.Blocked.VOLUME_NOT_EXACT, evaluate(instruction.copy(strengthMg = amount("35")), weight))
        assertEquals(DoseCheck.Blocked.INVALID_INSTRUCTIONS, evaluate(instructions(formula, band), weight))
    }

    @Test fun dosesAndExpirySurvivePlainAndPasswordBackups() {
        val item = MedicineItem("kit", "Тестовый препарат", "Вещество", "Жидкость", "2027-01-15",
            instructions = instructions(band))
        val medicines = listOf(item, MedicineItem("plain", "Без расчёта"))
        val profile = Profile()
        val password = "test-password".toCharArray()
        val plain = TransferJson.decode(TransferJson.encode(emptyList(), profile, medicines = medicines))
        val encrypted = encryptBackup(emptyList(), profile, password, medicines = medicines)
        val backup = readBackup(ByteArrayInputStream(encrypted.toByteArray())) as BackupDocument.Encrypted

        assertEquals(medicines, plain.medicines)
        assertEquals(medicines, backup.unlock(password).medicines)
        assertTrue(TransferJson.decode(TransferJson.encode(emptyList(), profile)).medicines.isEmpty())
    }

    private fun evaluate(instructions: LiquidInstructions, weight: RecordedWeight?) =
        calculateLiquidDose(instructions, weight, birth, today, zone, null)

    private fun instructions(vararg bands: DoseBand) = LiquidInstructions(
        "Тестовый источник", "Тестовое применение", amount("50"), amount("5"), "Тестовый интервал", bands.toList(),
    )

    private fun amount(value: String): BigDecimal = checkNotNull(value.positiveMedicineNumber())
}
