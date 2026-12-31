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
    val meal: Meal? = null,
    val appetite: Appetite? = null,
    val milk: Milk? = null,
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
    .put("meal", observation.meal?.name)
    .put("appetite", observation.appetite?.name)
    .put("milk", observation.milk?.name)

internal fun decodeFoodObservation(data: JSONObject): FoodObservation {
    val ingredients = data.getJSONArray("ingredients")
    require(ingredients.length() <= 20)
    return FoodObservation(List(ingredients.length()) { ingredients.getString(it) }, data.getBoolean("reaction"),
        data.getString("portion"),
        if (data.isNull("meal")) null else Meal.valueOf(data.getString("meal")),
        if (data.isNull("appetite")) null else Appetite.valueOf(data.getString("appetite")),
        if (data.isNull("milk")) null else Milk.valueOf(data.getString("milk")),
    ).also { require(it.isValid()) }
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

private val foodListSeparators = Regex("""(?:,(?!\d)|[;\n+])+""")
private val foodConjunction = Regex("""\s+и\s+""", RegexOption.IGNORE_CASE)

// Resolve old and new records on read so editing or restoring a meal also refreshes the checklist.
internal class ChecklistFoods(customFoods: List<String>) {
    private val custom = customFoods.associateBy(::foodProductKey)

    private fun known(name: String): String? = matchingProduct(name)?.name ?: custom[foodProductKey(name)]

    private fun names(text: String): List<String> {
        known(text)?.let { return listOf(it) }
        return text.split(foodListSeparators).map(String::trim).filter(String::isNotBlank).flatMap { part ->
            // Avoid guessing ingredients from a dish name, notes or a partial match.
            val pair = part.split(foodConjunction)
            if (pair.size > 1 && pair.all { known(it) != null }) pair else listOf(part)
        }
    }

    fun resolve(detail: String, ingredients: List<String>): List<String> {
        val extras = ingredients.flatMap(::names)
        val primary = names(detail)
        // A dish title with its own ingredient list isn't an additional product.
        val products = if (extras.isEmpty() || primary.size > 1) primary + extras else primary.mapNotNull(::known) + extras
        return products.map { known(it) ?: it }.distinctBy(::foodProductKey)
    }
}

internal data class ProductObservations(
    val name: String,
    val events: List<Event>,
    private val mixedIds: Set<String>,
) {
    val reaction: Boolean get() = events.any { it.foodObservation?.reaction == true }

    fun individualDays(zone: ZoneId): List<LocalDate> = events.asSequence()
        .filterNot { it.id in mixedIds }
        .map { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
        .distinct().sorted().take(4).toList()
}

internal fun productObservations(
    events: List<Event>, customFoods: List<String> = emptyList(),
): Map<String, ProductObservations> {
    val resolver = ChecklistFoods(customFoods)
    val mixedIds = mutableSetOf<String>()
    val byProduct = linkedMapOf<String, Pair<String, MutableList<Event>>>()
    events.asSequence().filter { it.kind == SOLIDS && !it.refused && it.detail.isNotBlank() }.sortedByDescending(Event::start).forEach { event ->
        val products = resolver.resolve(event.detail, event.foodObservation?.ingredients.orEmpty())
        if (products.size > 1) mixedIds.add(event.id)
        products.forEach { product ->
            val (_, observations) = byProduct.getOrPut(foodProductKey(product)) { product to mutableListOf() }
            observations.add(event)
        }
    }
    return byProduct.mapValues { (_, value) -> ProductObservations(value.first, value.second.toList(), mixedIds) }
}
