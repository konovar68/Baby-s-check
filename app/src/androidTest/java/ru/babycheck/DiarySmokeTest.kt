package ru.babycheck

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DiarySmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    @Test fun savesEventAndRetainsItAfterRecreation() {
        openSection("Дневник")
        ui.onNodeWithText("+ Добавить событие").performClick()
        ui.onNodeWithText("Сон ▾").performClick()
        ui.onNodeWithText("Купание").performClick()
        ui.onNodeWithText("Заметки").performTextInput("Проверка сохранения")
        ui.onNodeWithText("Сохранить").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Проверка сохранения").fetchSemanticsNodes().isNotEmpty() }
        ui.activityRule.scenario.recreate()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Проверка сохранения").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Купание").assertIsDisplayed()
    }
    @Test fun timerSurvivesRecreationAndCanBeSaved() {
        ui.onNodeWithTag("today-overview").assertIsDisplayed()
        ui.onNodeWithTag("quick-sleep").performClick()
        ui.onNodeWithText("Начать таймер сна").performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Завершить и сохранить").fetchSemanticsNodes().isNotEmpty() }
        openSection("Дневник")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Завершить и сохранить").assertIsDisplayed().performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Завершить и сохранить").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithText("Начать").assertIsDisplayed()
    }

    @Test fun sleepContinuesWhenWalkEndsAfterRecreation() {
        val store = ui.activity.applicationContext.diaryStore
        check(store.walk.value == null && store.timer.value == null)
        val ids = mutableSetOf<String>()
        try {
            ui.onNodeWithTag("walk-toggle").performScrollTo().performClick()
            ui.waitUntil(10000) { store.walk.value != null }
            val walk = checkNotNull(store.walk.value)
            ids.add(walk.id)
            ui.waitUntil(10000) { ui.onAllNodes(hasTestTag("quick-sleep") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("quick-sleep").performScrollTo().performClick()
            ui.onNodeWithText("Начать таймер сна").performClick()
            ui.waitUntil(10000) { store.timer.value?.kind == SLEEP }
            val sleep = checkNotNull(store.timer.value)
            ids.add(sleep.id)
            ui.activityRule.scenario.recreate()
            ui.onNodeWithTag("walk-toggle").assertTextEquals("Завершить").performScrollTo().performClick()
            ui.waitUntil(10000) { store.walk.value == null }
            org.junit.Assert.assertEquals(sleep, store.timer.value)
            ui.waitUntil(10000) { ui.onAllNodes(hasText("Завершить и сохранить") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Завершить и сохранить").performScrollTo().performClick()
            ui.waitUntil(10000) { store.timer.value == null }
            val saved = runBlocking { store.db.events().all().filter { it.id in ids } }
            org.junit.Assert.assertEquals(setOf(WALK, SLEEP), saved.map { it.kind }.toSet())
        } finally {
            runBlocking {
                ids.forEach { store.finishTimer(it); store.db.events().delete(it) }
                store.refreshDiaryOutputs()
            }
        }
    }

    @Test fun feedingOffersThreeTypesAndOpensTheSelectedEditor() {
        ui.onNodeWithText("Кормление").performClick()
        ui.onNodeWithText(BREASTFEEDING).assertIsDisplayed()
        ui.onNodeWithText(SOLIDS).assertIsDisplayed()
        ui.onNodeWithText(FORMULA).performClick()
        ui.onNodeWithText("Смесь ▾").assertIsDisplayed()
        ui.onNodeWithText("Объём, мл").assertIsDisplayed()
    }

    @Test fun declinedLunchWithoutDishIsSavedAndReopensWithMilkAnswer() {
        val dao = ui.activity.applicationContext.diaryStore.db.events()
        val ids = runBlocking { dao.all().map { it.id }.toSet() }
        try {
            ui.onNodeWithText("Кормление").performClick()
            ui.onNodeWithText(SOLIDS).performClick()
            ui.onNodeWithText("Обед").performScrollTo().performClick()
            ui.onNodeWithText("Отказ").performScrollTo().performClick()
            ui.onNodeWithText("ГВ").performScrollTo().performClick()
            ui.onNodeWithText("Сохранить").performClick()
            ui.waitUntil(10000) { runBlocking { dao.all().any { it.id !in ids && it.refused } } }
            val saved = runBlocking { dao.all().single { it.id !in ids && it.refused } }
            org.junit.Assert.assertEquals(Meal.LUNCH, saved.foodObservation?.meal)
            org.junit.Assert.assertEquals(Milk.BREAST, saved.foodObservation?.milk)
            org.junit.Assert.assertTrue(saved.detail.isBlank())
            openSection("Прикорм")
            ui.onNodeWithText("Аппетит").performClick()
            ui.onNodeWithText("＋ Записать · Обед").assertExists()
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Обед · Отказ · После сна · ГВ"))
        } finally {
            runBlocking { dao.all().filter { it.id !in ids && it.refused }.forEach { dao.delete(it.id) } }
        }
    }

    @Test fun diaperOpensItsTypePickerDirectly() {
        ui.onNodeWithText(DIAPER).performClick()
        ui.onNodeWithText("Мочеиспускание").assertIsDisplayed()
        ui.onNodeWithText(STOOL_LABEL).assertIsDisplayed()
        ui.onNodeWithText("Смешанный").assertIsDisplayed()
    }

    @Test fun filteringTheTimelineLeavesTheDailySummaryIntact() {
        val dao = ui.activity.applicationContext.diaryStore.db.events()
        val now = System.currentTimeMillis()
        val formula = Event(kind = FORMULA, start = now, value = 60.0, note = "Смесь для проверки фильтра")
        val diaper = Event(kind = DIAPER, start = now, detail = "Мочеиспускание", note = "Подгузник для проверки фильтра")
        try {
            runBlocking {
                dao.put(formula)
                dao.put(diaper)
            }
            openSection("Дневник")
            val timeline = ui.onNodeWithTag("diary-timeline")
            val summary = ui.onNode(hasText("Кормлений:", substring = true))
            timeline.performScrollToNode(hasText(formula.note))
            ui.onNodeWithText(formula.note).assertIsDisplayed()
            val originalSummary = summary.fetchSemanticsNode().config[SemanticsProperties.Text].single().text

            timeline.performScrollToNode(hasText("Все события"))
            ui.onNodeWithText("Все события").performClick()
            ui.onNodeWithTag("diary-filter-$DIAPER").performClick()
            timeline.performScrollToNode(hasText(diaper.note))
            ui.onNodeWithText(diaper.note).assertIsDisplayed()
            ui.onNodeWithText(formula.note).assertDoesNotExist()
            summary.assertTextEquals(originalSummary)

            timeline.performScrollToNode(hasText(DIAPER) and hasClickAction())
            ui.onNode(hasText(DIAPER) and hasClickAction()).performClick()
            ui.onNodeWithTag("diary-filter-Все события").performClick()
            timeline.performScrollToNode(hasText(formula.note))
            ui.onNodeWithText(formula.note).assertIsDisplayed()
        } finally {
            runBlocking {
                dao.delete(formula.id)
                dao.delete(diaper.id)
            }
        }
    }

    @Test fun drawerOpensTheSelectedSection() {
        openSection("Самочувствие")
        ui.onNodeWithText("Дневник самочувствия").assertIsDisplayed()
        openSection("Сегодня")
        ui.onNodeWithTag("today-overview").assertIsDisplayed()
    }

    @Test fun backClosesSearchBeforeReturningToToday() {
        openSection("Дневник")
        ui.onNodeWithText("Поиск по истории").performClick()

        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("diary-timeline").assertIsDisplayed()

        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithTag("today-overview").assertIsDisplayed()
    }

    @Test fun marksOneToothAndRetainsItAfterRecreation() {
        val dao = ui.activity.applicationContext.diaryStore.db.care()
        val tooth = ToothPair.LOWER_CENTRAL.teeth.first()
        val previous = runBlocking { dao.all().firstOrNull { it.id == tooth.id } }
        try {
            runBlocking { dao.delete(tooth.id) }
            ui.onNodeWithContentDescription("Открыть меню").performClick()
            ui.onNode(hasText("Зубы") and hasClickAction()).performScrollTo().performClick()
            ui.onNodeWithTag(tooth.id).performScrollTo().performClick()
            ui.onNodeWithText("Обычно · 6–10 мес.").assertIsDisplayed()
            ui.onNodeWithText("Сохранить").performClick()

            val savedTooth = hasTestTag(tooth.id) and
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Дата отмечена")
            ui.waitUntil(10_000) { ui.onAllNodes(savedTooth).fetchSemanticsNodes().isNotEmpty() }
            ui.activityRule.scenario.recreate()
            ui.waitUntil(10_000) { ui.onAllNodes(savedTooth).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            runBlocking {
                if (previous == null) dao.delete(tooth.id) else dao.put(previous)
            }
        }
    }

    @Test fun dataShowsInstalledVersionAndChangeHistory() {
        val menu = ui.onNodeWithContentDescription("Открыть меню")
        if (menu.isDisplayed()) menu.performClick()
        ui.onNode(hasText("Данные") and hasClickAction()).performScrollTo().performClick()
        ui.onNodeWithText(BuildConfig.VERSION_NAME, substring = true).assertIsDisplayed()
        ui.onNodeWithText("Что нового").performScrollTo().performClick()
        ui.onNodeWithText("Что нового в дневнике").assertIsDisplayed()
        ui.onNodeWithText("Понятно").performClick()
        ui.onNodeWithText("Восстановить из копии").performScrollTo().assertIsDisplayed()
    }

    private fun openSection(label: String) {
        val menu = ui.onNodeWithContentDescription("Открыть меню")
        if (menu.isDisplayed()) menu.performClick()
        ui.onNode(hasText(label) and hasClickAction()).performClick()
    }
}
