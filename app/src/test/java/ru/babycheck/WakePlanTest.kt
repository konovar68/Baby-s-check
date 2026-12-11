package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

class WakePlanTest {
    @Test fun pastGapsDrivePredictionAndActiveSleepSuppressesIt() {
        fun sleep(start: Long, end: Long) = Event(kind = SLEEP, start = start * MINUTE_MS, end = end * MINUTE_MS)
        val sleeps = listOf(sleep(0, 60), sleep(120, 150), sleep(225, 260), sleep(350, 480), sleep(370, 390))
        val now = 485 * MINUTE_MS
        val prediction = predictWake(sleeps, now, false, WakeSettings())

        assertEquals(75, prediction.learnedMinutes)
        assertEquals(480 * MINUTE_MS, prediction.wake)
        assertEquals(555 * MINUTE_MS, prediction.target)
        assertNull(predictWake(sleeps, now, true, WakeSettings()).target)
        assertEquals(600 * MINUTE_MS, predictWake(sleeps, now, false, WakeSettings(intervalMinutes = 120)).target)
    }

    @Test fun wakeAlarmSkipsExpiredTargetAndQuietHoursPastTarget() {
        val now = Instant.parse("2026-12-10T07:00:00Z").toEpochMilli()
        val prediction = WakePrediction(now - MINUTE_MS, now + 30 * MINUTE_MS, null)
        val quiet = QuietHours(true, LocalTime.of(22, 0), LocalTime.of(8, 0))

        assertEquals(now + 15 * MINUTE_MS, wakeAlarmTime(prediction, now, ZoneOffset.UTC, QuietHours()))
        assertNull(wakeAlarmTime(prediction, now, ZoneOffset.UTC, quiet))
        assertNull(wakeAlarmTime(prediction, now + 30 * MINUTE_MS, ZoneOffset.UTC, QuietHours()))
    }
}
