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
    MOLLUSKS("Моллюски", "🐚"),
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
        FoodProduct("Пекинская капуста", "🥬", aliases = listOf("Пекинка", "Петсай", "Пекинскую капусту")),
        FoodProduct("Пак-чой", "🥬", aliases = listOf("Бок-чой", "Пакчой")),
    ) + foods("🥬", "Цветная капуста", "Белокочанная капуста", "Брюссельская капуста", "Краснокочанная капуста",
        "Савойская капуста", "Кольраби", "Кейл", "Свёкла", "Пастернак", "Стручковая фасоль", "Репа", "Брюква",
        "Дайкон", "Редис", "Лук-порей", "Фенхель", "Спаржа", "Артишок", "Топинамбур")),
    FoodCategory("Фрукты", listOf(
        FoodProduct("Яблоко", "🍎"), FoodProduct("Груша", "🍐"), FoodProduct("Банан", "🍌"),
        FoodProduct("Персик", "🍑"), FoodProduct("Абрикос", "🍑"), FoodProduct("Нектарин", "🍑"),
        FoodProduct("Слива", "🟣"), FoodProduct("Апельсин", "🍊"), FoodProduct("Мандарин", "🍊"),
        FoodProduct("Дыня", "🍈"), FoodProduct("Арбуз", "🍉"), FoodProduct("Виноград", "🍇"),
        FoodProduct("Хурма", "🍊"), FoodProduct("Айва", "🍐"), FoodProduct("Алыча", "🟣"),
        FoodProduct("Лимон", "🍋"), FoodProduct("Лайм", "🍋"), FoodProduct("Грейпфрут", "🍊"),
        FoodProduct("Гранат", "🔴"), FoodProduct("Инжир", "🟣"),
    )),
    FoodCategory("Экзотические фрукты", listOf(
        FoodProduct("Авокадо", "🥑"), FoodProduct("Манго", "🥭"), FoodProduct("Киви", "🥝"),
        FoodProduct("Ананас", "🍍"), FoodProduct("Папайя", "🍈"), FoodProduct("Маракуйя", "🟣"),
        FoodProduct("Гуава", "🍈"), FoodProduct("Личи", "🍒"), FoodProduct("Помело", "🍊"),
        FoodProduct("Кокос", "🥥"), FoodProduct("Фейхоа", "🟢"), FoodProduct("Карамбола", "⭐"),
        FoodProduct("Питахайя", "🐉", aliases = listOf("Питайя", "Драконий фрукт")),
        FoodProduct("Рамбутан", "🍒"), FoodProduct("Мангостин", "🟣"), FoodProduct("Лонган", "🍈"),
        FoodProduct("Джекфрут", "🍈"), FoodProduct("Мушмула", "🍊"),
    )),
    FoodCategory("Ягоды", listOf(
        FoodProduct("Голубика", "🫐"), FoodProduct("Черника", "🫐"), FoodProduct("Вишня", "🍒"),
        FoodProduct("Черешня", "🍒"), FoodProduct("Клубника", "🍓"), FoodProduct("Малина", "🫐"),
        FoodProduct("Ежевика", "🫐"), FoodProduct("Чёрная смородина", "🫐"), FoodProduct("Красная смородина", "🔴"),
        FoodProduct("Крыжовник", "🟢"), FoodProduct("Клюква", "🔴"), FoodProduct("Брусника", "🔴"),
        FoodProduct("Облепиха", "🟠"), FoodProduct("Шелковица", "🫐"), FoodProduct("Жимолость", "🫐"),
    )),
    FoodCategory("Крупы и бобовые",
        foods("🥣", "Овёс", "Гречка", "Пшено", "Ячмень", "Рожь", "Киноа", "Кукурузная крупа") +
            foods("🍚", "Рис") + listOf(
                allergenFood("Пшеница", "🌾", AllergenGroup.WHEAT),
                allergenFood("Тофу", "🫘", AllergenGroup.SOY),
                allergenFood("Соя", "🫘", AllergenGroup.SOY, "Соевые бобы"),
            ) + foods("🫘", "Чечевица", "Красная фасоль", "Белая фасоль", "Нут", "Зелёный горошек", "Маш")),
    FoodCategory("Мясо",
        foods("🍗", "Курица", "Индейка", "Утка") + foods("🥩", "Телятина", "Говядина", "Кролик", "Свинина", "Баранина")),
    FoodCategory("Яйца", listOf(
        allergenFood("Куриное яйцо", "🥚", AllergenGroup.EGG, "Яйцо куриное", "Куриные яйца", "Яйцо", "Яйца"),
        allergenFood("Перепелиное яйцо", "🥚", AllergenGroup.EGG, "Яйцо перепелиное", "Перепелиные яйца"),
        allergenFood("Утиное яйцо", "🥚", AllergenGroup.EGG, "Утиные яйца"),
        allergenFood("Гусиное яйцо", "🥚", AllergenGroup.EGG, "Гусиные яйца"),
    )),
    FoodCategory("Рыба", listOf(
        allergenFood("Лосось", "🐟", AllergenGroup.FISH, "Сёмга", "Атлантический лосось"),
        allergenFood("Камбала", "🐟", AllergenGroup.FISH, "Камбалы"),
        allergenFood("Дорада", "🐟", AllergenGroup.FISH, "Дорадо"),
        allergenFood("Сибас", "🐟", AllergenGroup.FISH, "Лаврак"),
        allergenFood("Сельдь", "🐟", AllergenGroup.FISH, "Селёдка"),
    ) + listOf(
        "Треска", "Хек", "Минтай", "Форель", "Горбуша", "Кета", "Нерка", "Кижуч", "Голец", "Судак", "Карп",
        "Сардина", "Палтус", "Пикша", "Сайда", "Навага", "Скумбрия", "Анчоус", "Сайра", "Сом", "Щука", "Карась",
        "Морской окунь", "Речной окунь", "Тилапия", "Мойва", "Корюшка", "Тунец",
    ).map {
        allergenFood(it, "🐟", AllergenGroup.FISH)
    }),
    FoodCategory("Морепродукты", listOf(
        allergenFood("Креветка", "🦐", AllergenGroup.CRUSTACEANS, "Креветки"),
        allergenFood("Краб", "🦀", AllergenGroup.CRUSTACEANS, "Крабы"),
        allergenFood("Рак", "🦞", AllergenGroup.CRUSTACEANS, "Раки", "Речной рак"),
        allergenFood("Омар", "🦞", AllergenGroup.CRUSTACEANS, "Лобстер"),
        allergenFood("Лангуст", "🦞", AllergenGroup.CRUSTACEANS),
        allergenFood("Лангустин", "🦐", AllergenGroup.CRUSTACEANS, "Лангустины"),
        allergenFood("Мидия", "🐚", AllergenGroup.MOLLUSKS, "Мидии"),
        allergenFood("Кальмар", "🦑", AllergenGroup.MOLLUSKS, "Кальмары"),
        allergenFood("Морской гребешок", "🐚", AllergenGroup.MOLLUSKS, "Гребешки"),
        allergenFood("Осьминог", "🐙", AllergenGroup.MOLLUSKS, "Осьминоги"),
        allergenFood("Устрица", "🦪", AllergenGroup.MOLLUSKS, "Устрицы"),
        allergenFood("Каракатица", "🦑", AllergenGroup.MOLLUSKS, "Каракатицы"),
        allergenFood("Вонголе", "🐚", AllergenGroup.MOLLUSKS, "Венерка"),
        allergenFood("Рапан", "🐚", AllergenGroup.MOLLUSKS, "Рапаны"),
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
        allergenFood("Арахис", "🥜", AllergenGroup.PEANUT, "Арахисовая паста", "Земляной орех"),
        allergenFood("Кунжут", "🌱", AllergenGroup.SESAME, "Тахини", "Тхина"),
        allergenFood("Миндаль", "🌰", AllergenGroup.TREE_NUTS, "Миндальные орехи"),
        allergenFood("Грецкий орех", "🌰", AllergenGroup.TREE_NUTS, "Грецкие орехи"),
        allergenFood("Кешью", "🌰", AllergenGroup.TREE_NUTS),
        allergenFood("Фундук", "🌰", AllergenGroup.TREE_NUTS, "Лесной орех", "Лесные орехи", "Лещина"),
        allergenFood("Фисташка", "🌰", AllergenGroup.TREE_NUTS, "Фисташки"),
        allergenFood("Пекан", "🌰", AllergenGroup.TREE_NUTS),
        allergenFood("Бразильский орех", "🌰", AllergenGroup.TREE_NUTS, "Бразильские орехи"),
        allergenFood("Макадамия", "🌰", AllergenGroup.TREE_NUTS),
        allergenFood("Кедровый орех", "🌰", AllergenGroup.TREE_NUTS, "Кедровые орехи"),
    ) + foods("🌻", "Тыквенное семя", "Подсолнечное семя", "Лён", "Чиа", "Конопляное семя")),
    FoodCategory("Зелень и специи",
        foods("🌿", "Укроп", "Петрушка", "Базилик", "Кинза", "Шпинат", "Мята", "Розмарин", "Тимьян", "Орегано", "Лавровый лист") +
            foods("🫚", "Имбирь", "Куркума") + foods("🫙", "Корица", "Сладкая паприка", "Мускатный орех") + foods("🧄", "Чеснок")),
    FoodCategory("Растительные масла", foods("🫒", "Оливковое масло", "Подсолнечное масло", "Рапсовое масло")),
)

private val whitespace = Regex("\\s+")
internal fun normalizedFood(name: String) = name.trim().replace(whitespace, " ").lowercase(Locale.ROOT).replace('ё', 'е')

private val catalogueByName = foodCatalogue.flatMap(FoodCategory::products).flatMap { product ->
    (listOf(product.name) + product.aliases).map { normalizedFood(it) to product }
}.toMap()

internal fun matchingProduct(name: String) = catalogueByName[normalizedFood(name)]
internal fun foodProductKey(name: String): String = normalizedFood(matchingProduct(name)?.name ?: name)

internal fun matchesCatalogueQuery(name: String, query: String): Boolean {
    val searchable = normalizedFood(name)
    return normalizedFood(query).split(' ').all { it in searchable }
}

internal fun matchesCatalogueQuery(product: FoodProduct, query: String): Boolean =
    matchesCatalogueQuery(product.name, query) || product.aliases.any { matchesCatalogueQuery(it, query) }
