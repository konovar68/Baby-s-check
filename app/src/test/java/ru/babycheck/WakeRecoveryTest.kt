package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WakeRecoveryTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 12, 12)
    private val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(h: Int, m: Int = 0) = midnight + (60 * h + m) * MINUTE_MS
    private fun sleep(start: Int, end: Int) = Event(kind = SLEEP, start = at(start), end = at(end))
    private val fixed = WakeSettings(intervalMinutes = 120)

    @Test fun noMorningRequiredAfterAnAfternoonOrEarlyWake() {
        for (h in listOf(4, 12, 16)) {
            val p = predictWake(listOf(sleep(h - 1, h)), at(h), false, fixed, zone)
            assertEquals(at(h), p.wake)
            assertEquals(at(h + 2), p.target)
            assertNull(p.window)
        }
    }

    @Test fun lateNapResumesForecastAndRunningSleepPausesIt() {
        val events = listOf(sleep(-4, 6), sleep(19, 20))
        assertNull(predictWake(events, at(20), true, fixed, zone).wake)
        val p = predictWake(events, at(20), false, fixed, zone)
        assertEquals(at(20), p.wake)
        assertEquals(at(22), p.target)
        assertEquals(2, p.window)
    }

    @Test fun manualRiseWorksWithoutAnySleepAndNewerSleepWins() {
        val bounds = { day: LocalDate -> if (day == today) DayBounds(at(7)) else DayBounds() }
        val p = predictWake(emptyList(), at(8), false, fixed, zone, bounds)
        assertEquals(at(9), p.target)
        assertEquals(at(12), predictWake(listOf(sleep(9, 10)), at(11), false, fixed, zone, bounds).target)
    }

    @Test fun manualBedtimePausesUntilLaterWake() {
        val bounds = { day: LocalDate -> if (day == today) DayBounds(at(7), at(19)) else DayBounds() }
        val p = predictWake(emptyList(), at(20), false, fixed, zone, bounds)
        assertNull(p.target)
        assertEquals(at(19), p.bedtime)
        assertEquals(at(23), predictWake(listOf(sleep(19, 21)), at(21), false, fixed, zone, bounds).target)
    }

    @Test fun previousWakeSurvivesMidnightButExpires() {
        val events = listOf(sleep(-2, -1))
        assertEquals(at(1), predictWake(events, at(0, 30), false, fixed, zone).target)
        assertNull(predictWake(events, at(9), false, fixed, zone).wake)
    }

    @Test fun partialDayUsesTypicalGapWithoutGuessingMorningOrOrdinal() {
        val past = listOf(sleep(-12, -11), sleep(-9, -8), sleep(-6, -5), sleep(-3, -2))
        val p = predictWake(past + sleep(12, 13), at(14), false, WakeSettings(), zone)
        assertNull(p.window)
        assertEquals(120, p.learnedMinutes)
        assertEquals(at(15), p.target)
    }

    @Test fun insufficientHistoryStillShowsActualWakeAndIgnoresFutureEnd() {
        val p = predictWake(listOf(sleep(12, 13), sleep(15, 16)), at(14), false, WakeSettings(), zone)
        assertEquals(at(13), p.wake)
        assertNull(p.target)
    }

    @Test fun counterChangesDirectionAtTarget() {
        assertEquals("До сна · 01:02:03", sleepCountdown(at(13, 2) + 3000, at(12)))
        assertEquals("До сна · 00:00:01", sleepCountdown(at(12), at(12) - 1))
        assertEquals("Расчётное время сна наступило", sleepCountdown(at(12), at(12)))
        assertEquals("После расчётного времени · 00:07:05", sleepCountdown(at(12), at(12, 7) + 5000))
    }
}
