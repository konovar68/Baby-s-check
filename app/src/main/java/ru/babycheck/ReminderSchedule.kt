package ru.babycheck

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

internal enum class ReminderKind(val title: String, val defaultTime: LocalTime, val meal: Meal? = null) {
    FEEDING("Кормление", LocalTime.of(9, 0)),
    SLEEP("Сон", LocalTime.of(20, 0)),
    BREAKFAST(Meal.BREAKFAST.title, LocalTime.of(8, 0), Meal.BREAKFAST),
    SNACK(Meal.SNACK.title, LocalTime.of(10, 30), Meal.SNACK),
    LUNCH(Meal.LUNCH.title, LocalTime.of(13, 0), Meal.LUNCH),
    SECOND_SNACK(Meal.SECOND_SNACK.title, LocalTime.of(16, 0), Meal.SECOND_SNACK),
    DINNER(Meal.DINNER.title, LocalTime.of(18, 30), Meal.DINNER),
}

internal data class DailyReminder(val enabled: Boolean, val time: LocalTime, val early: Boolean = false) {
    val leadSeconds get() = if (early) 1800L else 0L
    fun nextNotice(after: Instant, zone: ZoneId): Instant =
        nextDailyReminder(time, after.plusSeconds(leadSeconds), zone).minusSeconds(leadSeconds)
}

internal fun shouldNotifyMeal(
    meal: Meal, target: Instant, now: Instant, zone: ZoneId, sleeping: Boolean, events: List<Event>,
): Boolean {
    if (sleeping || now > target.plusSeconds(1800)) return false
    val day = target.atZone(zone).toLocalDate()
    return events.none { it.kind == SOLIDS && it.foodObservation?.meal == meal && it.start <= now.toEpochMilli() &&
        Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == day }
}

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
