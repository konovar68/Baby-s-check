package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class CareDataTest {
    @Test fun fullJsonPersistsCareWhileOlderJsonStillOpens() {
        val profile = Profile("Малыш", "2026-11-15")
        val items = listOf(
            CareItem("question", CARE_QUESTION, "Как подготовиться к осмотру?"),
            CareItem("vaccine-hb1", CARE_VACCINE, "Гепатит B", "2026-11-15", note = "Вакцина", done = true),
            CareItem("appointment", CARE_APPOINTMENT, "Бассейн", "2027-01-03", "09:30"),
        )
        val transfer = TransferJson.decode(TransferJson.encode(emptyList(), profile, items))
        assertEquals(Transfer(emptyList(), profile, items), transfer)
        assertTrue(TransferJson.decode(TransferJson.encode(emptyList(), profile)).care.isEmpty())
    }

    @Test fun importKeepsExistingCareUnlessUpdateIsSelected() {
        val existing = CareItem("question", CARE_QUESTION, "Вопрос")
        val updated = existing.copy(done = true)
        assertEquals(emptyList<CareItem>(), planItemImport(listOf(existing), listOf(updated), false, CareItem::id).writes)
        assertEquals(listOf(updated), planItemImport(listOf(existing), listOf(updated), true, CareItem::id).writes)
    }

    @Test fun passwordBackupIncludesCare() {
        val care = listOf(CareItem("question", CARE_QUESTION, "Вопрос"))
        val password = "test-password".toCharArray()
        val protected = encryptBackup(emptyList(), Profile(), password, care)
        val backup = readBackup(ByteArrayInputStream(protected.toByteArray())) as BackupDocument.Encrypted

        assertEquals(care, backup.unlock(password).care)
    }
}
