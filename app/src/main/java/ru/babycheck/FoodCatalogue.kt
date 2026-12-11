package ru.babycheck

import java.util.Locale

internal enum class AllergenGroup(val title: String, val emoji: String) {
    MILK("Молоко", "🥛"),
    EGG("Яйцо", "🥚"),
    PEANUT("Арахис", "🥜"),
    TREE_NUTS("Древесные орехи", "🌰"),
    WHEAT("Пшеница", "🌾"),
    SOY("Соя", "🫘"),
    FISH("Рыба", "🐟"),
    CRUSTACEANS("Ракообразные", "🦐"),
    SESAME("Кунжут", "🌱"),
}

internal data class FoodProduct(
    val name: String,
    val emoji: String,
    val allergen: AllergenGroup? = null,
    val aliases: List<String> = emptyList(),
)

internal data class FoodCategory(val title: String, val products: List<FoodProduct>)

private fun foods(emoji: String, vararg names: String) = names.map { FoodProduct(it, emoji) }
private fun allergenFood(name: String, emoji: String, group: AllergenGroup, vararg aliases: String) =
    FoodProduct(name, emoji, group, aliases.toList())

internal val foodCatalogue = listOf(
    FoodCategory("Овощи", listOf(
        FoodProduct("Кабачок", "🥒", aliases = listOf("Цукини")),
        FoodProduct("Брокколи", "🥦"), FoodProduct("Морковь", "🥕"), FoodProduct("Тыква", "🎃"),
        FoodProduct("Картофель", "🥔"), FoodProduct("Батат", "🍠"), FoodProduct("Помидор", "🍅", aliases = listOf("Томат")),
        FoodProduct("Баклажан", "🍆"), FoodProduct("Огурец", "🥒"), FoodProduct("Сладкий перец", "🫑"),
        FoodProduct("Кукуруза", "🌽"), FoodProduct("Репчатый лук", "🧅"),
    ) + foods("🥬", "Цветная капуста", "Белокочанная капуста", "Брюссельская капуста", "Свёкла", "Пастернак", "Стручковая фасоль")),
    FoodCategory("Фрукты", listOf(
        FoodProduct("Яблоко", "🍎"), FoodProduct("Груша", "🍐"), FoodProduct("Банан", "🍌"),
        FoodProduct("Персик", "🍑"), FoodProduct("Абрикос", "🍑"), FoodProduct("Нектарин", "🍑"),
        FoodProduct("Слива", "🟣"), FoodProduct("Авокадо", "🥑"), FoodProduct("Манго", "🥭"),
        FoodProduct("Киви", "🥝"), FoodProduct("Апельсин", "🍊"), FoodProduct("Мандарин", "🍊"),
        FoodProduct("Дыня", "🍈"), FoodProduct("Арбуз", "🍉"), FoodProduct("Виноград", "🍇"),
        FoodProduct("Хурма", "🍊"), FoodProduct("Айва", "🍐"),
    )),
    FoodCategory("Ягоды", listOf(
        FoodProduct("Голубика", "🫐"), FoodProduct("Черника", "🫐"), FoodProduct("Вишня", "🍒"),
        FoodProduct("Черешня", "🍒"), FoodProduct("Клубника", "🍓"), FoodProduct("Малина", "🫐"),
        FoodProduct("Ежевика", "🫐"), FoodProduct("Чёрная смородина", "🫐"), FoodProduct("Красная смородина", "🔴"),
        FoodProduct("Крыжовник", "🟢"), FoodProduct("Клюква", "🔴"), FoodProduct("Брусника", "🔴"),
    )),
    FoodCategory("Крупы и бобовые",
        foods("🥣", "Овёс", "Гречка", "Пшено", "Ячмень", "Рожь", "Киноа", "Кукурузная крупа") +
            foods("🍚", "Рис") + listOf(
                allergenFood("Пшеница", "🌾", AllergenGroup.WHEAT),
                allergenFood("Тофу", "🫘", AllergenGroup.SOY),
                allergenFood("Соя", "🫘", AllergenGroup.SOY, "Соевые бобы"),
            ) + foods("🫘", "Чечевица", "Красная фасоль", "Белая фасоль", "Нут", "Зелёный горошек", "Маш")),
    FoodCategory("Мясо и яйца",
        foods("🍗", "Курица", "Индейка", "Утка") + foods("🥩", "Телятина", "Говядина", "Кролик", "Свинина", "Баранина") + listOf(
            allergenFood("Куриное яйцо", "🥚", AllergenGroup.EGG, "Яйцо куриное"),
            allergenFood("Перепелиное яйцо", "🥚", AllergenGroup.EGG, "Яйцо перепелиное"),
        )),
    FoodCategory("Рыба и морепродукты",
        listOf("Треска", "Хек", "Минтай", "Лосось", "Форель", "Горбуша", "Судак", "Карп", "Сардина", "Сельдь").map {
            allergenFood(it, "🐟", AllergenGroup.FISH)
        } + listOf(
            allergenFood("Креветка", "🦐", AllergenGroup.CRUSTACEANS, "Креветки"),
            allergenFood("Краб", "🦀", AllergenGroup.CRUSTACEANS),
            allergenFood("Рак", "🦞", AllergenGroup.CRUSTACEANS),
            FoodProduct("Мидия", "🐚", aliases = listOf("Мидии")),
            FoodProduct("Кальмар", "🦑"),
        )),
    FoodCategory("Молочные продукты", listOf(
        allergenFood("Коровье молоко в блюде", "🥛", AllergenGroup.MILK, "Коровье молоко", "Молоко коровье"),
        allergenFood("Натуральный йогурт", "🥛", AllergenGroup.MILK, "Йогурт натуральный"),
        allergenFood("Творог", "🥛", AllergenGroup.MILK),
        allergenFood("Кефир", "🥛", AllergenGroup.MILK),
        allergenFood("Сыр", "🧀", AllergenGroup.MILK),
        allergenFood("Сливочное масло", "🧈", AllergenGroup.MILK, "Масло сливочное"),
    )),
    FoodCategory("Орехи и семена", listOf(
        allergenFood("Арахис", "🥜", AllergenGroup.PEANUT, "Арахисовая паста"),
        allergenFood("Кунжут", "🌱", AllergenGroup.SESAME, "Тахини", "Тхина"),
    ) + listOf("Миндаль", "Грецкий орех", "Кешью", "Фундук", "Фисташка", "Пекан", "Бразильский орех", "Макадамия").map {
        allergenFood(it, "🌰", AllergenGroup.TREE_NUTS)
    } + foods("🌻", "Тыквенное семя", "Подсолнечное семя", "Лён")),
    FoodCategory("Зелень и специи",
        foods("🌿", "Укроп", "Петрушка", "Базилик", "Кинза", "Шпинат", "Мята", "Розмарин", "Тимьян", "Орегано", "Лавровый лист") +
            foods("🫚", "Имбирь", "Куркума") + foods("🫙", "Корица", "Сладкая паприка", "Мускатный орех") + foods("🧄", "Чеснок")),
    FoodCategory("Растительные масла", foods("🫒", "Оливковое масло", "Подсолнечное масло", "Рапсовое масло")),
)

private val whitespace = Regex("\\s+")
private fun normalizedFood(name: String) = name.trim().replace(whitespace, " ").lowercase(Locale.ROOT).replace('ё', 'е')

private val catalogueByName = foodCatalogue.flatMap(FoodCategory::products).flatMap { product ->
    (listOf(product.name) + product.aliases).map { normalizedFood(it) to product }
}.toMap()

internal fun matchingProduct(name: String) = catalogueByName[normalizedFood(name)]
internal fun foodProductKey(name: String): String = normalizedFood(matchingProduct(name)?.name ?: name)

internal fun matchesCatalogueQuery(product: FoodProduct, query: String): Boolean {
    val term = normalizedFood(query)
    return normalizedFood(product.name).contains(term) || product.aliases.any { normalizedFood(it).contains(term) }
}
