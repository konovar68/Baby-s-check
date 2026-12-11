package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class TodayTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private fun moment(value: String) = Instant.parse("2026-12-${value}:00+03:00").toEpochMilli()

    @Test fun recentFeedingAndLastBreastCanComeFromDifferentDays() {
        val breast = Event("breast", BREASTFEEDING, moment("05T23:40"), moment("05T23:55"), LEFT)
        val formula = Event("formula", FORMULA, moment("06T00:50"), value = 60.0)
        val futureFeed = Event("future", SOLIDS, moment("06T08:00"), detail = "Кабачок")
        val diaper = Event("diaper", DIAPER, moment("06T00:20"))
        val summary = todaySummary(listOf(futureFeed, formula, breast, diaper), moment("06T01:00"), zone)

        assertEquals(LocalDate.of(2026, 12, 6), summary.day)
        assertEquals(formula, summary.lastFeeding)
        assertEquals(breast, summary.lastBreastfeeding)
        assertEquals(1, summary.feedingCount)
        assertEquals(1, summary.diaperCount)
    }

    @Test fun sleepIncludesOnlyCompletedIntervalsClippedAtLocalMidnight() {
        val overnight = Event("overnight", SLEEP, moment("05T23:00"), moment("06T00:40"))
        val overlapping = Event("overlapping", SLEEP, moment("06T00:30"), moment("06T00:50"))
        val notCompleted = Event("not-completed", SLEEP, moment("06T00:55"), moment("06T01:30"))
        val summary = todaySummary(listOf(overnight, overlapping, notCompleted), moment("06T01:00"), zone)

        assertEquals(50 * 60_000L, summary.sleepMs)
        assertNull(summary.lastFeeding)
    }

    @Test fun latestSleepIsSelectedByCompletionAcrossDays() {
        val latestToEnd = Event("last", SLEEP, moment("04T22:00"), moment("05T02:00"))
        val latestToStart = Event("shorter", SLEEP, moment("05T00:00"), moment("05T01:00"))
        val missingEnd = Event("missing-end", SLEEP, moment("06T00:10"))
        val futureEnd = Event("future", SLEEP, moment("06T00:20"), moment("06T08:00"))
        val invalid = Event("invalid", SLEEP, moment("06T00:50"), moment("06T00:30"))
        val summary = todaySummary(
            listOf(futureEnd, latestToStart, missingEnd, latestToEnd, invalid),
            moment("06T01:00"), zone,
        )

        assertEquals(latestToEnd, summary.lastSleep)
        assertEquals(0L, summary.sleepMs)
    }
}
