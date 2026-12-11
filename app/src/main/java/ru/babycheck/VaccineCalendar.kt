package ru.babycheck

import java.time.LocalDate

internal data class VaccineDose(
    val key: String,
    val title: String,
    val age: String,
    val months: Long? = null,
    val days: Long = 0,
    val hepatitisRiskGroup: Boolean? = null,
) {
    val recordId: String get() = "$VACCINE_ID_PREFIX$key"
    fun plannedDate(birth: LocalDate?): LocalDate? = months?.let { birth?.plusMonths(it)?.plusDays(days) }
}

// Childhood entries from Annex 1 to Order 1122н (06.12.2021). For a range, the date is its beginning.
internal val nationalVaccineDoses = listOf(
    VaccineDose("hb1", "Гепатит B · 1-я доза", "Первые 24 часа", 0),
    VaccineDose("tb1", "Туберкулёз · вакцинация", "3–7-й день жизни", 0, 3),
    VaccineDose("hb2", "Гепатит B · 2-я доза", "1 месяц", 1),
    VaccineDose("pcv1", "Пневмококковая инфекция · 1-я доза", "2 месяца", 2),
    VaccineDose("hb-risk3", "Гепатит B · 3-я доза для групп риска", "2 месяца · по показаниям", 2, hepatitisRiskGroup = true),
    VaccineDose("dtp1", "Дифтерия, коклюш, столбняк · 1-я доза", "3 месяца", 3),
    VaccineDose("polio1", "Полиомиелит · 1-я доза", "3 месяца", 3),
    VaccineDose("hib1", "Гемофильная инфекция типа b · 1-я доза", "3 месяца", 3),
    VaccineDose("dtp2", "Дифтерия, коклюш, столбняк · 2-я доза", "4,5 месяца", 4, 15),
    VaccineDose("polio2", "Полиомиелит · 2-я доза", "4,5 месяца", 4, 15),
    VaccineDose("hib2", "Гемофильная инфекция типа b · 2-я доза", "4,5 месяца", 4, 15),
    VaccineDose("pcv2", "Пневмококковая инфекция · 2-я доза", "4,5 месяца", 4, 15),
    VaccineDose("dtp3", "Дифтерия, коклюш, столбняк · 3-я доза", "6 месяцев", 6),
    VaccineDose("polio3", "Полиомиелит · 3-я доза", "6 месяцев", 6),
    VaccineDose("hib3", "Гемофильная инфекция типа b · 3-я доза", "6 месяцев", 6),
    VaccineDose("hb3", "Гепатит B · 3-я доза по общей схеме", "6 месяцев", 6, hepatitisRiskGroup = false),
    VaccineDose("mmr1", "Корь, краснуха, паротит · вакцинация", "12 месяцев", 12),
    VaccineDose("hb-risk4", "Гепатит B · 4-я доза для групп риска", "12 месяцев · по показаниям", 12, hepatitisRiskGroup = true),
    VaccineDose("pcv-r", "Пневмококковая инфекция · ревакцинация", "15 месяцев", 15),
    VaccineDose("dtp-r", "Дифтерия, коклюш, столбняк · ревакцинация", "18 месяцев", 18),
    VaccineDose("polio-r1", "Полиомиелит · 1-я ревакцинация", "18 месяцев", 18),
    VaccineDose("hib-r", "Гемофильная инфекция типа b · ревакцинация", "18 месяцев", 18),
    VaccineDose("polio-r2", "Полиомиелит · 2-я ревакцинация", "20 месяцев", 20),
    VaccineDose("mmr-r", "Корь, краснуха, паротит · ревакцинация", "6 лет", 72),
    VaccineDose("polio-r3", "Полиомиелит · 3-я ревакцинация", "6 лет", 72),
    VaccineDose("dt-r2", "Дифтерия, столбняк · 2-я ревакцинация", "6–7 лет", 72),
    VaccineDose("tb-r", "Туберкулёз · ревакцинация", "6–7 лет · по показаниям", 72),
    VaccineDose("dt-r3", "Дифтерия, столбняк · 3-я ревакцинация", "14 лет", 168),
)

internal val optionalVaccineDoses = listOf(
    VaccineDose("rota1", "Ротавирусная инфекция · 1-я доза", "Обсудите в первые месяцы жизни"),
    VaccineDose("rota2", "Ротавирусная инфекция · 2-я доза", "Срок по инструкции препарата"),
    VaccineDose("rota3", "Ротавирусная инфекция · 3-я доза", "Если предусмотрена схемой препарата"),
    VaccineDose("varicella", "Ветряная оспа", "Обсудите после года"),
    VaccineDose("hep-a", "Гепатит A", "Возраст и показания уточняются на приёме"),
    VaccineDose("men", "Менингококковая инфекция", "Возраст и показания зависят от препарата"),
    VaccineDose("hpv", "Вирус папилломы человека (ВПЧ)", "Обсудите в школьном возрасте"),
)
