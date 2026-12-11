package ru.babycheck

internal data class FoodProgress(val tried: Int, val total: Int) {
    val fraction: Float get() = if (total == 0) 0f else tried.toFloat() / total
}

internal class FoodChecklist(private val traces: Map<String, ProductObservations>) {
    private val catalogued = foodCatalogue.flatMap(FoodCategory::products)
    private val custom = traces.values.asSequence().filter { matchingProduct(it.name) == null }
        .map { FoodProduct(it.name, "🥣") }.sortedBy(FoodProduct::name).toList()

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
