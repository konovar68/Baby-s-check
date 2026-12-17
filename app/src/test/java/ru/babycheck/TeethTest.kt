package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TeethTest {
    @Test fun eachJawHasFivePairsWithSeparateStableIdsForEachSide() {
        val numbers = ((51..55) + (61..65) + (71..75) + (81..85)).toSet()

        assertEquals(20, babyTeeth.size)
        assertEquals(numbers, babyTeeth.map(BabyTooth::number).toSet())
        assertEquals(setOf("tooth-71", "tooth-81"), ToothPair.LOWER_CENTRAL.teeth.map(BabyTooth::id).toSet())
    }

    @Test fun ageHighlightsUnmarkedPairsOnlyWithinTheirTypicalRanges() {
        val lowerCentral = ToothPair.LOWER_CENTRAL
        val alreadyMarked = lowerCentral.teeth.map(BabyTooth::id)

        assertTrue(typicalToothPairs(5, emptySet()).isEmpty())
        assertEquals(lowerCentral, nextToothPair(5, emptySet()))
        assertEquals(listOf(lowerCentral), typicalToothPairs(6, alreadyMarked.take(1).toSet()))
        assertFalse(lowerCentral in typicalToothPairs(10, alreadyMarked.toSet()))
        assertFalse(lowerCentral in typicalToothPairs(11, emptySet()))
        assertEquals(ToothPair.UPPER_CENTRAL, nextToothPair(5, alreadyMarked.toSet()))
    }

    @Test fun backupKeepsBothDatesAndImportCanUpdateOneSideWithoutDuplicatingThePair() {
        val birthday = LocalDate.of(2026, 5, 1)
        val (right, left) = ToothPair.LOWER_CENTRAL.teeth
        val first = right.record(birthday.plusMonths(6))
        val second = left.record(birthday.plusMonths(7))
        val profile = Profile("Малыш", birthday.toString())
        val transfer = TransferJson.decode(TransferJson.encode(emptyList(), profile, listOf(first, second)))
        val updated = right.record(birthday.plusMonths(7).plusDays(1))

        assertEquals(profile, transfer.profile)
        assertEquals(mapOf(right.id to first, left.id to second), toothRecords(transfer.care))
        assertTrue(planItemImport(transfer.care, listOf(updated), false, CareItem::id).writes.isEmpty())
        assertEquals(listOf(updated), planItemImport(transfer.care, listOf(updated), true, CareItem::id).writes)
        assertThrows(IllegalArgumentException::class.java) {
            decodeCare(encodeCare(listOf(first.copy(id = "tooth-91"))))
        }
    }
}
