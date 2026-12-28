package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val MINUTE_MS = 60_000L
private const val LEAD_MINUTES = 15L
private const val HISTORY_DAYS = 14

internal data class WakeSettings(val notify: Boolean = false, val intervalMinutes: Int? = null)
internal data class WakePrediction(
    val wake: Long?, val target: Long?, val learnedMinutes: Int?,
    val window: Int? = null, val sampleDays: Int = 0, val manual: Boolean = false,
)

internal data class DayBounds(val rise: Long? = null, val bed: Long? = null)

internal fun wakeHistoryStart(now: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(HISTORY_DAYS.toLong())
        .atStartOfDay(zone).toInstant().toEpochMilli()

private fun median(minutes: List<Long>): Int {
    val sorted = minutes.sorted()
    return ((sorted[sorted.size / 2] + sorted[(sorted.size - 1) / 2]) / 2).toInt()
}

internal fun predictWake(
    events: List<Event>, now: Long, sleeping: Boolean, settings: WakeSettings,
    zone: ZoneId = ZoneId.systemDefault(), bounds: (LocalDate) -> DayBounds = { DayBounds() },
): WakePrediction {
    if (sleeping) return WakePrediction(null, null, null)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val sleeps = sleepIntervals(events.filter { it.end != null && it.end <= now }, wakeHistoryStart(now, zone), now)
    fun daytime(day: LocalDate): Daytime {
        val limits = bounds(day)
        return dayRhythm(sleeps, day, now, zone).daytime(now, zone, limits.rise, limits.bed)
    }

    val current = daytime(today)
    if (current.bedtime != null) return WakePrediction(null, null, null)
    val wake = current.segments.lastOrNull { it.kind == RhythmKind.SLEEP }?.end ?: current.wake
        ?: sleeps.lastOrNull()?.end?.takeIf { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today }
        ?: return WakePrediction(null, null, null)
    val window = current.wake?.let { current.naps + 1 }
    val same = mutableListOf<Long>()
    val all = mutableListOf<Long>()
    for (offset in 1..HISTORY_DAYS) {
        val past = daytime(today.minusDays(offset.toLong()))
        var ordinal = 1
        for (segment in past.segments) {
            if (segment.kind == RhythmKind.SLEEP) {
                ordinal++
                continue
            }
            val minutes = segment.duration / MINUTE_MS
            if (minutes !in 15..480) continue
            all.add(minutes)
            if (ordinal == window) same.add(minutes)
        }
    }
    // Preserve the initial estimate before a full day of sleep history is available.
    if (all.isEmpty()) {
        val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        all.addAll(sleeps.zipWithNext { a, b -> if (a.end >= midnight) (b.start - a.end) / MINUTE_MS else 0L }
            .filter { it in 15..480 })
    }
    val learned = when {
        same.size >= 2 -> median(same)
        all.size >= 3 -> median(all)
        else -> null
    }
    val interval = settings.intervalMinutes ?: learned
    return WakePrediction(wake, interval?.let { wake + it * MINUTE_MS }, learned, window,
        if (same.size >= 2) same.size else 0, settings.intervalMinutes != null)
}

internal fun wakeAlarmTime(
    prediction: WakePrediction,
    now: Long,
    zone: ZoneId,
    quiet: QuietHours,
): Long? {
    val target = prediction.target ?: return null
    if (target <= now) return null
    val first = Instant.ofEpochMilli(maxOf(now, target - LEAD_MINUTES * MINUTE_MS))
    val adjusted = quiet.endOfQuietPeriod(first, zone) ?: first
    return adjusted.toEpochMilli().takeIf { it < target }
}
