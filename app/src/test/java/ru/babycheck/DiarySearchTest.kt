package ru.babycheck

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DiarySearchTest {
    private val first = Event("first", SOLIDS, 1_000L, detail = "Печёное яблоко", note = "Заметили сыпь")
    private val second = first.copy(id = "second", start = 2_000L)
    private val otherFood = first.copy(id = "other", start = 3_000L, note = "Без реакции")
    private val otherType = Event("bath", "Купание", 4_000L, note = "Заметили сыпь")
    private val events = listOf(first, otherType, second, otherFood)

    @Test fun matchesWordsAcrossFieldsIgnoringCaseAndYoAndSortsByNewest() = runBlocking {
        val result = searchDiaryEvents(events, "  ПРИКОРМ\tПЕЧЕНОЕ\nсыпь  ")

        assertEquals(listOf(second, first), result)
    }

    @Test fun blankAndUnmatchedQueriesReturnNoEntries() = runBlocking {
        assertEquals(emptyList<Event>(), searchDiaryEvents(events, " \t\n"))
        assertEquals(emptyList<Event>(), searchDiaryEvents(events, "кабачок"))
    }

    @Test fun findsDiaperRecordByBothStoredAndDisplayedName() = runBlocking {
        val diaper = Event("diaper", DIAPER, 2_000L, detail = DIAPER_STOOL)

        assertEquals(listOf(diaper), searchDiaryEvents(listOf(diaper), "Какательные дела"))
        assertEquals(listOf(diaper), searchDiaryEvents(listOf(diaper), "стул"))
    }
}
