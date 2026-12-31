package ru.babycheck

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DevelopmentUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun markSkillAndFindNoteInCalendar() {
        val today = LocalDate.of(2026, 12, 14)
        val profile = Profile(birthday = today.minusMonths(6).toString())
        val records = mutableStateOf(emptyList<CareItem>())
        ui.setContent {
            MaterialTheme {
                SkillsScreen(records.value, profile, today, false,
                    { records.value = listOf(it) }, { records.value = emptyList() }, {}, Modifier)
            }
        }
        val skill = milestones.first { it.months == 6 }
        val list = ui.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText(skill.title))
        ui.onNodeWithText(skill.title).performClick()
        ui.onNode(hasSetTextAction()).performTextInput("Получилось на коврике")
        ui.onNodeWithText("Сохранить").performClick()
        ui.onNodeWithText("Календарь · 1").performClick()
        list.performScrollToNode(hasText("Получилось на коврике"))
        ui.runOnIdle {
            assertEquals(skill.id, records.value.single().id)
            assertEquals(today.toString(), records.value.single().day)
        }
    }

    @Test fun saveClothingRangeAndShowInHistory() {
        val records = mutableStateOf(emptyList<CareItem>())
        ui.setContent {
            MaterialTheme {
                SizesScreen(records.value, Profile(), LocalDate.of(2026, 12, 14), false,
                    { records.value = listOf(it) }, { records.value = emptyList() }, Modifier)
            }
        }
        ui.onAllNodesWithText("Добавить").onFirst().performClick()
        ui.onNode(hasSetTextAction()).performTextInput("74–80")
        ui.onNodeWithText("Сохранить").performClick()
        ui.onNodeWithText("74–80").assertExists()
        ui.onNodeWithText("История · 1").performClick()
        ui.onNodeWithText("14.12.2026 · 74–80", substring = true).assertExists()
    }
}
