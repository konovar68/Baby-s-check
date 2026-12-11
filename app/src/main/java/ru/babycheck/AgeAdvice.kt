package ru.babycheck

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

internal data class AdviceSource(val label: String, val url: String)

internal data class AdviceTip(val body: String, val sources: List<AdviceSource>)

private val feedingWho = AdviceSource("ВОЗ · Кормление и прикорм", "https://www.who.int/ru/news-room/fact-sheets/detail/infant-and-young-child-feeding")
private val feedingCues = AdviceSource("CDC · Признаки голода и насыщения", "https://www.cdc.gov/infant-toddler-nutrition/mealtime/signs-your-child-is-hungry-or-full.html")
private val feedingReadiness = AdviceSource("CDC · Начало прикорма", "https://www.cdc.gov/infant-toddler-nutrition/foods-and-drinks/when-what-and-how-to-introduce-solid-foods.html")
private val feedingNhs = AdviceSource("NHS · Питание детей", "https://www.nhs.uk/baby/weaning-and-feeding/what-to-feed-young-children/")
private val mealRoutine = AdviceSource("CDC · Режим питания", "https://www.cdc.gov/infant-toddler-nutrition/foods-and-drinks/how-much-and-how-often-to-feed.html")
private val schoolMeals = AdviceSource("Американская академия педиатрии · Питание в школе", "https://www.healthychildren.org/english/healthy-living/nutrition/pages/snacks-and-sugary-foods-in-school-aap-policy-explained.aspx")
private val teenMeals = AdviceSource("Американская академия педиатрии · Питание подростков", "https://www.healthychildren.org/English/ages-stages/teen/nutrition/Pages/Food-Faux-Pas-of-Adolescence.aspx")
private val familyMeals = AdviceSource("Американская академия педиатрии · Семейные привычки", "https://www.healthychildren.org/English/healthy-living/nutrition/Pages/Healthy-Active-Living-for-Families.aspx")
internal val sleepDurationSource = AdviceSource("CDC · Продолжительность сна", "https://www.cdc.gov/sleep/about/index.html")
private val safeSleep = AdviceSource("Американская академия педиатрии · Безопасный сон", "https://www.healthychildren.org/English/ages-stages/baby/sleep/pages/a-parents-guide-to-safe-sleep.aspx")
private val bedtimeRoutine = AdviceSource("Американская академия педиатрии · Ритуал перед сном", "https://www.healthychildren.org/English/healthy-living/oral-health/Pages/Brush-Book-Bed.aspx")

internal data class AgeAdvice(
    val sleepHours: IntRange,
    val includesNaps: Boolean,
    val feeding: AdviceTip,
    val sleep: AdviceTip,
)

private fun tip(body: String, vararg sources: AdviceSource) = AdviceTip(body, sources.toList())

private val milkFeedingTips = listOf(
    tip("Предлагайте грудь или бутылочку, когда ребёнок причмокивает, тянет руки ко рту или поворачивает голову в поисках кормления.", feedingCues),
    tip("Если ребёнок закрывает рот, отворачивает голову или расслабляет руки, дайте ему закончить кормление.", feedingCues),
    tip("Плач может быть поздним признаком голода. Предложите грудь или бутылочку, когда заметите первые сигналы и ребёнок ещё спокоен.", feedingCues),
)

private val firstSolidsTips = listOf(
    tip("Примерно в шесть месяцев, когда ребёнок готов, начинайте прикорм с небольших порций мягкой пищи. Продолжайте кормить грудным молоком или детской смесью.", feedingWho, feedingReadiness),
    tip("Обратите внимание на готовность к прикорму. Ребёнок держит голову, может сидеть с опорой и проглатывает пищу. Эти навыки развиваются постепенно.", feedingReadiness),
    tip("Дайте ребёнку время познакомиться со вкусом новой еды. Если он отворачивается или закрывает рот, сделайте паузу.", feedingWho, feedingCues),
)

private val variedSolidsTips = listOf(
    tip("Постепенно знакомьте ребёнка с более густой пищей и мягкими кусочками, если он уже справляется с такой текстурой. Грудное молоко или детская смесь остаются важной частью питания.", feedingWho, feedingReadiness),
    tip("Чередуйте продукты, например овощи, фрукты, крупы и источники белка. Предлагайте их в текстуре, с которой ребёнок уже справляется.", feedingWho, feedingReadiness),
    tip("Оставляйте ребёнку время поесть в своём темпе. Если он отодвигает еду или закрывает рот, это может быть сигналом сытости.", feedingCues),
)

private val toddlerFeedingTips = listOf(
    tip("Предлагайте разнообразные семейные блюда, приготовленные в безопасной для ребёнка форме. Пусть ребёнок решает, сколько съесть, по своему аппетиту.", feedingWho, feedingCues),
    tip("Попробуйте придерживаться понятного ритма приёмов пищи и перекусов. Знакомое расписание помогает ребёнку знать, когда будет следующая еда.", mealRoutine),
    tip("Когда есть возможность, ешьте вместе. Ребёнок постепенно знакомится с семейными блюдами, когда видит их на общем столе.", feedingWho, familyMeals),
)

private val preschoolFeedingTips = listOf(
    tip("Предлагайте воду и разнообразные продукты в течение дня. Включайте в меню овощи и фрукты, крупы и другие крахмалистые продукты, а также источники белка.", feedingNhs),
    tip("Для перекуса можно предложить фрукт или натуральный йогурт. Держите воду под рукой.", feedingNhs),
    tip("Попробуйте приготовить дома знакомое блюдо и добавить к нему овощи. Этот приём помогает чередовать продукты в семейном меню.", feedingNhs, familyMeals),
)

private val schoolFeedingTips = listOf(
    tip("Для школьного перекуса можно взять фрукт и бутылку воды. Если ребёнок обедает в школе, обсудите с ним, какие блюда он может выбрать.", schoolMeals),
    tip("Если утром мало времени, приготовьте часть завтрака вечером. Можно заранее договориться с ребёнком о простом варианте, который он успеет съесть.", schoolMeals, familyMeals),
    tip("Найдите время для совместного приёма пищи. Можно вместе выбрать блюдо и поручить ребёнку простую часть подготовки.", familyMeals),
)

private val teenFeedingTips = listOf(
    tip("Помогите подростку подобрать завтрак, который удобно съесть перед школой. Если утром мало времени, приготовьте его вместе накануне.", teenMeals),
    tip("Если школьный день длинный, обсудите, какой сытный перекус подросток может взять с собой. Удобно выбрать его и собрать заранее.", teenMeals, schoolMeals),
    tip("Договоритесь о времени совместной еды, которое подходит школьному расписанию. Можно начать с одного приёма пищи, на который удобно собраться вместе.", familyMeals),
)

private val infantSleepTips = listOf(
    tip("На дневной и ночной сон укладывайте ребёнка на спину на ровную твёрдую поверхность, предназначенную для сна.", safeSleep),
    tip("Оставляйте место сна свободным от подушек, одеял и мягких игрушек. Для каждого сна укладывайте ребёнка на спину.", safeSleep),
    tip("Если ребёнок уснул в коляске или автокресле, как только это безопасно и возможно, переложите его на спину на ровную твёрдую поверхность для сна.", safeSleep),
)

private val earlyBedtimeTips = listOf(
    tip("Попробуйте повторять один спокойный ритуал каждый вечер. Например, почистить зубы, прочитать книжку и лечь спать примерно в одно время.", bedtimeRoutine),
    tip("Подберите постоянное время подъёма и укладывания. Знакомая последовательность вечерних дел помогает подготовиться ко сну.", sleepDurationSource, bedtimeRoutine),
    tip("Выключайте экраны хотя бы за полчаса до сна. Вместе выберите спокойное занятие, например почитайте книжку.", sleepDurationSource, bedtimeRoutine),
)

private val schoolBedtimeTips = listOf(
    tip("Старайтесь придерживаться постоянного времени подъёма и отбоя, чтобы ребёнок мог заранее рассчитывать, когда пора готовиться ко сну.", sleepDurationSource),
    tip("Выключайте экраны хотя бы за полчаса до сна. Можно заранее выбрать спокойное занятие, например чтение.", sleepDurationSource),
    tip("Подготовьте спальню ко сну. Уменьшите свет и шум и сделайте комнату комфортно прохладной.", sleepDurationSource),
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

internal fun adviceForAge(months: Long, day: LocalDate, refreshOffset: Long = 0): AgeAdvice? {
    val hours = when (months) {
        in 0..3 -> 14..17
        in 4..11 -> 12..16
        in 12..35 -> 11..14
        in 36..71 -> 10..13
        in 72..155 -> 9..12
        in 156..215 -> 8..10
        else -> return null
    }
    val feeding = when (months) {
        in 0..5 -> milkFeedingTips
        in 6..8 -> firstSolidsTips
        in 9..11 -> variedSolidsTips
        in 12..23 -> toddlerFeedingTips
        in 24..71 -> preschoolFeedingTips
        in 72..155 -> schoolFeedingTips
        else -> teenFeedingTips
    }
    val sleep = when (months) {
        in 0..11 -> infantSleepTips
        in 12..71 -> earlyBedtimeTips
        else -> schoolBedtimeTips
    }
    val rotation = day.toEpochDay() + refreshOffset
    fun select(tips: List<AdviceTip>) = tips[Math.floorMod(rotation, tips.size.toLong()).toInt()]
    return AgeAdvice(hours, months < 72, select(feeding), select(sleep))
}
