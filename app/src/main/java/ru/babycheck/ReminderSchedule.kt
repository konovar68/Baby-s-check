package ru.babycheck

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

internal enum class ReminderKind(val title: String, val defaultTime: LocalTime) {
    FEEDING("Кормление", LocalTime.of(9, 0)),
    SLEEP("Сон", LocalTime.of(20, 0)),
}

internal data class DailyReminder(val enabled: Boolean, val time: LocalTime)

internal data class QuietHours(
    val enabled: Boolean = false,
    val start: LocalTime = LocalTime.of(22, 0),
    val end: LocalTime = LocalTime.of(7, 0),
) {
    fun endOfQuietPeriod(at: Instant, zone: ZoneId): Instant? {
        if (!enabled || start == end) return null
        val day = at.atZone(zone).toLocalDate()
        for (startDay in listOf(day, day.minusDays(1))) {
            val from = startDay.atTime(start).atZone(zone).toInstant()
            val endDay = if (end < start) startDay.plusDays(1) else startDay
            val until = endDay.atTime(end).atZone(zone).withLaterOffsetAtOverlap().toInstant()
            if (at >= from && at < until) return until
        }
        return null
    }
}

internal fun nextDailyReminder(time: LocalTime, after: Instant, zone: ZoneId): Instant {
    val day = after.atZone(zone).toLocalDate()
    val today = day.atTime(time).atZone(zone).toInstant()
    return if (today > after) today else day.plusDays(1).atTime(time).atZone(zone).toInstant()
}

internal fun reminderWakeTime(
    daily: Instant?,
    snoozed: Instant?,
    now: Instant,
    zone: ZoneId,
    quiet: QuietHours,
): Instant? {
    val first = listOfNotNull(daily, snoozed).minOrNull() ?: return null
    val earliest = maxOf(first, now)
    return quiet.endOfQuietPeriod(earliest, zone) ?: earliest
}
