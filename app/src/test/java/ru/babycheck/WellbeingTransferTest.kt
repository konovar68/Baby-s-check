package ru.babycheck

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WellbeingTransferTest {
    @Test fun actualDoseTemperatureAndPlannerReminderRoundTripTogether() = runBlocking {
        val given = Event("given", MEDICINE_GIVEN, 10_000L, detail = "Препарат", dose = "1 мерная ложка")
        val temperature = Event("temperature", TEMPERATURE, 20_000L, value = 37.5)
        val visit = CareItem("visit", CARE_APPOINTMENT, "Приём", "2026-12-10", "09:00", remindBeforeMinutes = 60)
        val expected = Transfer(listOf(given, temperature), Profile(), listOf(visit))
        val json = TransferJson.encode(expected.events, expected.profile, expected.care)
        val decoded = TransferJson.decode(json)

        assertEquals(expected, decoded)
        assertTrue(json.contains("Данное лекарство"))
        assertEquals("Прием лекарства", eventKindLabel(given.kind))
        assertEquals(listOf(given), searchDiaryEvents(decoded.events, "приём лекарства"))
        assertEquals(listOf(given), searchDiaryEvents(decoded.events, "мерная ложка"))
        val csv = TransferCsv.encode(decoded.events, decoded.profile)
        assertTrue(csv.contains(given.dose))
        assertTrue(csv.contains("°C"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun medicationRecordRequiresAnActualDose() {
        val given = Event("given", MEDICINE_GIVEN, 10_000L, detail = "Препарат")
        TransferJson.decode(TransferJson.encode(listOf(given), Profile()))
    }
}
