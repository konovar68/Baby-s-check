package ru.babycheck

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class FoodSyncTest {
    private val zone = ZoneId.of("Europe/Moscow")

    @Test fun oldMultiProductFieldMarksEachProductAndDeduplicatesAliases() {
        val meal = Event(kind = SOLIDS, start = 1, detail = "Яблоко, груша; Цукини + кабачок\nМорковь")
        val restored = TransferJson.decode(TransferJson.encode(listOf(meal), Profile()))
        val traces = productObservations(restored.events)
        assertEquals(setOf("яблоко", "груша", "кабачок", "морковь"), traces.keys)
        assertEquals(4, FoodChecklist(traces).ordinary.tried)
        assertEquals(0, FoodChecklist(traces).own.total)
        assertEquals(listOf(meal), traces.getValue("кабачок").events)
        assertEquals(meal, restored.events.single())
    }

    @Test fun selectedProductAndAddedIngredientsShareReactionButAreNotIndividualTrials() {
        val meal = Event(kind = SOLIDS, start = 1, detail = "Арахисовая паста",
            foodObservation = FoodObservation(listOf("Банан"), reaction = true))
        val traces = productObservations(listOf(meal))
        assertEquals(setOf("арахис", "банан"), traces.keys)
        assertTrue(traces.values.all { it.reaction && it.individualDays(zone).isEmpty() })
        assertEquals(1, FoodChecklist(traces).allergens.tried)
    }

    @Test fun savedProductInPrimaryFieldCountsWithIngredientsAndAfterRestore() {
        val saved = listOf("Кервель", "Лимонная мята")
        val meal = Event(kind = SOLIDS, start = 1, detail = "  КЕРВЕЛЬ  ",
            foodObservation = FoodObservation(listOf("Морковь", "Кабачок")))
        val restored = TransferJson.decode(TransferJson.encode(listOf(meal), Profile(), customFoods = saved))
        val traces = productObservations(restored.events, restored.customFoods)
        val checklist = FoodChecklist(traces, saved)
        assertEquals(3, checklist.overall.tried)
        assertEquals(FoodProgress(1, 2), checklist.own)
        assertEquals("Кервель", traces.getValue("кервель").name)
    }

    @Test fun titleWithIngredientsIsNotAnExtraFoodAndNotesDoNotMarkAllergens() {
        val meal = Event(kind = SOLIDS, start = 1, detail = "Пюре без арахиса", note = "Завтра молоко",
            foodObservation = FoodObservation(listOf("Груша и яблоко")))
        val traces = productObservations(listOf(meal))
        assertEquals(setOf("груша", "яблоко"), traces.keys)
        assertEquals(0, FoodChecklist(traces).allergens.tried)
    }

    @Test fun editingAndDeletingMealsUpdatesChecksWithoutRemovingPlannedNames() {
        val names = listOf("Кервель")
        val event = Event(kind = SOLIDS, start = 1, detail = "Кервель, яблоко")
        fun checklist(vararg entries: Event) = FoodChecklist(productObservations(entries.toList(), names), names)
        assertEquals(2, checklist(event).overall.tried)
        assertEquals(FoodProgress(0, 1), checklist(event.copy(detail = "Яблоко")).own)
        assertEquals(FoodProgress(0, 1), checklist().own)
        assertEquals(0, checklist().overall.tried)
    }

    @Test fun knownCompoundCustomNameIsNotSplitAndAliasesAreNotExtraTrials() {
        val custom = "Рис + киноа"
        val names = ChecklistFoods(listOf(custom))
        assertEquals(listOf(custom), names.resolve(custom, emptyList()))
        assertEquals(listOf("Фисташка"), names.resolve("Фисташки", listOf("фисташка")))
        assertEquals(listOf("Йогурт 2,5%"), names.resolve("Йогурт 2,5%", emptyList()))
    }
}
