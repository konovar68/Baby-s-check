package ru.babycheck

import java.time.Instant
import java.time.ZoneId

internal data class Daytime(
    val wake: Long?,
    val bedtime: Long?,
    val segments: List<RhythmSegment>,
    val partial: Boolean = false,
) {
    val sleepMs = segments.filter { it.kind == RhythmKind.SLEEP }.sumOf { it.duration }
    val awakeMs = segments.filter { it.kind == RhythmKind.AWAKE }.sumOf { it.duration }
    val naps = segments.count { it.kind == RhythmKind.SLEEP }
}

// Boundaries are display settings for one date. Saved sleeps and the 24-hour timeline never change.
internal fun DayRhythm.daytime(
    now: Long, zone: ZoneId, wakeOverride: Long? = null, bedtimeOverride: Long? = null,
): Daytime {
    fun hour(at: Long) = Instant.ofEpochMilli(at).atZone(zone).hour
    val sleeps = segments.filter { it.kind == RhythmKind.SLEEP }
    val completed = sleeps.filter { !it.ongoing && it.end < end && it.end <= now }
    val morning = wakeOverride?.takeIf { it in start until end && it <= now }
        ?: completed.firstOrNull { hour(it.end) in 5..11 }?.end
    // An afternoon nap still gives a reliable wake time, but no ordinal for that day.
    val wake = morning ?: completed.firstOrNull { hour(it.end) >= 12 }?.end
        ?: completed.firstOrNull()?.end ?: return Daytime(null, null, emptyList())
    val night = bedtimeOverride?.takeIf { it > wake && it <= minOf(now, end) }
        ?: sleeps.firstOrNull { it.start >= wake && (it.end == end ||
            (hour(it.start) >= 19 && (it.ongoing || now >= end))) }?.start

    // Without a recorded bedtime, never extend an old day's last wake to midnight.
    val live = now in start until end && night == null
    val until = night ?: if (live) now else maxOf(wake, sleeps.lastOrNull()?.end ?: wake)
    val intervals = buildList {
        var cursor = wake
        for (sleep in sleeps) {
            if (sleep.end <= cursor) continue
            if (sleep.start >= until) break
            if (cursor < sleep.start) add(RhythmSegment(RhythmKind.AWAKE, cursor, sleep.start))
            val from = maxOf(cursor, sleep.start)
            val to = minOf(until, sleep.end)
            if (to > from) add(RhythmSegment(RhythmKind.SLEEP, from, to, live && sleep.ongoing))
            cursor = to
        }
        if (cursor < until) add(RhythmSegment(RhythmKind.AWAKE, cursor, until, ongoing = live))
    }
    return Daytime(wake, night, intervals, partial = morning == null)
}
