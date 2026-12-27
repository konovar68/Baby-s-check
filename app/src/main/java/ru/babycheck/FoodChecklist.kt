package ru.babycheck

internal data class FoodProgress(val tried: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else tried.toFloat() / total
}

internal fun customFoodNames(names: Collection<String>): List<String> = names.asSequence()
    .map(String::trim)
    .filter { it.isNotBlank() && matchingProduct(it) == null }
    .distinctBy(::foodProductKey)
    .sortedBy(::normalizedFood)
    .toList()

internal class FoodChecklist(
    private val traces: Map<String, ProductObservations>,
    savedFoods: List<String> = emptyList(),
) {
    private val catalogued = foodCatalogue.flatMap(FoodCategory::products)
    private val custom = customFoodNames(savedFoods + traces.values.map { it.name }).map { FoodProduct(it, "🥣") }

    fun find(name: String): FoodProduct? = matchingProduct(name)
        ?: custom.firstOrNull { foodProductKey(it.name) == foodProductKey(name) }

    val categories = if (custom.isEmpty()) foodCatalogue else foodCatalogue + FoodCategory("Свои продукты", custom)
    val allergensByGroup = catalogued.filter { it.allergen != null }.groupBy { checkNotNull(it.allergen) }
    val ordinary = progress(catalogued.filter { it.allergen == null })
    val allergens = progress(allergensByGroup.values.flatten())
    val own = progress(custom)
    val overall = FoodProgress(ordinary.tried + allergens.tried + own.tried, ordinary.total + allergens.total + own.total)
    val allergenGroups = FoodProgress(allergensByGroup.values.count { group -> group.any(::tried) }, AllergenGroup.entries.size)

    fun progress(products: List<FoodProduct>): FoodProgress = FoodProgress(products.count(::tried), products.size)

    private fun tried(product: FoodProduct): Boolean = foodProductKey(product.name) in traces
}
