package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class StoolHistoryTest {
    private val zone = ZoneId.of("Europe/Moscow")

    @Test fun stoolAndMixedDiapersAreGroupedByLocalDateNewestFirst() {
        val first = diaper("first", "2026-12-09T20:55:00Z", "Стул")
        val second = diaper("second", "2026-12-09T21:05:00Z", "Смешанный")
        val third = diaper("third", "2026-12-10T09:00:00Z", "Стул")
        val wet = diaper("wet", "2026-12-10T10:00:00Z", "Мочеиспускание")
        val note = wet.copy(id = "note", kind = SOLIDS, detail = "Стул")

        val entries = stoolEntries(listOf(second, first, third, wet, note))
        val days = stoolDays(entries, zone)

        assertEquals(listOf(third, second, first), entries)
        assertEquals(listOf(first), days[LocalDate.of(2026, 12, 9)])
        assertEquals(listOf(third, second), days[LocalDate.of(2026, 12, 10)])
    }

    @Test fun elapsedDaysCountMidnightInTheLocalZone() {
        val entry = diaper("entry", "2026-12-09T20:55:00Z", "Стул")
        val date = LocalDate.of(2026, 12, 9)

        assertEquals("Сегодня, 23:55", lastStoolLabel(entry, date, zone))
        assertEquals("1 день назад · 09.12.2026 23:55", lastStoolLabel(entry, date.plusDays(1), zone))
        assertEquals("3 дня назад · 09.12.2026 23:55", lastStoolLabel(entry, date.plusDays(3), zone))
        assertEquals("11 дней назад · 09.12.2026 23:55", lastStoolLabel(entry, date.plusDays(11), zone))
        assertNull(lastStoolLabel(null, date, zone))
    }

    @Test fun gridStartsOnMondayAndFitsALeapMonthAndASixWeekMonth() {
        val leapFebruary = YearMonth.of(2024, 2)
        val february = calendarWeeks(leapFebruary)
        assertEquals(listOf(null, null, null, leapFebruary.atDay(1)), february.first().take(4))
        assertEquals(leapFebruary.atEndOfMonth(), february.flatten().filterNotNull().last())

        val march2026 = YearMonth.of(2026, 3)
        val march = calendarWeeks(march2026)
        assertEquals(6, march.size)
        assertEquals((1..31).map(march2026::atDay), march.flatten().filterNotNull())
    }

    private fun diaper(id: String, time: String, type: String) =
        Event(id, DIAPER, Instant.parse(time).toEpochMilli(), detail = type)
}
