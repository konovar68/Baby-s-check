package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal enum class RhythmKind { SLEEP, AWAKE }

internal data class RhythmSegment(
    val kind: RhythmKind,
    val start: Long,
    val end: Long,
    val ongoing: Boolean = false,
) {
    val duration: Long get() = end - start
}

internal data class DayRhythm(
    val day: LocalDate,
    val start: Long,
    val end: Long,
    val segments: List<RhythmSegment>,
) {
    fun duration(kind: RhythmKind): Long = segments.sumOf { if (it.kind == kind) it.duration else 0L }
    fun position(moment: Long): Float =
        ((moment - start).toDouble() / (end - start).coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f)
}

internal fun dayRhythm(
    savedSleeps: List<SleepInterval>,
    day: LocalDate,
    now: Long,
    zone: ZoneId,
    activeSleepStart: Long? = null,
): DayRhythm {
    val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
    val until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val activeSleep = activeSleepStart?.takeIf { it < now }?.let { SleepInterval(it, now) }
    val sleeps = if (activeSleep == null) savedSleeps else mergeSleepIntervals(savedSleeps + activeSleep)
    fun date(at: Long) = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    val segments = buildList {
        fun addClipped(kind: RhythmKind, start: Long, end: Long, ongoing: Boolean = false) {
            val clippedStart = maxOf(start, from)
            val clippedEnd = minOf(end, until, now)
            if (clippedStart < clippedEnd) add(RhythmSegment(kind, clippedStart, clippedEnd, ongoing))
        }

        var previousEnd: Long? = null
        for (sleep in sleeps) {
            if (previousEnd != null && previousEnd < sleep.start &&
                ChronoUnit.DAYS.between(date(previousEnd), date(sleep.start)) <= 1
            ) {
                addClipped(RhythmKind.AWAKE, previousEnd, sleep.start)
            }
            if (sleep.start >= until) break
            val ongoing = activeSleep != null && sleep.end == now && sleep.start <= activeSleep.start
            addClipped(RhythmKind.SLEEP, sleep.start, sleep.end, ongoing)
            previousEnd = sleep.end
        }
        val lastWake = sleeps.lastOrNull()?.end
        if (activeSleepStart == null && lastWake != null && date(lastWake) == day && date(now) == day) {
            addClipped(RhythmKind.AWAKE, lastWake, now, ongoing = true)
        }
    }
    return DayRhythm(day, from, until, segments)
}
