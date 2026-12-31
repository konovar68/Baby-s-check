package ru.babycheck

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class WalkTest {
    private val zone = ZoneOffset.ofHours(3)
    private val day = LocalDate.of(2026, 9, 10)
    private val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(minute: Int) = midnight + minute * MINUTE_MS
    private fun entry(kind: String, start: Int, end: Int) = Event(kind = kind, start = at(start), end = at(end))

    @Test fun eitherTimerCanStartFirstSurviveRelaunchAndFinishInEitherOrder() = runBlocking {
        for (startWalkFirst in listOf(true, false)) for (endWalkFirst in listOf(true, false)) {
            val prefs = mutableMapOf<String, DiaryTimer?>()
            val records = mutableListOf<Event>()
            var now = at(600)
            fun load() = TimerSessions(prefs::get, { key, timer -> prefs[key] = timer }, { records.add(it) }, { now })
            val first = load()
            first.start(if (startWalkFirst) WALK else SLEEP, LEFT)
            now = at(620)
            first.start(if (startWalkFirst) SLEEP else WALK, LEFT)
            val walk = checkNotNull(first.walk.value)
            val sleep = checkNotNull(first.timer.value)
            assertNotEquals(walk.id, sleep.id)
            assertEquals(SLEEP, sleep.kind)
            val restored = load()
            restored.start(WALK, "")
            restored.start(BREASTFEEDING, RIGHT)
            assertEquals(sleep, restored.timer.value)
            assertEquals(walk, restored.walk.value)
            now = at(660)
            val live = walkDay(records, day, zone, now, walk, sleep)
            assertEquals(40 * MINUTE_MS, live.asleep)
            val firstId = if (endWalkFirst) walk.id else sleep.id
            restored.finish(firstId)
            restored.finish(firstId)
            assertEquals(1, records.size)
            val next = load()
            assertEquals(if (endWalkFirst) null else walk, next.walk.value)
            assertEquals(if (endWalkFirst) sleep else null, next.timer.value)
            assertEquals(live, walkDay(records, day, zone, now, next.walk.value, next.timer.value))
            now = at(690)
            next.finish(if (endWalkFirst) sleep.id else walk.id)
            assertEquals(2, records.size)
            assertNull(load().walk.value)
            assertNull(load().timer.value)
            assertEquals(40 * MINUTE_MS, walkDay(records, day, zone).asleep)
            assertEquals(setOf(WALK, SLEEP), records.map { it.kind }.toSet())
        }
    }

    @Test fun failedSaveKeepsBothSessionsAndOldIdCannotStopANewWalk() = runBlocking {
        val prefs = mutableMapOf<String, DiaryTimer?>()
        var fail = true
        val records = mutableListOf<Event>()
        val sessions = TimerSessions(prefs::get, { key, timer -> prefs[key] = timer }, {
            if (fail) error("save failed")
            records.add(it)
        })
        sessions.start(WALK, "")
        sessions.start(BREASTFEEDING, RIGHT)
        val walk = checkNotNull(sessions.walk.value)
        val feeding = checkNotNull(sessions.timer.value)
        assertTrue(runCatching { sessions.finish(walk.id) }.isFailure)
        assertEquals(walk, sessions.walk.value)
        assertEquals(feeding, sessions.timer.value)
        fail = false
        sessions.finish(walk.id)
        sessions.start(WALK, "")
        sessions.finish(walk.id)
        sessions.finish(feeding.id)
        assertNotNull(sessions.walk.value)
        assertEquals(RIGHT, records.last().detail)
        assertEquals(2, records.size)
    }

    @Test fun overlappingAndCrossMidnightIntervalsAreNotCountedTwice() {
        val records = listOf(entry(WALK, -15, 60), entry(WALK, 30, 90), entry(WALK, 120, 140),
            entry(SLEEP, -10, 10), entry(SLEEP, 0, 20), entry(SLEEP, 80, 130), entry(SLEEP, 170, 190))
        assertEquals(WalkDay(15 * MINUTE_MS, 10 * MINUTE_MS), walkDay(records, day.minusDays(1), zone))
        assertEquals(WalkDay(110 * MINUTE_MS, 40 * MINUTE_MS), walkDay(records, day, zone))
        assertEquals(WalkDay(0, 0), walkDay(records, day.plusDays(1), zone))
        assertEquals(90 * MINUTE_MS, sleepDay(records, day, zone).totalMs)
    }

    @Test fun elapsedTimeUsesActualLengthOfLocalDayAndIgnoresFeeding() {
        val berlin = ZoneId.of("Europe/Berlin")
        val dst = LocalDate.of(2026, 3, 29)
        val from = dst.atStartOfDay(berlin).toInstant().toEpochMilli()
        val end = dst.plusDays(1).atStartOfDay(berlin).toInstant().toEpochMilli()
        val walk = DiaryTimer("walk", WALK, from, "")
        val breast = DiaryTimer("breast", BREASTFEEDING, from, RIGHT)
        assertEquals(WalkDay(23 * 60 * MINUTE_MS, 0), walkDay(emptyList(), dst, berlin, end, walk, breast))
        assertEquals("01:02:03", durationClock(3723000))
        assertEquals("00:00:00", durationClock(-100))
    }

    @Test fun exportPreservesWalkTimesAndRejectsMissingEnd() {
        val walk = entry(WALK, 630, 720).copy(note = "В парке")
        val records = listOf(walk, entry(SLEEP, 655, 695))
        val saved = TransferJson.decode(TransferJson.encode(records, Profile()))
        assertEquals(records, saved.events)
        assertEquals(WalkDay(90 * MINUTE_MS, 40 * MINUTE_MS), walkDay(saved.events, day, zone))
        assertTrue(TransferCsv.encode(records, Profile(), zone).contains("Прогулка"))
        assertThrows(IllegalArgumentException::class.java) {
            TransferJson.decode(TransferJson.encode(listOf(walk.copy(end = null)), Profile()))
        }
    }
}
