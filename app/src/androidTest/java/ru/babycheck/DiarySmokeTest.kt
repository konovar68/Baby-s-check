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

    @Test fun feedingOffersThreeTypesAndOpensTheSelectedEditor() {
        ui.onNodeWithText("Кормление").performClick()
        ui.onNodeWithText(BREASTFEEDING).assertIsDisplayed()
        ui.onNodeWithText(SOLIDS).assertIsDisplayed()
        ui.onNodeWithText(FORMULA).performClick()
        ui.onNodeWithText("Смесь ▾").assertIsDisplayed()
        ui.onNodeWithText("Объём, мл").assertIsDisplayed()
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

    private fun openSection(label: String) {
        val menu = ui.onNodeWithContentDescription("Открыть меню")
        if (menu.isDisplayed()) menu.performClick()
        ui.onNode(hasText(label) and hasClickAction()).performClick()
    }
}
