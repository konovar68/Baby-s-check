package ru.babycheck

import androidx.room.TypeConverter
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class FoodObservation(
    val ingredients: List<String> = emptyList(),
    val reaction: Boolean = false,
    val portion: String = "",
)

internal val addFoodObservations = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN foodObservation TEXT")
    }
}

// New catalogue aliases must not invalidate previously saved ingredient lists.
internal fun FoodObservation.isValid() = ingredients.size <= 20 && ingredients.all { it.isNotBlank() && it.length <= 100 } &&
    portion.length <= 160 && ingredients.distinctBy(::normalizedFood).size == ingredients.size

internal fun encodeFoodObservation(observation: FoodObservation) = JSONObject()
    .put("ingredients", JSONArray(observation.ingredients))
    .put("reaction", observation.reaction)
    .put("portion", observation.portion)

internal fun decodeFoodObservation(data: JSONObject): FoodObservation {
    val ingredients = data.getJSONArray("ingredients")
    require(ingredients.length() <= 20)
    return FoodObservation(List(ingredients.length()) { ingredients.getString(it) }, data.getBoolean("reaction"),
        data.getString("portion")).also { require(it.isValid()) }
}

class FoodObservationConverters {
    @TypeConverter
    fun toJson(observation: FoodObservation?): String? = observation?.let { encodeFoodObservation(it).toString() }

    @TypeConverter
    fun fromJson(json: String?): FoodObservation? = json?.let { decodeFoodObservation(JSONObject(it)) }
}

private val ingredientSeparators = Regex("[,;\n]+")

internal fun enteredIngredients(input: String): List<String> = input.split(ingredientSeparators)
    .map(String::trim).filter(String::isNotEmpty).distinctBy(::foodProductKey)

internal fun recordedIngredients(event: Event): List<String> =
    event.foodObservation?.ingredients?.takeIf { it.isNotEmpty() } ?: listOf(event.detail)

internal data class ProductObservations(val name: String, val events: List<Event>) {
    val reaction: Boolean get() = events.any { it.foodObservation?.reaction == true }

    fun individualDays(zone: ZoneId): List<LocalDate> = events.asSequence()
        .filter { recordedIngredients(it).size == 1 }
        .map { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
        .distinct().sorted().take(4).toList()
}

internal fun productObservations(events: List<Event>): Map<String, ProductObservations> {
    val byProduct = linkedMapOf<String, Pair<String, MutableList<Event>>>()
    events.asSequence().filter { it.kind == SOLIDS && it.detail.isNotBlank() }.sortedByDescending(Event::start).forEach { event ->
        recordedIngredients(event).distinctBy(::foodProductKey).forEach { ingredient ->
            val (_, observations) = byProduct.getOrPut(foodProductKey(ingredient)) {
                (matchingProduct(ingredient)?.name ?: ingredient.trim()) to mutableListOf()
            }
            observations.add(event)
        }
    }
    return byProduct.mapValues { (_, value) -> ProductObservations(value.first, value.second.toList()) }
}
