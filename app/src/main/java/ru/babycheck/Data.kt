package ru.babycheck

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

val kinds = listOf("Сон", "Грудное кормление", "Смесь", "Подгузник", "Прикорм", "Купание", "Рост", "Вес") + wellbeingKinds
@Entity(tableName = "events")
data class Event(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val kind: String,
    val start: Long,
    val end: Long? = null,
    val detail: String = "",
    val value: Double? = null,
    val note: String = "",
    val updated: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val dose: String = "",
    val foodObservation: FoodObservation? = null,
)
@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY start DESC") fun observe(): Flow<List<Event>>
    @Query("SELECT * FROM events ORDER BY start DESC") suspend fun all(): List<Event>
    @Query("SELECT * FROM events WHERE kind = 'Сон' AND end <= :now ORDER BY end DESC, start DESC LIMIT 1")
    suspend fun latestSleep(now: Long): Event?
    @Query("SELECT * FROM events WHERE kind = 'Сон' AND end > :since")
    suspend fun recentSleep(since: Long): List<Event>
    @Query("SELECT * FROM events WHERE kind IN ('Грудное кормление', 'Смесь', 'Прикорм') AND COALESCE(end, start) <= :now ORDER BY start DESC, updated DESC, id LIMIT 16 OFFSET :offset")
    suspend fun feedingPage(now: Long, offset: Int): List<Event>
    @Query("SELECT * FROM events WHERE kind = 'Прикорм' AND start >= :from AND start <= :until")
    suspend fun mealEntries(from: Long, until: Long): List<Event>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(event: Event)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun putTimer(event: Event)
    @Query("DELETE FROM events WHERE id = :id") suspend fun delete(id: String)
}
@Database(entities = [Event::class, CareItem::class, MedicineItem::class, MedicalRecord::class, MedicalPhoto::class], version = 6, exportSchema = false)
@TypeConverters(MedicineConverters::class, FoodObservationConverters::class, MedicalConverters::class)
abstract class DiaryDb : RoomDatabase() {
    abstract fun events(): EventDao
    abstract fun care(): CareDao
    abstract fun medicines(): MedicineDao
    abstract fun medical(): MedicalDao
}

data class Profile(
    val name: String = "Малыш", val birthday: String = "",
    val growthSex: String = "", val avatar: String = "",
)
data class Transfer(
    val events: List<Event>,
    val profile: Profile,
    val care: List<CareItem> = emptyList(),
    val medicines: List<MedicineItem> = emptyList(),
    val medical: List<MedicalBackupRecord> = emptyList(),
    val customFoods: List<String> = emptyList(),
)
data class ImportPlan(val added: List<Event>, val changed: List<Event>, val skipped: Int)
fun planImport(existing: List<Event>, incoming: List<Event>, update: Boolean): ImportPlan {
    val byId = existing.associateBy { it.id }
    val added = incoming.filter { it.id !in byId }
    val changed = incoming.filter { it.id in byId && it != byId[it.id] && update }
    return ImportPlan(added, changed, incoming.size - added.size - changed.size)
}
object TransferJson {
    fun encode(
        events: List<Event>, profile: Profile, care: List<CareItem> = emptyList(), medicines: List<MedicineItem> = emptyList(),
        medical: List<MedicalBackupRecord> = emptyList(), customFoods: List<String> = emptyList(),
    ): String = JSONObject().apply {
        put("format", "baby-check"); put("version", 1)
        put("profile", JSONObject().put("name", profile.name).put("birthday", profile.birthday).apply {
            if (profile.growthSex.isNotEmpty()) put("growthSex", profile.growthSex)
            if (profile.avatar.isNotEmpty()) put("avatar", profile.avatar)
        })
        put("events", JSONArray().apply { events.forEach { e -> put(JSONObject().apply {
            put("id", e.id); put("kind", e.kind); put("start", e.start); put("end", e.end ?: JSONObject.NULL)
            put("detail", e.detail); put("value", e.value ?: JSONObject.NULL); put("note", e.note); put("updated", e.updated)
            if (e.dose.isNotEmpty()) put("dose", e.dose)
            e.foodObservation?.let { put("foodObservation", encodeFoodObservation(it)) }
        }) } })
        if (care.isNotEmpty()) put("care", encodeCare(care))
        if (medicines.isNotEmpty()) put("medicines", encodeMedicines(medicines))
        if (medical.isNotEmpty()) put("medical", encodeMedicalRecords(medical))
        if (customFoods.isNotEmpty()) put("customFoods", JSONArray(customFoods))
    }.toString(2)
    fun decode(text: String): Transfer = decode(JSONObject(text))

    internal fun decode(root: JSONObject): Transfer {
        require(root.getString("format") == "baby-check" && root.getInt("version") == 1) { "Неподдерживаемый формат файла" }
        val p = root.getJSONObject("profile")
        val profile = Profile(p.getString("name"), p.getString("birthday"), p.optString("growthSex", ""), p.optString("avatar", ""))
        require(profile.growthSex in listOf("", "boy", "girl"))
        if (profile.avatar.isNotEmpty()) {
            require(profile.avatar.length <= 512_000 && validJpeg(java.util.Base64.getDecoder().decode(profile.avatar))) {
                "Некорректное фото профиля"
            }
        }
        require(profile.name.length <= 100)
        if (profile.birthday.isNotBlank()) require(!LocalDate.parse(profile.birthday).isAfter(LocalDate.now())) { "Дата рождения в будущем" }
        val a = root.getJSONArray("events")
        require(a.length() <= 100000) { "Слишком много записей" }
        val events = (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Event(
                o.getString("id"), o.getString("kind"), o.getLong("start"),
                if (o.isNull("end")) null else o.getLong("end"), o.getString("detail"),
                if (o.isNull("value")) null else o.getDouble("value"), o.getString("note"), o.getLong("updated"), o.optString("dose", ""),
                if (o.isNull("foodObservation")) null else decodeFoodObservation(o.getJSONObject("foodObservation")),
            ).also { e ->
                require(e.id.isNotBlank() && e.id.length <= 100 && e.kind in kinds && e.start >= 0 && e.updated >= 0)
                require(e.end == null || e.end >= e.start) { "Окончание раньше начала" }
                require(e.value == null || (e.value.isFinite() && e.value > 0))
                require(e.detail.length <= 1000 && e.note.length <= 10000)
                require(e.kind !in listOf("Рост", "Вес", "Смесь") || e.value != null) { "Не указано измерение" }
                require(e.kind !in listOf("Сон", "Грудное кормление") || e.end != null) { "Не указано окончание" }
                require(!e.refused || (e.value == null && e.foodObservation?.portion.isNullOrEmpty()))
                require(e.kind != SOLIDS || e.refused || e.detail.isNotBlank()) { "Не указан продукт" }
                require(e.kind != "Грудное кормление" || e.detail in listOf("Левая", "Правая"))
                require(e.kind != DIAPER || e.detail in diaperTypes)
                require(e.kind != TEMPERATURE || validTemperature(e.value)) { "Некорректная температура" }
                require(e.kind !in listOf(SYMPTOM, MEDICINE_GIVEN) || e.detail.isNotBlank())
                require(e.dose.length <= 120 && if (e.kind == MEDICINE_GIVEN) e.dose.isNotBlank() else e.dose.isEmpty())
                require(e.foodObservation == null || e.kind == SOLIDS)
            }
        }
        require(events.distinctBy { it.id }.size == events.size) { "В файле повторяются идентификаторы" }
        val care = if (root.has("care")) decodeCare(root.getJSONArray("care")) else emptyList()
        val medicines = if (root.has("medicines")) decodeMedicines(root.getJSONArray("medicines")) else emptyList()
        val medical = if (root.has("medical")) decodeMedicalRecords(root.getJSONArray("medical")) else emptyList()
        val customFoods = if (root.has("customFoods")) {
            val names = root.getJSONArray("customFoods")
            require(names.length() <= 100_000) { "Слишком много продуктов" }
            customFoodNames(List(names.length()) { i ->
                val name = names.get(i)
                require(name is String && name.isNotBlank() && name.length <= 100) { "Некорректное название продукта" }
                name
            })
        } else emptyList()
        return Transfer(events, profile, care, medicines, medical, customFoods)
    }
}
