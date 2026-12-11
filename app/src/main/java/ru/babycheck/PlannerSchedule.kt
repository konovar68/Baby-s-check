package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal val plannerLeadOptions = linkedMapOf(30 to "За 30 минут", 60 to "За час", 1440 to "За сутки")

internal fun nextPlannerItem(records: List<CareItem>, now: Instant, zone: ZoneId): CareItem? {
    val localNow = now.atZone(zone)
    val day = localNow.toLocalDate().toString()
    return records.asSequence().filter { item ->
        item.kind == CARE_APPOINTMENT && !item.done &&
            (item.day > day || (item.day == day && (item.time.isEmpty() || plannerStart(item, zone) >= now)))
    }.minWithOrNull(compareBy<CareItem>({ it.day }, { it.time.isEmpty() }, { it.time }, { it.id }))
}

internal data class PlannerReminder(val item: CareItem, val start: Instant, val due: Instant, val key: String)

internal fun plannerReminders(records: List<CareItem>, now: Instant, zone: ZoneId): List<PlannerReminder> =
    records.mapNotNull { item ->
        val lead = item.remindBeforeMinutes
        if (item.kind != CARE_APPOINTMENT || item.done || item.time.isEmpty() ||
            lead == null || lead !in plannerLeadOptions
        ) return@mapNotNull null
        val start = plannerStart(item, zone)
        if (start <= now) return@mapNotNull null
        val key = "${item.id.length}:${item.id}|${item.day}|${item.time}|$lead"
        PlannerReminder(item, start, start.minus(lead.toLong(), ChronoUnit.MINUTES), key)
    }

internal fun plannerAlarmTime(reminder: PlannerReminder, now: Instant, zone: ZoneId, quiet: QuietHours): Instant? {
    val earliest = maxOf(now, reminder.due)
    val adjusted = quiet.endOfQuietPeriod(earliest, zone) ?: earliest
    return adjusted.takeIf { it < reminder.start }
}

private fun plannerStart(item: CareItem, zone: ZoneId): Instant =
    LocalDate.parse(item.day).atTime(LocalTime.parse(item.time)).atZone(zone).toInstant()
