package ru.babycheck

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FoodObservationTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val firstDay = LocalDate.of(2026, 12, 3)

    @Test fun checklistCoversAllNineGroupsAndKeepsIndividualNutsSeparate() {
        val catalogue = foodCatalogue.flatMap(FoodCategory::products)
        assertEquals(9, catalogue.mapNotNull(FoodProduct::allergen).toSet().size)
        assertEquals("🍒", matchingProduct("ВИШНЯ")?.emoji)
        assertEquals("🥜", matchingProduct("Арахисовая паста")?.emoji)
        assertEquals(AllergenGroup.TREE_NUTS, matchingProduct("Кешью")?.allergen)

        val observed = productObservations(listOf(event("Миндаль", firstDay)))
        assertTrue(foodProductKey("Миндаль") in observed)
        assertFalse(foodProductKey("Кешью") in observed)
    }

    @Test fun repeatedMealsOnOneDateAndMixedDishesDoNotAdvanceSeparateTrials() {
        val first = event("АРАХИС", firstDay)
        val repeated = event("Арахисовая паста", firstDay, hour = 17)
        val mixed = event("Каша с добавками", firstDay.plusDays(1), FoodObservation(listOf("Арахис", "Груша"), reaction = true))
        val later = listOf(2L, 3L, 4L, 5L).map { event("Арахис", firstDay.plusDays(it)) }
        val observations = productObservations(later + listOf(repeated, mixed, first))
        val peanut = requireNotNull(observations[foodProductKey("Арахис")])
        val pear = requireNotNull(observations[foodProductKey("Груша")])

        assertEquals(listOf(0L, 2L, 3L, 4L).map(firstDay::plusDays), peanut.individualDays(zone))
        assertEquals(7, peanut.events.size)
        assertTrue(peanut.reaction)
        assertTrue(pear.reaction)
        assertTrue(pear.individualDays(zone).isEmpty())
    }

    @Test fun olderFreeTextNotesAreRetainedWithoutAnAutomaticReactionFlag() {
        val old = event("Кабачок", firstDay).copy(note = "Без реакции")
        val restored = TransferJson.decode(TransferJson.encode(listOf(old), Profile()))
        assertEquals(old, restored.events.single())
        assertFalse(productObservations(restored.events).getValue(foodProductKey("Кабачок")).reaction)
    }

    @Test fun progressCountsUniqueTriedProductsAndIncludesCustomIngredientsInTheTotal() {
        val blueberry = event("Голубика", firstDay)
        val peanut = event("Арахис", firstDay)
        val repeated = event("Арахисовая паста", firstDay.plusDays(1))
        val meal = event("Каша с сумахом", firstDay, FoodObservation(listOf("Сумах", "Голубика"), reaction = true))
        val empty = FoodChecklist(emptyMap())
        val checklist = FoodChecklist(productObservations(listOf(blueberry, peanut, repeated, meal)))

        assertEquals(FoodProgress(3, empty.overall.total + 1), checklist.overall)
        assertEquals(FoodProgress(1, empty.ordinary.total), checklist.ordinary)
        assertEquals(FoodProgress(1, empty.allergens.total), checklist.allergens)
        assertEquals(FoodProgress(1, 1), checklist.own)
        assertEquals(FoodProgress(1, 9), checklist.allergenGroups)
        assertEquals("Сумах", checklist.categories.last().products.single().name)
        assertEquals(FoodProgress(1, 1), checklist.progress(checklist.allergensByGroup.getValue(AllergenGroup.PEANUT)))
    }

    @Test fun categoryProgressUsesAllItsProductsAndRecalculatesAfterDeletingTheLastRecord() {
        val berry = event("Вишня", firstDay)
        val own = event("Кервель", firstDay)
        val records = listOf(berry, own)
        val checklist = FoodChecklist(productObservations(records))
        val berries = checklist.categories.single { it.title == "Ягоды" }
        val afterDeletion = FoodChecklist(productObservations(records - own))

        assertEquals(FoodProgress(1, berries.products.size), checklist.progress(berries.products))
        assertEquals(FoodProgress(0, 0), afterDeletion.own)
        assertEquals(FoodProgress(1, checklist.overall.total - 1), afterDeletion.overall)
    }

    @Test fun ingredientsPortionAndObservedReactionSurviveBackupAndSearch() = runBlocking {
        val foods = enteredIngredients("Арахис, арахисовая паста; вишня\nмолоко")
        assertEquals(listOf("Арахис", "вишня", "молоко"), foods)
        val meal = event("Каша", firstDay, FoodObservation(foods, true, "Попробовали немного"))
            .copy(note = "Покраснели щёки")

        val restored = TransferJson.decode(TransferJson.encode(listOf(meal), Profile()))
        assertEquals(listOf(meal), restored.events)
        assertEquals(listOf(meal), searchDiaryEvents(restored.events, "вишня реакция щеки"))
        val csv = TransferCsv.encode(restored.events, restored.profile)
        assertTrue("Отмечена реакция" in csv && "Попробовали немного" in csv && "Арахис, вишня, молоко" in csv)
    }

    private fun event(product: String, date: LocalDate, observation: FoodObservation? = null, hour: Int = 9) =
        Event(kind = SOLIDS, start = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(),
            detail = product, foodObservation = observation)
}
