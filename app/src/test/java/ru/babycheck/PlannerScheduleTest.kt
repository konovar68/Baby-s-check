package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class PlannerScheduleTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val now = Instant.parse("2026-12-10T09:00:00Z")
    private val visit = CareItem("visit", CARE_APPOINTMENT, "Врач", "2026-12-10", "13:00", remindBeforeMinutes = 30)

    @Test fun nearestPlanSkipsFinishedAndPastAppointmentsAndIncludesUntimedPlans() {
        val past = visit.copy(id = "past", time = "11:00")
        val done = visit.copy(id = "done", time = "12:20", done = true)
        val noTime = visit.copy(id = "untimed", time = "", remindBeforeMinutes = null)
        val later = visit.copy(id = "later", day = "2026-12-11", time = "09:00")

        assertEquals(visit, nextPlannerItem(listOf(later, done, past, noTime, visit), now, zone))
        assertEquals(noTime, nextPlannerItem(listOf(later, done, past, noTime), now, zone))
    }

    @Test fun reminderTimeUpdatesWhenPlanMovesAndExpiresAtAppointment() {
        val original = plannerReminders(listOf(visit), now, zone).single()
        val moved = plannerReminders(listOf(visit.copy(time = "14:00")), now, zone).single()
        val untimed = visit.copy(id = "untimed", time = "", remindBeforeMinutes = null)

        assertEquals(Instant.parse("2026-12-10T09:30:00Z"), original.due)
        assertNotEquals(original.key, moved.key)
        assertEquals(Instant.parse("2026-12-10T10:30:00Z"), moved.due)
        assertTrue(plannerReminders(listOf(untimed, visit.copy(done = true)), now, zone).isEmpty())
        assertTrue(plannerReminders(listOf(visit), original.start, zone).isEmpty())
    }

    @Test fun quietHoursDelayTheReminderOnlyWhileThereIsStillTime() {
        val reminder = plannerReminders(listOf(visit), now, zone).single()
        val untilBeforeStart = QuietHours(true, LocalTime.of(12, 0), LocalTime.of(12, 45))
        val untilAfterStart = QuietHours(true, LocalTime.of(12, 0), LocalTime.of(13, 30))

        assertEquals(Instant.parse("2026-12-10T09:45:00Z"), plannerAlarmTime(reminder, now, zone, untilBeforeStart))
        assertNull(plannerAlarmTime(reminder, now, zone, untilAfterStart))
        assertEquals(reminder.due.plusSeconds(60), plannerAlarmTime(reminder, reminder.due.plusSeconds(60), zone, QuietHours()))
    }
}
