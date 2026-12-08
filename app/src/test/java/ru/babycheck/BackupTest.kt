package ru.babycheck

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64
import javax.crypto.BadPaddingException

class BackupTest {
    private val profile = Profile("Миша", "2024-01-01")
    private val events = listOf(Event("one", SOLIDS, 1700000000000, detail = "Кабачок", value = 15.0, note = "Без реакции"))
    private val password = "Длинная фраза 123!"

    @Test fun existingJsonCanStillBeRead() {
        val json = TransferJson.encode(events, profile)
        assertEquals(BackupDocument.Plain(Transfer(events, profile)), readBackup(json.byteInputStream()))
    }

    @Test fun encryptedCopyPreservesAllDataAndUsesFreshRandomness() {
        val encrypted = encryptBackup(events, profile, password.toCharArray())
        val duplicate = encryptBackup(events, profile, password.toCharArray())
        assertFalse(encrypted.contains(profile.name))
        assertFalse(encrypted.contains(events.first().note))
        assertNotEquals(JSONObject(encrypted).getString("salt"), JSONObject(duplicate).getString("salt"))
        assertNotEquals(JSONObject(encrypted).getString("nonce"), JSONObject(duplicate).getString("nonce"))

        val backup = readBackup(encrypted.byteInputStream()) as BackupDocument.Encrypted
        assertEquals(Transfer(events, profile), backup.unlock(password.toCharArray()))
        assertThrows(BadPaddingException::class.java) { backup.unlock("Другой пароль".toCharArray()) }
    }

    @Test fun modifiedCiphertextDoesNotUnlock() {
        val document = JSONObject(encryptBackup(events, profile, password.toCharArray()))
        val bytes = Base64.getUrlDecoder().decode(document.getString("ciphertext"))
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        document.put("ciphertext", Base64.getUrlEncoder().withoutPadding().encodeToString(bytes))

        val backup = readBackup(document.toString().byteInputStream()) as BackupDocument.Encrypted
        assertThrows(BadPaddingException::class.java) { backup.unlock(password.toCharArray()) }
    }
}
