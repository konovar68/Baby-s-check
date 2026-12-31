package ru.babycheck

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

internal const val CARE_QUESTION = "question"
internal const val CARE_VACCINE = "vaccine"
internal const val CARE_APPOINTMENT = "appointment"
internal const val VACCINE_ID_PREFIX = "vaccine-"

@Entity(tableName = "care_items")
data class CareItem(
    @PrimaryKey val id: String,
    val kind: String,
    val title: String,
    val day: String = "",
    val time: String = "",
    val note: String = "",
    val done: Boolean = false,
    val remindBeforeMinutes: Int? = null,
)

@Dao
interface CareDao {
    @Query("SELECT * FROM care_items ORDER BY day, time, title, id") fun observe(): Flow<List<CareItem>>
    @Query("SELECT * FROM care_items ORDER BY day, time, title, id") suspend fun all(): List<CareItem>
    @Query("SELECT * FROM care_items WHERE kind = 'appointment' AND done = 0 AND remindBeforeMinutes IS NOT NULL AND day >= :day")
    suspend fun upcomingReminders(day: String): List<CareItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(item: CareItem)
    @Query("DELETE FROM care_items WHERE id = :id") suspend fun delete(id: String)
}

internal val addPlannerRemindersAndWellbeing = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE care_items ADD COLUMN remindBeforeMinutes INTEGER")
        db.execSQL("ALTER TABLE events ADD COLUMN dose TEXT NOT NULL DEFAULT ''")
    }
}

internal val addCareItems = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `care_items` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL,
                `title` TEXT NOT NULL, `day` TEXT NOT NULL, `time` TEXT NOT NULL,
                `note` TEXT NOT NULL, `done` INTEGER NOT NULL, PRIMARY KEY(`id`))""",
        )
    }
}

internal data class ItemImport<T>(val writes: List<T>, val added: Int, val changed: Int)

internal fun <T> planItemImport(existing: List<T>, incoming: List<T>, update: Boolean, id: (T) -> String): ItemImport<T> {
    val byId = existing.associateBy(id)
    val added = incoming.filter { id(it) !in byId }
    val changed = if (update) incoming.filter { id(it) in byId && it != byId[id(it)] } else emptyList()
    return ItemImport(added + changed, added.size, changed.size)
}

internal fun encodeCare(items: List<CareItem>): JSONArray = JSONArray().apply {
    items.forEach { item ->
        put(JSONObject().put("id", item.id).put("kind", item.kind).put("title", item.title)
            .put("day", item.day).put("time", item.time).put("note", item.note).put("done", item.done)
            .put("remindBeforeMinutes", item.remindBeforeMinutes))
    }
}

internal fun decodeCare(array: JSONArray): List<CareItem> {
    require(array.length() <= 100_000)
    val ids = HashSet<String>()
    return List(array.length()) { index ->
        val item = array.getJSONObject(index)
        CareItem(item.getString("id"), item.getString("kind"), item.getString("title"), item.getString("day"),
            item.getString("time"), item.getString("note"), item.getBoolean("done"),
            if (item.isNull("remindBeforeMinutes")) null
            else requireNotNull(item.get("remindBeforeMinutes").toString().toIntOrNull())).also { record ->
            require(record.id.isNotBlank() && record.id.length <= 100 && ids.add(record.id))
            require(record.kind == CARE_VACCINE || !record.id.startsWith(VACCINE_ID_PREFIX))
            require(record.kind == CARE_SKILL || !record.id.startsWith("skill-"))
            require(record.kind == CARE_SIZE || !record.id.startsWith("size-"))
            require(record.kind == CARE_TOOTH || !record.id.startsWith(TOOTH_ID_PREFIX))
            require(record.title.isNotBlank() && record.title.length <= 500 && record.note.length <= 2000)
            require(record.day.length in listOf(0, 10) && record.time.length in listOf(0, 5))
            require(record.remindBeforeMinutes == null ||
                (record.kind == CARE_APPOINTMENT && record.time.isNotEmpty() && record.remindBeforeMinutes in plannerLeadOptions))
            when (record.kind) {
                CARE_SKILL, CARE_SIZE -> validateDevelopment(record)
                CARE_QUESTION -> require(record.day.isEmpty() && record.time.isEmpty())
                CARE_APPOINTMENT -> {
                    LocalDate.parse(record.day)
                    if (record.time.isNotEmpty()) require(LocalTime.parse(record.time).toString() == record.time)
                }
                CARE_VACCINE -> {
                    if (record.day.isNotEmpty()) LocalDate.parse(record.day)
                    require(record.time.isEmpty())
                    require(!record.done || (record.day.isNotEmpty() && record.note.isNotBlank()))
                }
                CARE_TOOTH -> {
                    require(record.id in babyTeethById && record.done && record.time.isEmpty())
                    require(LocalDate.parse(record.day).year in 1..9999)
                }
                else -> error("Неизвестный тип записи в планах")
            }
        }
    }
}
