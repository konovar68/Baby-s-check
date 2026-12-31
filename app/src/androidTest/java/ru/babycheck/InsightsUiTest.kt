package ru.babycheck

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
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
    @Test fun wakeCounterTicksPastForecastAndStopsDuringSleep() {
        val now = mutableStateOf(119000L)
        val sleeping = mutableStateOf(false)
        ui.setContent {
            MaterialTheme {
                Column { WakeStatus(WakePrediction(0L, 120000L, null), sleeping.value, now.value, ZoneId.of("UTC"), false) }
            }
        }
        ui.onNodeWithTag("sleep-countdown").assertTextEquals("До сна · 00:00:01")
        ui.runOnIdle { now.value = 122000L }
        ui.onNodeWithTag("sleep-countdown").assertTextEquals("После расчётного времени · 00:00:02")
        ui.runOnIdle { sleeping.value = true }
        ui.onNodeWithTag("sleep-countdown").assertDoesNotExist()
    }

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
    @Test fun daytimeAndFullDayAreBothVisible() {
        val midnight = LocalDate.of(2026, 12, 11).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        fun at(hour: Int) = midnight + hour * 60L * MINUTE_MS
        val events = listOf(Event(kind = SLEEP, start = at(-3), end = at(6)), Event(kind = SLEEP, start = at(8), end = at(11)))
        ui.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { SleepChart(events, at(13)) }
            }
        }
        val daytime = hasAnyAncestor(hasTestTag("daytime-card"))
        ui.onNode(daytime and hasText("4 ч 0 мин")).assertExists()
        ui.onNode(daytime and hasText("3 ч 0 мин")).assertExists()
        ui.onNodeWithText("За сутки · с 00:00").assertExists()
        ui.onNodeWithText("Уточнить").performScrollTo().performClick()
        ui.onNodeWithText("Границы дня").assertIsDisplayed()
    }

    @Test fun checklistRefreshesWhenMealIsSavedEditedAndRemoved() {
        val meals = mutableStateOf(emptyList<Event>())
        ui.setContent {
            MaterialTheme {
                FoodScreen(meals.value, LocalDate.now(), busy = false, customFoods = listOf("Кервель"),
                    saveCustomFoods = {}, add = { _, _ -> }, edit = {}, delete = {})
            }
        }
        ui.onNodeWithText("Только отмеченные · 0").performClick()
        val meal = Event(kind = SOLIDS, start = 1, detail = "Кервель",
            foodObservation = FoodObservation(listOf("Яблоко")))
        ui.runOnIdle { meals.value = listOf(meal) }
        ui.onNodeWithText("Только отмеченные · 2").assertExists()
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Яблоко"))
        list.performScrollToNode(hasText("Кервель"))
        ui.runOnIdle { meals.value = listOf(meal.copy(detail = "Яблоко")) }
        list.performScrollToIndex(0)
        ui.onNodeWithText("Только отмеченные · 1").assertExists()
        ui.runOnIdle { meals.value = emptyList() }
        ui.onNodeWithText("Только отмеченные · 0").assertExists()
    }

    @Test fun unknownFoodCanBeSavedFromSearchBeforeAnyMeal() {
        val saved = mutableStateOf(emptyList<String>())
        val recorded = mutableListOf<String>()
        ui.setContent {
            MaterialTheme {
                FoodScreen(emptyList(), LocalDate.now(), busy = false, customFoods = saved.value,
                    saveCustomFoods = { saved.value = it }, add = { _, food -> recorded.add(food) },
                    edit = {}, delete = {})
            }
        }
        ui.onNodeWithText("Найти продукт").performTextInput("Кервель")
        ui.onNodeWithText("＋ Добавить свой продукт").performClick()
        ui.onNode(hasSetTextAction() and hasText("Кервель") and hasAnyAncestor(isDialog())).assertExists()
        ui.onNodeWithText("Добавить").performClick()
        ui.runOnIdle {
            check(saved.value == listOf("Кервель"))
            check(recorded.isEmpty())
        }
        ui.onNodeWithText("0 из 1").performScrollTo().assertIsDisplayed()
        ui.onNode(isToggleable() and hasAnyAncestor(hasText("Кервель"))).performScrollTo().performClick()
        ui.runOnIdle { check(recorded.single() == "Кервель") }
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
