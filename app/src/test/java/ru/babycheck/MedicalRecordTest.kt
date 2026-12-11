package ru.babycheck

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.util.Base64

class MedicalRecordTest {
    @Test fun medicalDraftPreservesDoctorTextAndDoesNotGuessVisitDate() {
        val source = "Дата рождения: 21.01.2026\nВрач: Офтальмолог\nЗаключение: Результат осмотра\nРекомендации врача:\nСверить назначения с заключением."
        val draft = medicalScanDraft(source, MEDICAL_VISIT)
        assertEquals("Офтальмолог", draft.specialist)
        assertEquals("Результат осмотра", draft.conclusion)
        assertEquals("Сверить назначения с заключением.", draft.recommendations)
        assertEquals(MedicalScanDraft(), medicalScanDraft("Свободный текст без заголовков", MEDICAL_VISIT))
    }

    @Test fun onlyUnambiguousRecognizedLabRowsSuggestValues() {
        val source = "Гемоглобин (HGB): 118 г/л\nMCV: 82 фл\nСОЭ: 5 мм/ч 2–10\nЛейкоциты: 7,1 ×10^9/л\nЛейкоциты: 6,1 ×10^9/л"
        val draft = medicalScanDraft(source, MEDICAL_TEST)
        assertEquals(listOf(LabValue("Гемоглобин", "118", "г/л"), LabValue("MCV", "82", "фл")), draft.values)
    }

    @Test fun latestBloodDrawSkipsOtherStudiesAndFutureDates() {
        val blood = MedicalRecord("blood", MEDICAL_TEST, BLOOD_COUNT, "2026-12-07", blood = true)
        val urine = MedicalRecord("other", MEDICAL_TEST, "Общий анализ мочи", "2026-12-10")
        val future = blood.copy(id = "future", day = "2026-12-15")
        val today = LocalDate.of(2026, 12, 11)
        assertEquals(LocalDate.of(2026, 12, 7), latestBloodDraw(listOf(urine, future, blood), today))
        assertNull(latestBloodDraw(listOf(urine, future), today))
    }

    @Test fun fullBackupsPreserveMedicalValuesAndMultiplePhotos() {
        val record = MedicalRecord("lab", MEDICAL_TEST, BLOOD_COUNT, "2026-12-08", blood = true,
            values = listOf(LabValue("Гемоглобин", "118", "г/л")), conclusion = "Текст бланка", scanText = "Распознанный текст")
        val page = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val pages = List(2) { Base64.getEncoder().encodeToString(page) }
        val medical = listOf(MedicalBackupRecord(record, pages))
        val clear = TransferJson.decode(TransferJson.encode(emptyList(), Profile(), medical = medical))
        assertEquals(medical, clear.medical)
        assertArrayEquals(page, decodeMedicalPhoto(clear.medical.single().photos[1]))
        val password = "test-password".toCharArray()
        val encrypted = encryptBackup(emptyList(), Profile(), password, medical = medical)
        val locked = readBackup(ByteArrayInputStream(encrypted.toByteArray())) as BackupDocument.Encrypted
        assertEquals(medical, locked.unlock(password).medical)
        assertTrue(TransferJson.decode(TransferJson.encode(emptyList(), Profile())).medical.isEmpty())
    }
}
