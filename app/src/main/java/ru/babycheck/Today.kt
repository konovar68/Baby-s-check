package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class TodaySummary(
    val day: LocalDate,
    val sleepMs: Long,
    val feedingCount: Int,
    val diaperCount: Int,
    val lastFeeding: Event?,
    val lastBreastfeeding: Event?,
    val lastSleep: Event?,
)

internal fun todaySummary(events: List<Event>, now: Long, zone: ZoneId = ZoneId.systemDefault()): TodaySummary {
    val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val startOfDay = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val completed = events.asSequence().filter { (it.end ?: it.start) <= now }
    val feedings = completed.filter { it.kind in feedingKinds && !it.refused }.toList()
    val sleeps = completed.filter { it.kind == SLEEP && it.end != null && it.end >= it.start }.toList()
    val latestFirst = compareBy(Event::start, Event::updated)
    return TodaySummary(
        day = day,
        sleepMs = sleepDay(sleeps, day, zone).totalMs,
        feedingCount = feedings.count { it.start >= startOfDay },
        diaperCount = completed.count { it.kind == DIAPER && it.start >= startOfDay },
        lastFeeding = feedings.maxWithOrNull(latestFirst),
        lastBreastfeeding = feedings.asSequence().filter { it.kind == BREASTFEEDING }.maxWithOrNull(latestFirst),
        lastSleep = sleeps.maxWithOrNull(compareBy(Event::end, Event::start, Event::updated)),
    )
}
