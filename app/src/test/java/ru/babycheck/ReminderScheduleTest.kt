package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class ReminderScheduleTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val quiet = QuietHours(enabled = true)

    @Test fun dailyReminderUsesLocalTimeAndRepeatsOnlyOncePerDay() {
        val now = Instant.parse("2026-12-08T05:30:00Z")
        val scheduled = Instant.parse("2026-12-08T06:00:00Z")
        val nine = LocalTime.of(9, 0)
        assertEquals(scheduled, nextDailyReminder(nine, now, zone))
        assertEquals(Instant.parse("2026-12-09T06:00:00Z"), nextDailyReminder(nine, scheduled, zone))
    }

    @Test fun quietHoursCrossMidnightAndEndAtTheSelectedTime() {
        val start = Instant.parse("2026-12-08T19:00:00Z")
        val end = Instant.parse("2026-12-09T04:00:00Z")
        assertNull(quiet.endOfQuietPeriod(start.minusSeconds(1), zone))
        assertEquals(end, quiet.endOfQuietPeriod(start, zone))
        assertEquals(end, quiet.endOfQuietPeriod(Instant.parse("2026-12-08T22:00:00Z"), zone))
        assertNull(quiet.endOfQuietPeriod(end, zone))
    }

    @Test fun delayedDeliveryAlsoWaitsUntilQuietHoursEnd() {
        val daily = Instant.parse("2026-12-08T18:55:00Z")
        val now = Instant.parse("2026-12-08T19:05:00Z")
        assertEquals(Instant.parse("2026-12-09T04:00:00Z"), reminderWakeTime(daily, null, now, zone, quiet))
    }

    @Test fun snoozeKeepsTheNextDailyReminderAndRespectsQuietHours() {
        val now = Instant.parse("2026-12-08T18:50:00Z")
        val snoozed = now.plusSeconds(15 * 60L)
        val daily = Instant.parse("2026-12-09T06:00:00Z")
        assertEquals(snoozed, reminderWakeTime(daily, snoozed, now, zone, quiet.copy(enabled = false)))
        assertEquals(Instant.parse("2026-12-09T04:00:00Z"), reminderWakeTime(daily, snoozed, now, zone, quiet))
        assertEquals(daily, reminderWakeTime(daily, null, now, zone, quiet))
        assertNull(reminderWakeTime(null, null, now, zone, quiet))
    }

    @Test fun daylightSavingChangesKeepDailyAndQuietHoursCoherent() {
        val berlin = ZoneId.of("Europe/Berlin")
        val halfPastTwo = LocalTime.of(2, 30)
        assertEquals(
            Instant.parse("2026-03-29T01:30:00Z"),
            nextDailyReminder(halfPastTwo, Instant.parse("2026-03-29T00:00:00Z"), berlin),
        )
        assertEquals(
            Instant.parse("2026-10-25T01:30:00Z"),
            quiet.copy(end = halfPastTwo).endOfQuietPeriod(Instant.parse("2026-10-25T01:15:00Z"), berlin),
        )
    }
}
