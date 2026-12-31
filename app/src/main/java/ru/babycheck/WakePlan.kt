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
    val bedtime: Long? = null,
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

    // The last real wake starts the clock, even without a recorded morning or after a late nap.
    val midnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val limits = bounds(today)
    val rise = limits.rise?.takeIf { it in midnight..now }
    val lastEnd = sleeps.lastOrNull()?.end
    val previous = bounds(today.minusDays(1))
    val recentRise = previous.rise?.takeIf { it < midnight && it >= now - 480 * MINUTE_MS }
    val wake = listOfNotNull(rise, recentRise, lastEnd?.takeIf {
        it >= midnight || it >= now - 480 * MINUTE_MS
    }).maxOrNull()
    val bed = limits.bed?.takeIf { it in midnight..now }
        ?: previous.bed?.takeIf { wake != null && wake < midnight && it < midnight }
    if (bed != null && (wake == null || wake <= bed)) return WakePrediction(null, null, null, bedtime = bed)
    if (wake == null) return WakePrediction(null, null, null)
    val current = daytime(today)
    val window = if (current.wake != null && !current.partial && current.bedtime == null) current.naps + 1 else null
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
            if (!past.partial && ordinal == window) same.add(minutes)
        }
    }
    // Preserve the initial estimate before a full day of sleep history is available.
    if (all.size < 3 && same.size < 2) {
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

internal fun sleepCountdown(target: Long, now: Long): String {
    val remaining = target - now
    return when {
        remaining > 0 -> "До сна · ${durationClock(remaining + 999)}"
        remaining > -1000 -> "Расчётное время сна наступило"
        else -> "После расчётного времени · ${durationClock(-remaining)}"
    }
}
