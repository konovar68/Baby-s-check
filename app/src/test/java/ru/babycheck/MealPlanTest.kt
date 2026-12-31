package ru.babycheck

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MealPlanTest {
    private val zone = ZoneOffset.ofHours(3)
    private val today = LocalDate.of(2026, 8, 24)
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        today.plusDays(day.toLong()).atTime(hour, minute).toInstant(zone).toEpochMilli()
    private fun sleep(day: Int) = Event(kind = SLEEP, start = at(day, 9), end = at(day, 11))
    private fun solid(day: Int, hour: Int = 12, outcome: Appetite = Appetite.REFUSED,
        milk: Milk? = null, meal: Meal = Meal.LUNCH) =
        Event(kind = SOLIDS, start = at(day, hour), detail = "Арахис",
            foodObservation = FoodObservation(meal = meal, appetite = outcome, milk = milk))
    private fun history(events: List<Event>) = MealHistory(events, zone) { DayBounds() }

    @Test fun refusalDoesNotCountAsFeedingOrAllergenTrialButCanBeFound() {
        val breast = Event(kind = BREASTFEEDING, start = at(0, 11), end = at(0, 11, 12), detail = LEFT)
        val refusal = solid(0)
        val events = listOf(refusal, breast)
        assertTrue(productObservations(events).isEmpty())
        val summary = todaySummary(events, at(0, 13), zone)
        assertEquals(1, summary.feedingCount)
        assertEquals(breast, summary.lastFeeding)
        assertEquals(listOf(breast), diaryReport(events, Profile(), ReportPeriod(today, today), zone).feedings)
        assertEquals(listOf(refusal), runBlocking { searchDiaryEvents(events, "обед отказ") })
        assertTrue(TransferCsv.encode(events, Profile(), zone).contains("Обед · Отказ"))
        val tasted = solid(-1, outcome = Appetite.SOME)
        assertEquals(listOf(tasted), productObservations(events + tasted).values.single().events)
    }

    @Test fun oldAndNewRecordsRoundTripInDatabaseAndBackupIncludingBlankRefusal() {
        val converter = FoodObservationConverters()
        assertEquals(FoodObservation(), converter.fromJson("""{"ingredients":[],"reaction":false,"portion":""}"""))
        val meal = solid(0, milk = Milk.BOTH).copy(detail = "")
        val food = meal.foodObservation
        assertEquals(food, converter.fromJson(converter.toJson(food)))
        val saved = TransferJson.encode(listOf(meal), Profile())
        assertEquals(meal, TransferJson.decode(saved).events.single())
        assertThrows(IllegalArgumentException::class.java) { TransferJson.decode(saved.replace("REFUSED", "WELL")) }
        assertThrows(IllegalArgumentException::class.java) { TransferJson.decode(saved.replace("LUNCH", "UNDEFINED")) }
    }

    @Test fun milkIsDetectedOnlySinceLastWakeAndCanBeOverridden() {
        val now = at(0, 12)
        val first = listOf(sleep(0), Event(kind = FORMULA, start = at(0, 8)),
            Event(kind = FORMULA, start = at(0, 13)))
        assertNull(history(first).context(now).milk)
        val breast = first + Event(kind = BREASTFEEDING, start = at(0, 11, 5), end = at(0, 11, 15))
        assertEquals(Milk.BREAST, history(breast).context(now).milk)
        val both = history(breast + Event(kind = FORMULA, start = at(0, 11, 30)))
        assertEquals(MealContext(at(0, 11), Milk.BOTH, at(0, 11, 30)), both.context(now))
        assertEquals(MealContext(at(0, 11), Milk.NONE, null), both.context(now, Milk.NONE))
        assertNull(history(listOf(sleep(-1))).context(now).wake)
        assertEquals(at(0, 11, 45), MealHistory(first, zone) { DayBounds(at(0, 11, 45)) }.context(now).wake)
    }

    @Test fun adviceRequiresDifferentDaysAndMatchesMealAndMilkContext() {
        val attempts = (-3..-1).flatMap { day ->
            listOf(sleep(day), solid(day), solid(day, 13, Appetite.WELL), solid(day, meal = Meal.SNACK),
                solid(day, outcome = Appetite.WELL, milk = Milk.BREAST))
        } + listOf(sleep(0), solid(-21), sleep(-21), solid(0, 18))
        val now = at(0, 12, 15)
        val history = history(attempts)
        val rows = history.attempts(Meal.LUNCH, now)
        assertEquals(9, rows.size)
        val windows = mealWindows(rows)
        val hint = checkNotNull(mealHint(windows, history.context(now), now))
        assertTrue(hint.contains("отказы"))
        assertTrue(hint.contains("120–179"))
        assertEquals(at(0, 13), typicalMealTime(windows, history.context(now)))
        assertNull(typicalMealTime(windows, history.context(now, Milk.NONE)))
        assertNull(mealHint(windows, history.context(now, Milk.NONE), now))
        assertFalse(checkNotNull(mealHint(windows, history.context(now, Milk.BREAST), now)).contains("отказы"))
        val repeated = List(6) { rows.first() }
        assertFalse(mealWindows(repeated).single().frequent(rows.first().appetite))
        assertNull(mealHint(mealWindows(rows.filter { it.date == today.minusDays(1) }), history.context(now), now))
    }

    @Test fun notificationsRespectLeadTimeMidnightSleepAndRecordedRefusal() {
        val now = Instant.ofEpochMilli(at(0, 9))
        val target = Instant.ofEpochMilli(at(0, 13))
        val reminder = DailyReminder(true, LocalTime.of(13, 0), early = true)
        val early = reminder.nextNotice(now, zone)
        assertEquals(target.minusSeconds(1800), early)
        assertEquals(target, reminder.copy(early = false).nextNotice(now, zone))
        assertEquals(Instant.ofEpochMilli(at(0, 23, 45)),
            reminder.copy(time = LocalTime.of(0, 15)).nextNotice(now, zone))
        assertTrue(shouldNotifyMeal(Meal.LUNCH, target, early, zone, false, listOf(solid(-1), solid(0, meal = Meal.SNACK))))
        assertFalse(shouldNotifyMeal(Meal.LUNCH, target, early, zone, false, listOf(solid(0))))
        assertFalse(shouldNotifyMeal(Meal.LUNCH, target, early, zone, true, emptyList()))
        assertFalse(shouldNotifyMeal(Meal.LUNCH, target, target.plusSeconds(1801), zone, false, emptyList()))
        val berlin = ZoneId.of("Europe/Berlin")
        val dst = reminder.copy(time = LocalTime.of(3, 10)).nextNotice(Instant.parse("2026-03-28T15:00:00Z"), berlin)
        assertEquals(Instant.parse("2026-03-29T00:40:00Z"), dst)
    }
}
