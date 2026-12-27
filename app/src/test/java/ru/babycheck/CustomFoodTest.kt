package ru.babycheck

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CustomFoodTest {
    private val saved = listOf("Кервель", "Сумах")

    @Test fun plannedProductsAreNotFeedingsAndAreCountedOnlyOnce() {
        val empty = FoodChecklist(emptyMap())
        val planned = FoodChecklist(emptyMap(), saved + listOf(" кЕРВЕЛЬ  ", "арахисовая паста", " "))
        assertEquals(FoodProgress(0, 2), planned.own)
        assertEquals(FoodProgress(0, empty.overall.total + 2), planned.overall)
        assertEquals("Кервель", planned.find("  кервель ")?.name)
        assertEquals("Арахис", planned.find("арахисовая паста")?.name)

        val meal = Event(kind = SOLIDS, start = 1, detail = "Каша",
            foodObservation = FoodObservation(listOf("сумах", "Груша"), reaction = true))
        val tried = FoodChecklist(productObservations(listOf(meal)), saved)
        assertEquals(FoodProgress(1, 2), tried.own)
        assertEquals(FoodProgress(2, empty.overall.total + 2), tried.overall)
        assertEquals("Сумах", tried.find("сумах")?.name)
    }

    @Test fun backupsRestoreUntriedProductsWithoutCreatingEvents() {
        val profile = Profile()
        val legacy = TransferJson.decode(TransferJson.encode(emptyList(), profile))
        assertTrue(legacy.customFoods.isEmpty())
        val json = TransferJson.encode(emptyList(), profile, customFoods = saved)
        val restored = TransferJson.decode(json)
        assertEquals(saved, restored.customFoods)
        assertTrue(restored.events.isEmpty())
        val password = "test-only".toCharArray()
        val encrypted = encryptBackup(emptyList(), profile, password, customFoods = saved)
        val doc = readBackup(encrypted.byteInputStream()) as BackupDocument.Encrypted
        assertEquals(restored, doc.unlock(password))
        assertEquals(saved, customFoodNames(saved + restored.customFoods + "СУМАХ"))
    }

    @Test fun invalidNamesCannotEnterTheChecklistFromBackup() {
        val json = JSONObject(TransferJson.encode(emptyList(), Profile()))
        for (invalid in listOf(" ", "a".repeat(101), 42)) {
            json.put("customFoods", JSONArray().put(invalid))
            assertThrows(IllegalArgumentException::class.java) { TransferJson.decode(json) }
        }
    }
}
