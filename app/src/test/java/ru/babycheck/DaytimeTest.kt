package ru.babycheck

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class DaytimeTest {
    private val day = LocalDate.of(2026, 12, 27)
    private val zone = ZoneId.of("Europe/Moscow")
    private fun at(hour: Int, minute: Int = 0) = day.atStartOfDay(zone).plusHours(hour.toLong())
        .plusMinutes(minute.toLong()).toInstant().toEpochMilli()
    private fun sleep(start: Int, end: Int) = SleepInterval(at(start), at(end))
    private fun rhythm(vararg sleeps: SleepInterval, now: Long, active: Long? = null) =
        dayRhythm(mergeSleepIntervals(sleeps.toList()), day, now, zone, active)

    @Test fun twoWakeWindowsAreAddedAndMorningSleepOnlyCountsInFullDay() {
        val raw = rhythm(sleep(-4, 6), sleep(8, 11), now = at(13))
        val daytime = raw.daytime(at(13), zone)
        assertEquals(at(6), daytime.wake)
        assertEquals(240 * MINUTE_MS, daytime.awakeMs)
        assertEquals(180 * MINUTE_MS, daytime.sleepMs)
        assertEquals(1, daytime.naps)
        assertEquals(540 * MINUTE_MS, raw.duration(RhythmKind.SLEEP))
        assertTrue(daytime.segments.last().ongoing)
    }

    @Test fun nightWakingsAndBedtimeAreExcludedAndOverlappingNapsAreMerged() {
        val now = at(36)
        val raw = rhythm(sleep(-4, 2), sleep(3, 6), sleep(8, 9), sleep(12, 13),
            SleepInterval(at(12, 30), at(13, 30)), sleep(20, 22), sleep(23, 30), now = now)
        val daytime = raw.daytime(now, zone)
        assertEquals(at(6), daytime.wake)
        assertEquals(at(20), daytime.bedtime)
        assertEquals(150 * MINUTE_MS, daytime.sleepMs)
        assertEquals(690 * MINUTE_MS, daytime.awakeMs)
        assertEquals(2, daytime.naps)
        assertEquals(daytime.awakeMs + 120 * MINUTE_MS, raw.duration(RhythmKind.AWAKE))
    }

    @Test fun runningTimerStopsWakeAndOnlyCountsDuringDaytime() {
        val nap = rhythm(sleep(-4, 6), now = at(9), active = at(8)).daytime(at(9), zone)
        assertEquals(120 * MINUTE_MS, nap.awakeMs)
        assertEquals(60 * MINUTE_MS, nap.sleepMs)
        assertTrue(nap.segments.last().ongoing)
        val night = rhythm(sleep(-4, 6), sleep(8, 9), now = at(21), active = at(20)).daytime(at(21), zone)
        assertEquals(60 * MINUTE_MS, night.sleepMs)
        assertEquals(at(20), night.bedtime)
    }

    @Test fun unknownHoursAreNotCountedAndEarlierWakeCanBeSet() {
        assertNull(rhythm(now = at(13)).daytime(at(13), zone).wake)
        assertNull(rhythm(now = at(7), active = at(-3)).daytime(at(7), zone).wake)
        val past = rhythm(sleep(-4, 4), sleep(8, 9), now = at(31))
        val manual = past.daytime(at(31), zone, at(4))
        assertEquals(240 * MINUTE_MS, manual.awakeMs)
        assertEquals(60 * MINUTE_MS, manual.sleepMs)
        val earlyBed = past.daytime(at(31), zone, at(4), at(18))
        assertEquals(780 * MINUTE_MS, earlyBed.awakeMs)
    }

    @Test fun manualBedtimeAllowsLateNapAndDoesNotMutateDay() {
        val raw = rhythm(sleep(-3, 7), sleep(19, 20), sleep(22, 30), now = at(32))
        val adjusted = raw.daytime(at(32), zone, bedtimeOverride = at(22))
        assertEquals(60 * MINUTE_MS, adjusted.sleepMs)
        assertEquals(840 * MINUTE_MS, adjusted.awakeMs)
        assertEquals(0L, raw.daytime(at(32), zone).sleepMs)
        assertEquals(600 * MINUTE_MS, raw.duration(RhythmKind.SLEEP))
    }
}
