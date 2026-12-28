package ru.babycheck

import java.io.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class ReportPeriod(val first: LocalDate, val last: LocalDate) : Serializable {
    init { require(first <= last) }
}

internal data class DiaryReport(
    val period: ReportPeriod,
    val profile: Profile,
    val zone: ZoneId,
    val sleep: List<SleepDay>,
    val feedings: List<Event>,
    val heights: List<Event>,
    val weights: List<Event>,
)

internal fun diaryReport(
    events: List<Event>,
    profile: Profile,
    period: ReportPeriod,
    zone: ZoneId = ZoneId.systemDefault(),
): DiaryReport {
    val from = period.first.atStartOfDay(zone).toInstant().toEpochMilli()
    val until = period.last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val inPeriod = events.asSequence().filter { it.start >= from && it.start < until }
        .sortedWith(compareBy(Event::start, Event::id)).toList()
    val dailySleep = linkedMapOf<LocalDate, MutableList<SleepInterval>>()
    // Merge before splitting to keep the report and the diary's daily totals consistent.
    for (interval in sleepIntervals(events, from, until)) {
        var start = interval.start
        while (start < interval.end) {
            val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
            val midnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val end = minOf(interval.end, midnight)
            dailySleep.getOrPut(date) { mutableListOf() }.add(SleepInterval(start, end))
            start = end
        }
    }
    return DiaryReport(
        period, profile, zone,
        sleep = dailySleep.map { (day, intervals) -> SleepDay(day, intervals) },
        feedings = inPeriod.filter { it.kind in feedingKinds && !it.refused },
        heights = inPeriod.filter { it.kind == "Рост" && it.value != null },
        weights = inPeriod.filter { it.kind == "Вес" && it.value != null },
    )
}
