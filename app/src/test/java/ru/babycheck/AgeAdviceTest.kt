package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AgeAdviceTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test fun ageUsesCompletedCalendarMonths() {
        assertEquals(5L, ageInMonths("2026-01-31", LocalDate.of(2026, 7, 30)))
        assertEquals(6L, ageInMonths("2026-01-31", LocalDate.of(2026, 7, 31)))
        assertEquals(1L, ageInMonths("2026-01-31", LocalDate.of(2026, 2, 28)))
        assertEquals(12L, ageInMonths("2024-02-29", LocalDate.of(2025, 2, 28)))
        assertNull(ageInMonths("", LocalDate.of(2026, 7, 31)))
        assertNull(ageInMonths("2026-08-01", LocalDate.of(2026, 7, 31)))
    }

    @Test fun sleepAndFeedingChangeAtTheirOwnAgeThresholds() {
        val sleepBoundaries = mapOf(0L to (14..17), 3L to (14..17), 4L to (12..16), 11L to (12..16),
            12L to (11..14), 35L to (11..14), 36L to (10..13), 72L to (9..12), 156L to (8..10))
        sleepBoundaries.forEach { (months, hours) -> assertEquals(hours, adviceForAge(months, today)?.sleepHours) }
        for (boundary in listOf(6L, 9L, 12L, 24L, 72L, 156L)) {
            assertNotEquals(adviceForAge(boundary - 1, today)?.feeding, adviceForAge(boundary, today)?.feeding)
        }
        assertNull(adviceForAge(216, today))
    }

    @Test fun everyAgeGroupHasThreeDistinctSourcedTipsOnEachTopic() {
        for (months in listOf(0L, 4L, 6L, 9L, 12L, 24L, 36L, 72L, 156L)) {
            val rotation = (0L..2L).map { checkNotNull(adviceForAge(months, today, it)) }
            assertEquals(3, rotation.distinctBy { it.feeding.body }.size)
            assertEquals(3, rotation.distinctBy { it.sleep.body }.size)
            assertEquals(1, rotation.distinctBy { it.sleepHours }.size)
            assertEquals(1, rotation.distinctBy { it.includesNaps }.size)
            rotation.forEach {
                check(it.feeding.sources.isNotEmpty() && it.sleep.sources.isNotEmpty())
            }
        }
    }

    @Test fun manualRefreshAndNextDayBothAdvanceTheTips() {
        val initial = adviceForAge(7, today)
        val refreshed = adviceForAge(7, today, refreshOffset = 1)
        val tomorrow = adviceForAge(7, today.plusDays(1), refreshOffset = 1)
        assertNotEquals(initial, refreshed)
        assertNotEquals(refreshed, tomorrow)
        assertEquals(refreshed, adviceForAge(7, today, refreshOffset = 1))
        assertEquals(refreshed, adviceForAge(7, today.plusDays(1)))
        assertEquals(initial, adviceForAge(7, today, refreshOffset = 3))
    }
}
