package ru.babycheck

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FoodObservationTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val firstDay = LocalDate.of(2026, 12, 3)

    @Test fun checklistCoversAllAllergenGroupsAndKeepsIndividualNutsSeparate() {
        val catalogue = foodCatalogue.flatMap(FoodCategory::products)
        assertEquals(AllergenGroup.entries.toSet(), catalogue.mapNotNull(FoodProduct::allergen).toSet())
        assertEquals("🍒", matchingProduct("ВИШНЯ")?.emoji)
        assertEquals("🥜", matchingProduct("Арахисовая паста")?.emoji)
        assertEquals(AllergenGroup.TREE_NUTS, matchingProduct("Кешью")?.allergen)

        val observed = productObservations(listOf(event("Миндаль", firstDay)))
        assertTrue(foodProductKey("Миндаль") in observed)
        assertFalse(foodProductKey("Кешью") in observed)
    }

    @Test fun catalogueSearchFindsRequestedProductsByNameAndAlias() {
        val catalogue = foodCatalogue.flatMap(FoodCategory::products)
        val expected = mapOf(
            "пекинскую капусту" to "Пекинская капуста",
            "капуста пекинская" to "Пекинская капуста",
            "камбала" to "Камбала",
            "семга" to "Лосось",
            "фисташки" to "Фисташка",
            "арахисовая паста" to "Арахис",
            "кедровые орехи" to "Кедровый орех",
            "перепелиные яйца" to "Перепелиное яйцо",
            "драконий фрукт" to "Питахайя",
            "лобстер" to "Омар",
            "гребешки" to "Морской гребешок",
        )

        for ((query, name) in expected) {
            assertTrue(query, catalogue.any { it.name == name && matchesCatalogueQuery(it, query) })
        }
        assertTrue(foodCatalogue.any { matchesCatalogueQuery(it.title, "морепродукты") })
        assertTrue(matchesCatalogueQuery(AllergenGroup.TREE_NUTS.title, "орехи"))
        assertEquals(catalogue.size, catalogue.map { foodProductKey(it.name) }.distinct().size)
        assertEquals(AllergenGroup.PEANUT, matchingProduct("Арахис")?.allergen)
        assertEquals(AllergenGroup.TREE_NUTS, matchingProduct("Фисташки")?.allergen)
        assertEquals(AllergenGroup.CRUSTACEANS, matchingProduct("Лобстер")?.allergen)
        assertEquals(AllergenGroup.MOLLUSKS, matchingProduct("Кальмар")?.allergen)
    }

    @Test fun addingAliasesPreservesOlderRecordsAndCountsTheProductOnlyOnce() {
        val ingredients = listOf("Фисташка", "Фисташки")
        val meal = event("Смесь орехов", firstDay, FoodObservation(ingredients, reaction = true))
        val restored = TransferJson.decode(TransferJson.encode(listOf(meal), Profile())).events.single()
        val traces = productObservations(listOf(restored, event("Пекинка", firstDay)))
        val checklist = FoodChecklist(traces)

        assertEquals(meal, restored)
        assertEquals(listOf(meal), traces.getValue(foodProductKey("Фисташка")).events)
        assertEquals(2, checklist.overall.tried)
        assertEquals(1, checklist.allergens.tried)
        assertEquals(0, checklist.own.total)
        assertEquals(listOf("Фисташка"), enteredIngredients(ingredients.joinToString(", ")))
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
        assertEquals(FoodProgress(1, AllergenGroup.entries.size), checklist.allergenGroups)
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
