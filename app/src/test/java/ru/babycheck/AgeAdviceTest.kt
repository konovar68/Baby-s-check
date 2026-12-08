package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class AgeAdviceTest {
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
        sleepBoundaries.forEach { (months, hours) -> assertEquals(hours, adviceForAge(months)?.sleepHours) }
        for (boundary in listOf(6L, 9L, 12L, 24L, 72L, 156L)) {
            assertNotEquals(adviceForAge(boundary - 1)?.feeding, adviceForAge(boundary)?.feeding)
        }
        assertNull(adviceForAge(216))
    }
}
