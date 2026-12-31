package ru.babycheck

import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class DevelopmentTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val zone = ZoneOffset.ofHours(3)
    private fun at(offset: Int, hour: Int, minute: Int = 0) =
        today.plusDays(offset.toLong()).atTime(hour, minute).toInstant(zone).toEpochMilli()

    private fun history() = buildList {
        for (day in -3..0) {
            add(Event(kind = SLEEP, start = at(day - 1, 20), end = at(day, 6)))
            add(Event(kind = SLEEP, start = at(day, 8), end = at(day, 9)))
            add(Event(kind = SLEEP, start = at(day, 11), end = at(day, 12)))
            if (day < 0) {
                val thirdWake = listOf(180, 195, 240)[day + 3]
                add(Event(kind = SLEEP, start = at(day, 12) + thirdWake * MINUTE_MS, end = at(day, 16, 30)))
            }
        }
    }

    @Test fun thirdWindowUsesPreviousThirdWindowsAndNotMorningOrLaterWindows() {
        val records = history()
        val first = predictWake(records, at(0, 6), false, WakeSettings(), zone)
        assertEquals(1, first.window)
        assertEquals(120, first.learnedMinutes)
        val third = predictWake(records, at(0, 12, 10), false, WakeSettings(), zone)
        assertEquals(3, third.window)
        assertEquals(3, third.sampleDays)
        assertEquals(195, third.learnedMinutes)
        assertEquals(at(0, 15, 15), third.target)
        val manual = predictWake(records, at(0, 12, 10), false, WakeSettings(intervalMinutes = 140), zone)
        assertTrue(manual.manual)
        assertEquals(at(0, 14, 20), manual.target)
        assertNull(predictWake(records, at(0, 12, 10), true, WakeSettings(), zone).target)
    }

    @Test fun priorDayCorrectionsAndMinimumSampleAreRespected() {
        val prediction = predictWake(history(), at(0, 12, 10), false, WakeSettings(), zone) {
            if (it == today.minusDays(1)) DayBounds(rise = at(-1, 9), bed = at(-1, 16, 30)) else DayBounds()
        }
        assertEquals(2, prediction.sampleDays)
        assertEquals(187, prediction.learnedMinutes)
        val limited = history().filter { it.start >= at(-2, 20) }
        val fallback = predictWake(limited, at(0, 12, 10), false, WakeSettings(), zone)
        assertEquals(0, fallback.sampleDays)
        assertEquals(165, fallback.learnedMinutes)
        val bed = predictWake(history(), at(0, 19), false, WakeSettings(), zone) {
            if (it == today) DayBounds(bed = at(0, 18)) else DayBounds()
        }
        assertNull(bed.target)
    }

    @Test fun skillsAndSizesArePreservedInBothBackupFormats() {
        val avatar = Base64.getEncoder().encodeToString(byteArrayOf(-1, -40, -1, -39))
        val profile = Profile("Лена", "2026-01-01", "girl", avatar)
        val milestone = milestones.first()
        val items = listOf(
            CareItem(milestone.id, CARE_SKILL, milestone.title, "2026-03-01", note = "В гостях", done = true),
            CareItem("size-1", CARE_SIZE, SizeKind.FOOT.name, "2026-04-04", note = "10,2", done = true),
        )
        val expected = Transfer(emptyList(), profile, items)
        assertEquals(expected, TransferJson.decode(TransferJson.encode(emptyList(), profile, items)))
        val pass = "test-only".toCharArray()
        val encrypted = encryptBackup(emptyList(), profile, pass, items)
        assertEquals(expected, (readBackup(encrypted.byteInputStream()) as BackupDocument.Encrypted).unlock(pass))
        assertEquals(Profile(), TransferJson.decode(TransferJson.encode(emptyList(), Profile())).profile)
        for (bad in listOf(items.first().copy(id = "skill-other"), items.last().copy(note = "-2"))) {
            assertThrows(IllegalArgumentException::class.java) {
                TransferJson.decode(TransferJson.encode(emptyList(), profile, listOf(bad)))
            }
        }
    }

    @Test fun ageGroupsAndSizeFormats() {
        assertEquals(milestones.size, milestones.map { it.id }.distinct().size)
        assertTrue(milestones.all { it.play.isNotBlank() })
        assertEquals(2, skillStage(null))
        assertEquals(6, skillStage(6))
        assertEquals(9, skillStage(7))
        assertEquals(60, skillStage(61))
        assertTrue(SizeKind.CLOTHES.valid("74–80"))
        assertTrue(SizeKind.SHOES.valid("EU 20"))
        assertTrue(SizeKind.HEAD.valid("45.5"))
        assertFalse(SizeKind.FOOT.valid("0"))
        assertFalse(SizeKind.HEAD.valid("размер M"))
    }

    @Test fun bundledGrowthTablesCoverEveryDayAndHaveOrderedPercentiles() {
        val medians = mapOf("weight-boy" to 3.346, "weight-girl" to 3.232,
            "height-boy" to 49.884, "height-girl" to 49.148)
        for ((metric, atBirth) in medians) {
            val rows = File("src/main/assets/growth/$metric.csv").useLines { parseBands(it) }
            assertEquals(1827, rows.size)
            assertEquals(atBirth, rows.first().median, 0.001)
            assertTrue(rows.all { it.low > 0 && it.low < it.median && it.median < it.high })
        }
    }
}
