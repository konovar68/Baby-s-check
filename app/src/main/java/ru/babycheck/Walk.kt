package ru.babycheck

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

internal data class WalkDay(val outside: Long, val asleep: Long) {
    fun label() = "На улице · ${diaryDuration(outside)}" +
        if (asleep > 0) "  ·  Из них сон · ${diaryDuration(asleep)}" else ""
}

// Clip and merge each timeline separately before measuring their intersection.
internal fun walkDay(
    events: List<Event>, day: LocalDate, zone: ZoneId, now: Long = Long.MAX_VALUE,
    walk: DiaryTimer? = null, timer: DiaryTimer? = null,
): WalkDay {
    val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val until = minOf(day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), now)
    if (until <= from) return WalkDay(0, 0)
    fun intervals(kind: String, live: DiaryTimer?): List<SleepInterval> {
        val ranges = mutableListOf<SleepInterval>()
        fun add(start: Long, end: Long) {
            val left = maxOf(start, from)
            val right = minOf(end, until)
            if (left < right) ranges.add(SleepInterval(left, right))
        }
        for (event in events) if (event.kind == kind && event.end != null) add(event.start, event.end)
        if (live != null && live.kind == kind) add(live.start, until)
        return mergeSleepIntervals(ranges)
    }
    val walks = intervals(WALK, walk)
    if (walks.isEmpty()) return WalkDay(0, 0)
    val sleeps = intervals(SLEEP, timer)
    var i = 0
    var j = 0
    var asleep = 0L
    while (i < walks.size && j < sleeps.size) {
        val outing = walks[i]
        val sleep = sleeps[j]
        asleep += (minOf(outing.end, sleep.end) - maxOf(outing.start, sleep.start)).coerceAtLeast(0)
        if (outing.end <= sleep.end) i++ else j++
    }
    return WalkDay(walks.sumOf { it.end - it.start }, asleep)
}

internal fun durationClock(duration: Long): String {
    val seconds = duration.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}
