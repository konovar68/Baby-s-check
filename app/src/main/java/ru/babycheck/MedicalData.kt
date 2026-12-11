package ru.babycheck

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.migration.Migration
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Base64

internal const val MEDICAL_VISIT = "visit"
internal const val MEDICAL_TEST = "test"
internal const val MAX_MEDICAL_PAGES = 6
internal const val MAX_MEDICAL_PAGE_BYTES = 440 * 1024

data class LabValue(val name: String, val result: String, val unit: String = "")

@Entity(tableName = "medical_records")
data class MedicalRecord(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val day: String,
    val provider: String = "",
    val conclusion: String = "",
    val recommendations: String = "",
    val blood: Boolean = false,
    val values: List<LabValue> = emptyList(),
    val scanText: String = "",
)

@Entity(
    tableName = "medical_photos", primaryKeys = ["recordId", "position"],
    foreignKeys = [ForeignKey(entity = MedicalRecord::class, parentColumns = ["id"],
        childColumns = ["recordId"], onDelete = ForeignKey.CASCADE)],
)
data class MedicalPhoto(val recordId: String, val position: Int, val jpeg: ByteArray)

data class MedicalBackupRecord(val record: MedicalRecord, val photos: List<String> = emptyList())

@Dao
interface MedicalDao {
    @Query("SELECT * FROM medical_records ORDER BY day DESC, id") fun observe(): Flow<List<MedicalRecord>>
    @Query("SELECT * FROM medical_records ORDER BY day DESC, id") suspend fun all(): List<MedicalRecord>
    @Query("SELECT * FROM medical_photos WHERE recordId = :id ORDER BY position") suspend fun photos(id: String): List<MedicalPhoto>
    @Query("SELECT * FROM medical_photos ORDER BY recordId, position") suspend fun allPhotos(): List<MedicalPhoto>
    @Query("SELECT COALESCE(SUM(length(jpeg)), 0) FROM medical_photos") suspend fun photoBytes(): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(record: MedicalRecord)
    @Insert suspend fun putPhotos(photos: List<MedicalPhoto>)
    @Query("DELETE FROM medical_photos WHERE recordId = :id") suspend fun deletePhotos(id: String)
    @Query("DELETE FROM medical_records WHERE id = :id") suspend fun delete(id: String)
}

internal val addMedicalHistory = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `medical_records` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL,
                `title` TEXT NOT NULL, `day` TEXT NOT NULL, `provider` TEXT NOT NULL, `conclusion` TEXT NOT NULL,
                `recommendations` TEXT NOT NULL, `blood` INTEGER NOT NULL, `values` TEXT NOT NULL,
                `scanText` TEXT NOT NULL, PRIMARY KEY(`id`))""",
        )
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `medical_photos` (`recordId` TEXT NOT NULL, `position` INTEGER NOT NULL,
                `jpeg` BLOB NOT NULL, PRIMARY KEY(`recordId`, `position`),
                FOREIGN KEY(`recordId`) REFERENCES `medical_records`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""",
        )
    }
}

internal suspend fun DiaryDb.saveMedical(record: MedicalRecord, photos: List<ByteArray>) = withTransaction {
    requireMedicalRecord(record)
    require(photos.size <= MAX_MEDICAL_PAGES && photos.all(::validJpeg))
    val dao = medical()
    dao.deletePhotos(record.id)
    dao.put(record)
    if (photos.isNotEmpty()) dao.putPhotos(photos.mapIndexed { index, bytes -> MedicalPhoto(record.id, index, bytes) })
}

internal suspend fun DiaryDb.medicalBackup(): List<MedicalBackupRecord> {
    val dao = medical()
    require((dao.photoBytes() + 2) / 3 * 4 <= JSON_LIMIT) { "Фото медкарты превышают предел полной копии в 20 МБ" }
    val photos = dao.allPhotos().groupBy(MedicalPhoto::recordId)
    val base64 = Base64.getEncoder()
    return dao.all().map { record ->
        MedicalBackupRecord(record, photos[record.id].orEmpty().map { base64.encodeToString(it.jpeg) })
    }
}

internal suspend fun DiaryDb.planMedicalImport(incoming: List<MedicalBackupRecord>, update: Boolean): ItemImport<MedicalBackupRecord> {
    if (incoming.isEmpty()) return ItemImport(emptyList(), 0, 0)
    val dao = medical()
    val existing = dao.all().associateBy(MedicalRecord::id)
    val added = incoming.filter { it.record.id !in existing }
    val changed = if (update) incoming.filter { entry ->
        val previous = existing[entry.record.id] ?: return@filter false
        if (previous != entry.record) return@filter true
        val photos = dao.photos(previous.id)
        photos.size != entry.photos.size || photos.indices.any { index ->
            !photos[index].jpeg.contentEquals(decodeMedicalPhoto(entry.photos[index]))
        }
    } else emptyList()
    return ItemImport(added + changed, added.size, changed.size)
}

internal fun latestBloodDraw(records: List<MedicalRecord>, today: LocalDate): LocalDate? =
    records.asSequence().filter { it.kind == MEDICAL_TEST && it.blood }
        .map { LocalDate.parse(it.day) }.filter { it <= today }.maxOrNull()

internal fun validJpeg(bytes: ByteArray): Boolean = bytes.size in 4..MAX_MEDICAL_PAGE_BYTES &&
    bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

internal fun decodeMedicalPhoto(photo: String): ByteArray {
    require(photo.length <= (MAX_MEDICAL_PAGE_BYTES + 2) / 3 * 4)
    return Base64.getDecoder().decode(photo).also { require(validJpeg(it)) }
}

private fun requireMedicalRecord(record: MedicalRecord) {
    require(record.id.isNotBlank() && record.id.length <= 100)
    require(record.kind == MEDICAL_VISIT || record.kind == MEDICAL_TEST)
    require(record.day.length == 10 && LocalDate.parse(record.day).year in 1..9999)
    require(record.title.isNotBlank() && record.title.length <= 250 && record.provider.length <= 250)
    require(record.conclusion.length <= 8000 && record.recommendations.length <= 8000 && record.scanText.length <= 16000)
    require(record.kind == MEDICAL_TEST || (!record.blood && record.values.isEmpty()))
    require(record.values.size <= 40 && record.values.all { item ->
        item.name.isNotBlank() && item.name.length <= 100 && item.result.isNotBlank() &&
            item.result.length <= 100 && item.unit.length <= 50
    })
}

private fun encodeLabValues(values: List<LabValue>) = JSONArray().apply {
    values.forEach { put(JSONObject().put("name", it.name).put("result", it.result).put("unit", it.unit)) }
}

private fun decodeLabValues(array: JSONArray): List<LabValue> {
    require(array.length() <= 40)
    return List(array.length()) { index ->
        val value = array.getJSONObject(index)
        LabValue(value.getString("name"), value.getString("result"), value.getString("unit"))
    }
}

class MedicalConverters {
    @TypeConverter fun toJson(values: List<LabValue>): String = encodeLabValues(values).toString()
    @TypeConverter fun fromJson(json: String): List<LabValue> = decodeLabValues(JSONArray(json))
}

internal fun encodeMedicalRecords(records: List<MedicalBackupRecord>) = JSONArray().apply {
    records.forEach { entry ->
        val record = entry.record
        put(JSONObject().put("id", record.id).put("kind", record.kind).put("title", record.title)
            .put("day", record.day).put("provider", record.provider).put("conclusion", record.conclusion)
            .put("recommendations", record.recommendations).put("blood", record.blood)
            .put("values", encodeLabValues(record.values)).put("scanText", record.scanText)
            .put("photos", JSONArray(entry.photos)))
    }
}

internal fun decodeMedicalRecords(array: JSONArray): List<MedicalBackupRecord> {
    require(array.length() <= 100_000)
    val ids = HashSet<String>()
    return List(array.length()) { index ->
        val item = array.getJSONObject(index)
        val record = MedicalRecord(
            item.getString("id"), item.getString("kind"), item.getString("title"), item.getString("day"),
            item.getString("provider"), item.getString("conclusion"), item.getString("recommendations"),
            item.getBoolean("blood"), decodeLabValues(item.getJSONArray("values")), item.getString("scanText"),
        )
        requireMedicalRecord(record)
        require(ids.add(record.id))
        val photos = item.getJSONArray("photos")
        require(photos.length() <= MAX_MEDICAL_PAGES)
        val stored = List(photos.length()) { photos.getString(it).also { photo -> decodeMedicalPhoto(photo) } }
        MedicalBackupRecord(record, stored)
    }
}
