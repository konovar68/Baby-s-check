package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DiaryReportTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val first = LocalDate.of(2026, 12, 7)
    private val profile = Profile("Миша", "2026-04-04")
    private val period = ReportPeriod(first, first.plusDays(1))

    private fun time(day: Long, hour: Int, minute: Int = 0): Long =
        first.plusDays(day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test fun recordsAtBothDateBoundariesAreIncludedAndNotesArePreserved() {
        val formula = Event("formula", FORMULA, time(0, 0), value = 90.0)
        val solids = Event("solids", SOLIDS, time(1, 23, 59), detail = "Кабачок", note = "Без реакции")
        val height = Event("height", "Рост", time(0, 14), value = 69.5)
        val weightEarlier = Event("earlier", "Вес", time(0, 15), value = 7.8)
        val weightLater = Event("later", "Вес", time(1, 15), value = 7.9)
        val events = listOf(
            weightLater, height, solids, weightEarlier, formula,
            Event("too-early", FORMULA, time(-1, 23, 59), value = 55.0),
            Event("too-late", "Рост", time(2, 0), value = 99.0),
        )

        val report = diaryReport(events, profile, period, zone)
        assertEquals(profile, report.profile)
        assertEquals(listOf(formula, solids), report.feedings)
        assertEquals(listOf(height), report.heights)
        assertEquals(listOf(weightEarlier, weightLater), report.weights)
    }

    @Test fun sleepIncludesOnlyTheOverlapAndMatchesTheDiaryAcrossMidnight() {
        val events = listOf(
            Event("overnight", SLEEP, time(-1, 23), time(0, 2)),
            Event("overlap", SLEEP, time(0, 1), time(0, 4)),
            Event("end", SLEEP, time(1, 23), time(2, 3)),
            Event("outside", SLEEP, time(2, 5), time(2, 6)),
        )

        val report = diaryReport(events, profile, period, zone)
        assertEquals(sleepRange(events, period.last, 2, zone), report.sleep)
        assertEquals(5 * 60 * 60_000L, report.sleep.sumOf(SleepDay::totalMs))
    }

    @Test fun emptyPeriodKeepsProfileAndHasNoRecordedSleepOrMeasurements() {
        val report = diaryReport(emptyList(), profile, period, zone)
        assertEquals(profile, report.profile)
        assertTrue(report.sleep.isEmpty() && report.feedings.isEmpty() && report.heights.isEmpty() && report.weights.isEmpty())
    }
}
