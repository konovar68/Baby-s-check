package ru.babycheck

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.time.LocalDate

@Entity(tableName = "medicines")
data class MedicineItem(
    @PrimaryKey val id: String,
    val name: String,
    val ingredient: String = "",
    val form: String = "",
    val expiresOn: String = "",
    val note: String = "",
    val instructions: LiquidInstructions? = null,
)

@Dao
interface MedicineDao {
    @Query("SELECT * FROM medicines ORDER BY name, id") fun observe(): Flow<List<MedicineItem>>
    @Query("SELECT * FROM medicines ORDER BY name, id") suspend fun all(): List<MedicineItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(item: MedicineItem)
    @Query("DELETE FROM medicines WHERE id = :id") suspend fun delete(id: String)
}

internal val addMedicines = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `medicines` (`id` TEXT NOT NULL, `name` TEXT NOT NULL,
                `ingredient` TEXT NOT NULL, `form` TEXT NOT NULL, `expiresOn` TEXT NOT NULL,
                `note` TEXT NOT NULL, `instructions` TEXT, PRIMARY KEY(`id`))""",
        )
    }
}

class MedicineConverters {
    @TypeConverter
    fun toJson(instructions: LiquidInstructions?): String? = instructions?.let { encodeInstructions(it).toString() }

    @TypeConverter
    fun fromJson(json: String?): LiquidInstructions? = json?.let { decodeInstructions(JSONObject(it)) }
}

private fun encodeInstructions(instructions: LiquidInstructions) = JSONObject()
    .put("source", instructions.source)
    .put("indication", instructions.indication)
    .put("strengthMg", instructions.strengthMg.toPlainString())
    .put("strengthMl", instructions.strengthMl.toPlainString())
    .put("frequency", instructions.frequency)
    .put("bands", JSONArray().apply {
        instructions.bands.forEach { band ->
            put(JSONObject().put("minAgeMonths", band.minAgeMonths).put("maxAgeMonthsExclusive", band.maxAgeMonthsExclusive)
                .put("minWeightKg", band.minWeightKg.toPlainString()).put("maxWeightKg", band.maxWeightKg.toPlainString())
                .put("fixedMl", band.fixedMl?.toPlainString()).put("mgPerKg", band.mgPerKg?.toPlainString())
                .put("maxSingleMg", band.maxSingleMg?.toPlainString()))
        }
    })

private fun decodeInstructions(data: JSONObject): LiquidInstructions {
    fun JSONObject.positive(key: String) = requireNotNull(getString(key).positiveMedicineNumber())
    fun JSONObject.optionalPositive(key: String): BigDecimal? = if (isNull(key)) null else positive(key)
    val ranges = data.getJSONArray("bands")
    require(ranges.length() in 1..16)
    val bands = List(ranges.length()) { index ->
        val band = ranges.getJSONObject(index)
        val minAge = requireNotNull(band.get("minAgeMonths").toString().toIntOrNull())
        val maxAge = requireNotNull(band.get("maxAgeMonthsExclusive").toString().toIntOrNull())
        DoseBand(minAge, maxAge, band.positive("minWeightKg"), band.positive("maxWeightKg"),
            band.optionalPositive("fixedMl"), band.optionalPositive("mgPerKg"), band.optionalPositive("maxSingleMg"))
    }
    return LiquidInstructions(data.getString("source"), data.getString("indication"), data.positive("strengthMg"),
        data.positive("strengthMl"), data.getString("frequency"), bands).also { require(it.isValid()) }
}

internal fun encodeMedicines(items: List<MedicineItem>): JSONArray = JSONArray().apply {
    items.forEach { item ->
        put(JSONObject().put("id", item.id).put("name", item.name).put("ingredient", item.ingredient)
            .put("form", item.form).put("expiresOn", item.expiresOn).put("note", item.note)
            .put("instructions", item.instructions?.let(::encodeInstructions)))
    }
}

internal fun decodeMedicines(items: JSONArray): List<MedicineItem> {
    require(items.length() <= 100_000)
    val ids = HashSet<String>()
    return List(items.length()) { index ->
        val data = items.getJSONObject(index)
        val item = MedicineItem(data.getString("id"), data.getString("name"), data.getString("ingredient"),
            data.getString("form"), data.getString("expiresOn"), data.getString("note"),
            if (data.isNull("instructions")) null else decodeInstructions(data.getJSONObject("instructions")))
        require(item.id.isNotBlank() && item.id.length <= 100 && ids.add(item.id))
        require(item.name.isNotBlank() && item.name.length <= 250 &&
            item.ingredient.length <= 250 && item.form.length <= 250 && item.note.length <= 2000)
        require(item.instructions == null || (item.ingredient.isNotBlank() && item.form.isNotBlank()))
        if (item.expiresOn.isNotEmpty()) require(item.expiresOn.length == 10 && LocalDate.parse(item.expiresOn).year in 1..9999)
        item
    }
}
