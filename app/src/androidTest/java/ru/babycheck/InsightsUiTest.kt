package ru.babycheck

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class InsightsUiTest {
    @get:Rule val ui = createComposeRule()
    @Test fun sleepChartDisplaysDailySegmentsAndChangesRange() {
        val start = LocalDate.of(2026, 12, 11).atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val events = listOf(Event(kind = SLEEP, start = start, end = start + 120 * MINUTE_MS))
        ui.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SleepChart(events, start + 180 * MINUTE_MS)
                }
            }
        }
        ui.onNodeWithTag("sleep-timeline").assertExists()
        ui.onNodeWithText("Бодрствование · сейчас").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("sleep-chart").assertExists()
        ui.onNodeWithText("30 дней").performScrollTo().performClick()
        ui.onNodeWithText("Среднее включает все 30 дней. Нулевой столбец означает отсутствие записанного сна.").assertExists()
    }
    @Test fun foodHistorySearchAndExpandShowsSavedReaction() {
        val events = listOf(Event(kind="Прикорм",start=1,detail="Кабачок",note="Без реакции"),Event(kind="Прикорм",start=2,detail="Яблоко",note="Наблюдение"))
        ui.setContent { MaterialTheme { FoodHistoryView(events, busy = false, edit = {}, delete = {}) } }
        ui.onNodeWithText("Найти продукт").performTextInput("Кабачок")
        ui.onNodeWithText("Яблоко").assertDoesNotExist()
        ui.onNodeWithText("Показать кормления и реакции").performScrollTo().performClick()
        ui.onNodeWithTag("food-history-list").performScrollToNode(hasText("Без реакции"))
        ui.onNodeWithText("Без реакции").assertIsDisplayed()
    }
}
