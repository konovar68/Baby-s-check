package ru.babycheck

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportCountsTest {
    private val now = LocalDateTime.of(2026, 12, 27, 8, 5)

    @Test fun combinesEventsCareMedicinesAndMedicalWithoutCountingDuplicatesAsAdded() {
        val counts = ImportCounts(6, 3, 1) + ImportCounts(2, 1, 0) +
            ImportCounts(0, 0, 0) + ImportCounts(2, 1, 1)
        assertEquals(5, counts.added)
        assertEquals(2, counts.changed)
        assertEquals(3, counts.skipped)
        val receipt = importReceipt(now, counts, false)
        assertTrue(receipt.contains("27.12.2026 08:05"))
        assertTrue(receipt.contains("Профиль оставлен без изменений"))
    }

    @Test fun profileIsSeparateFromRecordCountsOnRepeatImport() {
        val counts = ImportCounts(10, 0, 0)
        assertEquals(10, counts.skipped)
        val receipt = importReceipt(now, counts, true)
        assertTrue(receipt.contains("Добавлено 0"))
        assertTrue(receipt.contains("Профиль восстановлен"))
    }
}
