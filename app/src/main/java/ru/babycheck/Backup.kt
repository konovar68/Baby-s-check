package ru.babycheck

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal const val JSON_LIMIT = 20 * 1024 * 1024
private const val ENCRYPTED_FORMAT = "baby-check-encrypted"
private const val ENCRYPTED_VERSION = 1
private const val KEY_ITERATIONS = 600_000
private const val SALT_BYTES = 16
private const val NONCE_BYTES = 12
private const val TAG_BITS = 128
private const val TAG_BYTES = TAG_BITS / 8
private const val FILE_LIMIT = (JSON_LIMIT + TAG_BYTES + 2) / 3 * 4 + 1024
private val random = SecureRandom()
private val backupHeader = "$ENCRYPTED_FORMAT/$ENCRYPTED_VERSION".toByteArray(Charsets.UTF_8)

internal sealed interface BackupDocument {
    data class Plain(val transfer: Transfer) : BackupDocument

    class Encrypted(private val salt: ByteArray, private val nonce: ByteArray, private val ciphertext: ByteArray) : BackupDocument {
        fun unlock(password: CharArray): Transfer {
            val clear = backupCipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(ciphertext)
            return try {
                TransferJson.decode(clear.toString(Charsets.UTF_8))
            } finally {
                clear.fill(0)
            }
        }
    }
}

internal fun encryptBackup(
    events: List<Event>, profile: Profile, password: CharArray,
    care: List<CareItem> = emptyList(), medicines: List<MedicineItem> = emptyList(),
    medical: List<MedicalBackupRecord> = emptyList(), customFoods: List<String> = emptyList(),
): String {
    require(password.size in 8..256) { "Пароль должен содержать от 8 до 256 символов" }
    require(events.size <= 100_000) { "Слишком много записей для одной копии" }
    val clear = TransferJson.encode(events, profile, care, medicines, medical, customFoods).toByteArray(Charsets.UTF_8)
    val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
    val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
    val ciphertext = try {
        require(clear.size <= JSON_LIMIT) { "Дневник превышает предел копии в 20 МБ" }
        backupCipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(clear)
    } finally {
        clear.fill(0)
    }
    val encoder = Base64.getUrlEncoder().withoutPadding()
    return JSONObject().apply {
        put("format", ENCRYPTED_FORMAT)
        put("version", ENCRYPTED_VERSION)
        put("salt", encoder.encodeToString(salt))
        put("nonce", encoder.encodeToString(nonce))
        put("ciphertext", encoder.encodeToString(ciphertext))
    }.toString()
}

internal fun readBackup(input: InputStream): BackupDocument {
    val buffer = ByteArray(8192)
    val output = ByteArrayOutputStream()
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        require(output.size() + count <= FILE_LIMIT) { "Файл резервной копии слишком большой" }
        output.write(buffer, 0, count)
    }
    val root = JSONObject(output.toString(Charsets.UTF_8.name()))
    if (root.getString("format") != ENCRYPTED_FORMAT) {
        require(output.size() <= JSON_LIMIT) { "Файл JSON больше 20 МБ" }
        return BackupDocument.Plain(TransferJson.decode(root))
    }
    require(root.getInt("version") == ENCRYPTED_VERSION) { "Версия защищённой копии не поддерживается" }
    val decoder = Base64.getUrlDecoder()
    val salt = decoder.decode(root.getString("salt"))
    val nonce = decoder.decode(root.getString("nonce"))
    val ciphertext = decoder.decode(root.getString("ciphertext"))
    require(salt.size == SALT_BYTES && nonce.size == NONCE_BYTES && ciphertext.size in TAG_BYTES..JSON_LIMIT + TAG_BYTES) {
        "Повреждён заголовок защищённой копии"
    }
    return BackupDocument.Encrypted(salt, nonce, ciphertext)
}

private fun backupCipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray): Cipher {
    val spec = PBEKeySpec(password, salt, KEY_ITERATIONS, 256)
    val key = try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
    return try {
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD(backupHeader)
        }
    } finally {
        key.fill(0)
    }
}
