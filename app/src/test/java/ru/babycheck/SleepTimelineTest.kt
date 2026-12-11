package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SleepTimelineTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val day = LocalDate.of(2026, 12, 11)

    @Test fun alternatingIntervalsHaveSeparateTotalsAndTodayIncludesCurrentAwakeTime() {
        val sleeps = listOf(
            SleepInterval(at(day, 0, 30), at(day, 9, 1)),
            SleepInterval(at(day, 11, 52), at(day, 12, 32)),
        )
        val timeline = dayRhythm(sleeps, day, at(day, 14, 30), zone)
        assertEquals(listOf(RhythmKind.SLEEP, RhythmKind.AWAKE, RhythmKind.SLEEP, RhythmKind.AWAKE),
            timeline.segments.map(RhythmSegment::kind))
        assertEquals(551 * MINUTE_MS, timeline.duration(RhythmKind.SLEEP))
        assertEquals(289 * MINUTE_MS, timeline.duration(RhythmKind.AWAKE))
        assertEquals(at(day, 9, 1), timeline.segments[1].start)
        assertEquals(at(day, 11, 52), timeline.segments[1].end)
        assertFalse(timeline.segments[1].ongoing)
        assertTrue(timeline.segments.last().ongoing)

        val past = dayRhythm(sleeps, day, at(day.plusDays(1), 10), zone)
        assertEquals(171 * MINUTE_MS, past.duration(RhythmKind.AWAKE))
    }

    @Test fun aKnownGapCrossingMidnightIsClippedAndMissingDaysStayEmpty() {
        val previous = day.minusDays(1)
        val later = day.plusDays(3)
        val sleeps = listOf(
            SleepInterval(at(previous, 20), at(previous, 23)),
            SleepInterval(at(day, 1), at(day, 3)),
            SleepInterval(at(later, 8), at(later, 9)),
        )
        val now = at(later, 10)
        val chosen = dayRhythm(sleeps, day, now, zone)
        assertEquals(RhythmSegment(RhythmKind.AWAKE, at(day, 0), at(day, 1)), chosen.segments.first())
        assertEquals(60 * MINUTE_MS, chosen.duration(RhythmKind.AWAKE))
        assertEquals(60 * MINUTE_MS, dayRhythm(sleeps, previous, now, zone).duration(RhythmKind.AWAKE))
        assertTrue(dayRhythm(sleeps, day.plusDays(1), now, zone).segments.isEmpty())
    }

    @Test fun liveSleepClosesAwakeTimeAndDoesNotDoubleCountOverlappingRecords() {
        val saved = listOf(SleepInterval(at(day, 8), at(day, 9)))
        val now = at(day, 12)
        val live = dayRhythm(saved, day, now, zone, activeSleepStart = at(day, 11))
        assertEquals(120 * MINUTE_MS, live.duration(RhythmKind.AWAKE))
        assertEquals(RhythmSegment(RhythmKind.SLEEP, at(day, 11), now, true), live.segments.last())

        val overlap = dayRhythm(saved, day, now, zone, activeSleepStart = at(day, 8, 30))
        assertEquals(listOf(RhythmSegment(RhythmKind.SLEEP, at(day, 8), now, true)), overlap.segments)
    }

    @Test fun scaleUsesActualLocalDayLengthDuringClockChanges() {
        val berlin = ZoneId.of("Europe/Berlin")
        val spring = LocalDate.of(2026, 3, 29)
        val from = at(spring, 1, useZone = berlin)
        val end = at(spring, 4, useZone = berlin)
        val scale = dayRhythm(listOf(SleepInterval(from, end)), spring, at(spring.plusDays(1), 8, useZone = berlin), berlin)
        assertEquals(23 * 60 * MINUTE_MS, scale.end - scale.start)
        assertEquals(120 * MINUTE_MS, scale.duration(RhythmKind.SLEEP))
        assertEquals(11f / 23f, scale.position(at(spring, 12, useZone = berlin)), 0.0001f)
    }

    private fun at(day: LocalDate, hour: Int, minute: Int = 0, useZone: ZoneId = zone): Long =
        day.atTime(hour, minute).atZone(useZone).toInstant().toEpochMilli()
}
