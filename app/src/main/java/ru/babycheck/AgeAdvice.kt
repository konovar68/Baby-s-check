package ru.babycheck

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

internal data class AdviceSource(val label: String, val url: String)

private val feedingWho = AdviceSource("ВОЗ · Кормление и прикорм", "https://www.who.int/ru/news-room/fact-sheets/detail/infant-and-young-child-feeding")
private val feedingCues = AdviceSource("CDC · Признаки голода и насыщения", "https://www.cdc.gov/infant-toddler-nutrition/mealtime/signs-your-child-is-hungry-or-full.html")
private val feedingReadiness = AdviceSource("CDC · Начало прикорма", "https://www.cdc.gov/infant-toddler-nutrition/foods-and-drinks/when-what-and-how-to-introduce-solid-foods.html")
private val feedingNhs = AdviceSource("NHS · Питание детей", "https://www.nhs.uk/baby/weaning-and-feeding/what-to-feed-young-children/")
private val schoolMeals = AdviceSource("Американская академия педиатрии · Питание в школе", "https://www.healthychildren.org/english/healthy-living/nutrition/pages/snacks-and-sugary-foods-in-school-aap-policy-explained.aspx")
private val teenMeals = AdviceSource("Американская академия педиатрии · Питание подростков", "https://www.healthychildren.org/English/ages-stages/teen/nutrition/Pages/Food-Faux-Pas-of-Adolescence.aspx")
internal val sleepDurationSource = AdviceSource("CDC · Продолжительность сна", "https://www.cdc.gov/sleep/about/index.html")
private val safeSleep = AdviceSource("Американская академия педиатрии · Безопасный сон", "https://www.healthychildren.org/English/ages-stages/baby/sleep/pages/a-parents-guide-to-safe-sleep.aspx")
private val bedtimeRoutine = AdviceSource("Американская академия педиатрии · Ритуал перед сном", "https://www.healthychildren.org/English/healthy-living/oral-health/Pages/Brush-Book-Bed.aspx")

internal data class AgeAdvice(
    val sleepHours: IntRange,
    val includesNaps: Boolean,
    val feeding: String,
    val feedingSources: List<AdviceSource>,
    val sleep: String,
    val sleepSource: AdviceSource,
)

internal fun ageInMonths(birthday: String, today: LocalDate): Long? {
    val birth = try {
        LocalDate.parse(birthday)
    } catch (_: DateTimeParseException) {
        return null
    }
    if (birth.isAfter(today)) return null
    val months = ChronoUnit.MONTHS.between(YearMonth.from(birth), YearMonth.from(today))
    return if (today.isBefore(birth.plusMonths(months))) months - 1 else months
}

internal fun adviceForAge(months: Long): AgeAdvice? {
    val hours = when (months) {
        in 0..3 -> 14..17
        in 4..11 -> 12..16
        in 12..35 -> 11..14
        in 36..71 -> 10..13
        in 72..155 -> 9..12
        in 156..215 -> 8..10
        else -> return null
    }
    val (feeding, feedingSources) = when (months) {
        in 0..5 -> "Предлагайте грудь или бутылочку, когда ребёнок ищет её, причмокивает или тянет руки ко рту. Если ребёнок отворачивается или закрывает рот, дайте ему закончить кормление." to listOf(feedingCues)
        in 6..8 -> "Примерно в шесть месяцев, когда ребёнок готов, начинайте прикорм с небольших порций мягкой пищи. Продолжайте кормить грудным молоком или детской смесью." to listOf(feedingWho, feedingReadiness)
        in 9..11 -> "Предлагайте разные продукты и постепенно знакомьте ребёнка с более плотной текстурой. Грудное молоко или детская смесь остаются важной частью питания." to listOf(feedingWho, feedingReadiness)
        in 12..23 -> "Предлагайте разнообразные семейные блюда, приготовленные в безопасной для ребёнка форме. Пусть ребёнок решает, сколько съесть, по своему аппетиту." to listOf(feedingWho, feedingCues)
        in 24..71 -> "Предлагайте воду и разнообразные продукты в течение дня. Включайте в меню овощи и фрукты, крупы и другие крахмалистые продукты, а также источники белка." to listOf(feedingNhs)
        in 72..155 -> "Для школьного перекуса можно взять фрукт и бутылку воды. Если ребёнок обедает в школе, обсудите с ним, какие блюда он может выбрать." to listOf(schoolMeals)
        else -> "Помогите подростку подобрать завтрак, который удобно съесть перед школой. Если утром мало времени, приготовьте его вместе накануне." to listOf(teenMeals)
    }
    val (sleep, sleepSource) = when (months) {
        in 0..11 -> "Укладывайте ребёнка на спину на ровный твёрдый матрас. Оставляйте место сна свободным от подушек, одеял и мягких игрушек." to safeSleep
        in 12..71 -> "Попробуйте повторять один спокойный ритуал каждый вечер. Например, почистить зубы, прочитать книжку и лечь спать примерно в одно время." to bedtimeRoutine
        else -> "Старайтесь придерживаться постоянного времени подъёма и отбоя. Выключайте экраны хотя бы за полчаса до сна." to sleepDurationSource
    }
    return AgeAdvice(hours, months < 72, feeding, feedingSources, sleep, sleepSource)
}
