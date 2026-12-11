package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val stoolTime = DateTimeFormatter.ofPattern("HH:mm")
private val stoolTimestamp = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

internal fun stoolEntries(events: List<Event>): List<Event> = events
    .filter { it.kind == DIAPER && (it.detail == DIAPER_STOOL || it.detail == DIAPER_MIXED) }
    .sortedByDescending(Event::start)

internal fun stoolDays(events: List<Event>, zone: ZoneId): Map<LocalDate, List<Event>> =
    events.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }

internal fun lastStoolLabel(event: Event?, today: LocalDate, zone: ZoneId): String? {
    val dateTime = event?.let { Instant.ofEpochMilli(it.start).atZone(zone) } ?: return null
    val daysAgo = ChronoUnit.DAYS.between(dateTime.toLocalDate(), today)
    if (daysAgo == 0L) return "Сегодня, ${dateTime.format(stoolTime)}"

    val unit = when {
        daysAgo % 100 in 11..14 -> "дней"
        daysAgo % 10 == 1L -> "день"
        daysAgo % 10 in 2..4 -> "дня"
        else -> "дней"
    }
    return "$daysAgo $unit назад · ${dateTime.format(stoolTimestamp)}"
}

internal fun calendarWeeks(month: YearMonth): List<List<LocalDate?>> {
    val leadingDays = month.atDay(1).dayOfWeek.value - 1
    val daysInMonth = month.lengthOfMonth()
    val slots = leadingDays + daysInMonth
    return List((slots + 6) / 7 * 7) { index ->
        val dayOfMonth = index - leadingDays + 1
        if (dayOfMonth in 1..daysInMonth) month.atDay(dayOfMonth) else null
    }.chunked(7)
}
