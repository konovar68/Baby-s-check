package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class Meal(val title: String) {
    BREAKFAST("Завтрак"), SNACK("Перекус"), LUNCH("Обед"), SECOND_SNACK("Второй перекус"), DINNER("Ужин")
}

enum class Appetite(val title: String) {
    WELL("С аппетитом"), SOME("Немного"), REFUSED("Отказ")
}

enum class Milk(val title: String) {
    BREAST("ГВ"), FORMULA("Смесь"), BOTH("ГВ и смесь"), NONE("Без молока"), UNKNOWN("Не помню")
}

internal val Event.refused get() = kind == SOLIDS && foodObservation?.appetite == Appetite.REFUSED
internal val FoodObservation.mealSummary get() =
    listOfNotNull(meal?.title, appetite?.title, milk?.let { "После сна · ${it.title}" }).joinToString(" · ")

internal data class MealContext(val wake: Long?, val milk: Milk?, val lastMilk: Long?) {
    fun minutes(at: Long) = wake?.let { ((at - it) / MINUTE_MS).toInt() }
}

// Recompute automatic context when a parent adds an earlier sleep or feed retrospectively.
internal class MealHistory(
    events: List<Event>, private val zone: ZoneId, private val bounds: (LocalDate) -> DayBounds,
) {
    private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    private val byDay = events.filter { it.kind in feedingKinds || it.kind == SLEEP }
        .groupBy { day(it.end ?: it.start) }

    fun context(at: Long, overrideMilk: Milk? = null, excludeId: String? = null): MealContext {
        val date = day(at)
        val limits = bounds(date)
        val elapsed = byDay[date].orEmpty().filter { it.id != excludeId && (it.end ?: it.start) <= at }
        val rise = limits.rise?.takeIf { it <= at && day(it) == date }
        val wake = listOfNotNull(rise, elapsed.filter { it.kind == SLEEP }.mapNotNull { it.end }.maxOrNull()).maxOrNull()
        if (wake == null || (limits.bed != null && limits.bed in wake..at)) return MealContext(null, overrideMilk, null)
        val feeds = elapsed.filter { it.start >= wake && (it.kind == BREASTFEEDING || it.kind == FORMULA) }
        val breast = feeds.any { it.kind == BREASTFEEDING }
        val formula = feeds.any { it.kind == FORMULA }
        val recorded = when {
            breast && formula -> Milk.BOTH
            breast -> Milk.BREAST
            formula -> Milk.FORMULA
            else -> null // A missing log is not evidence that no milk was offered.
        }
        val latest = feeds.maxOfOrNull { it.end ?: it.start }?.takeIf { overrideMilk == null || overrideMilk == recorded }
        return MealContext(wake, overrideMilk ?: recorded, latest)
    }

    fun attempts(meal: Meal, now: Long, excludeId: String? = null): List<MealAttempt> {
        val today = day(now)
        return (0L..20L).flatMap { offset ->
            val date = today.minusDays(offset)
            byDay[date].orEmpty().mapNotNull { event ->
                val observation = event.foodObservation
                if (event.kind != SOLIDS || event.start > now || event.id == excludeId || observation?.meal != meal ||
                    observation.appetite == null) return@mapNotNull null
                val info = context(event.start, observation.milk)
                MealAttempt(event, date, observation.appetite, info)
            }
        }.sortedByDescending { it.event.start }
    }
}

internal data class MealAttempt(val event: Event, val date: LocalDate, val appetite: Appetite, val context: MealContext)

internal data class MealWindow(val hour: Int, val milk: Milk?, val attempts: List<MealAttempt>) {
    val days = attempts.map { it.date }.distinct().size
    val well = attempts.count { it.appetite == Appetite.WELL }
    val refused = attempts.count { it.appetite == Appetite.REFUSED }
    val some = attempts.size - well - refused
    val label = "${hour * 60}–${hour * 60 + 59} мин после сна"
    val totals = "С аппетитом · $well   Немного · $some   Отказ · $refused"
    // A series of retries on the same day should not create a recommendation.
    private val daily = attempts.groupBy { it.date }.values
    fun frequent(result: Appetite) = days >= 3 &&
        daily.count { entries -> entries.count { it.appetite == result } * 2 > entries.size } * 3 >= days * 2
}

internal fun mealWindows(attempts: List<MealAttempt>) = attempts.filter { it.context.wake != null }
    .groupBy { (checkNotNull(it.context.minutes(it.event.start)) / 60) to it.context.milk }
    .map { (key, values) -> MealWindow(key.first, key.second, values) }
    .sortedBy { it.hour }

private fun List<MealWindow>.successful(milk: Milk?) =
    filter { it.milk == milk && it.frequent(Appetite.WELL) }.maxByOrNull { it.days }

internal fun typicalMealTime(windows: List<MealWindow>, context: MealContext): Long? {
    val wake = context.wake ?: return null
    val successful = windows.successful(context.milk) ?: return null
    val offsets = successful.attempts.filter { it.appetite == Appetite.WELL }
        .map { it.event.start - checkNotNull(it.context.wake) }.sorted()
    return wake + (offsets[offsets.size / 2] + offsets[(offsets.size - 1) / 2]) / 2
}

internal fun mealHint(windows: List<MealWindow>, context: MealContext, now: Long): String? {
    val hour = context.minutes(now)?.div(60) ?: return null
    val matching = windows.filter { it.milk == context.milk }
    val current = matching.firstOrNull { it.hour == hour }
    val successful = windows.successful(context.milk)
    val caution = if (current?.frequent(Appetite.REFUSED) == true)
        "В этот период часто были отказы (${current.refused} из ${current.attempts.size} попыток)." else null
    val positive = successful?.let {
        "Через ${it.label} с аппетитом ели ${it.well} раз из ${it.attempts.size} за ${it.days} дн."
    }
    return listOfNotNull(caution, positive).joinToString(" ").ifBlank { null }
}
