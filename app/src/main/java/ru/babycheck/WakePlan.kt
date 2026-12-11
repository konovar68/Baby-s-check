package ru.babycheck

import java.time.Instant
import java.time.ZoneId

internal const val MINUTE_MS = 60_000L
private const val LEAD_MINUTES = 15L
internal val wakeLookbackMs = 14 * 24 * 60 * MINUTE_MS

internal data class WakeSettings(val notify: Boolean = false, val intervalMinutes: Int? = null)
internal data class WakePrediction(val wake: Long?, val target: Long?, val learnedMinutes: Int?)

internal fun recordedWakeIntervals(events: List<Event>, now: Long, since: Long = Long.MIN_VALUE): List<SleepInterval> {
    val sleeps = sleepIntervals(events.filter { it.end != null && it.end <= now }, since, now)
    return sleeps.zipWithNext { previous, next -> SleepInterval(previous.end, next.start) }
        .filter { it.end > it.start }
}

internal fun predictWake(events: List<Event>, now: Long, sleeping: Boolean, settings: WakeSettings): WakePrediction {
    val since = now - wakeLookbackMs
    val recentGaps = recordedWakeIntervals(events, now, since)
        .map { (it.end - it.start) / MINUTE_MS }.filter { it in 15..480 }.sorted()
    val middle = recentGaps.size / 2
    val estimated = if (recentGaps.size < 3) null
    else ((recentGaps[middle] + recentGaps[(recentGaps.size - 1) / 2]) / 2).toInt()
    val latest = events.asSequence().filter { it.kind == SLEEP && it.end != null && it.end > it.start && it.end <= now }
        .maxOfOrNull { it.end!! }
    val awakeSince = latest.takeUnless { sleeping }
    val interval = settings.intervalMinutes ?: estimated
    val target = if (awakeSince == null || interval == null) null else awakeSince + interval * MINUTE_MS
    return WakePrediction(awakeSince, target, estimated)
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
