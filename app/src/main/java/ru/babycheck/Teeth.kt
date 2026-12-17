package ru.babycheck

import java.time.LocalDate

internal const val CARE_TOOTH = "tooth"
internal const val TOOTH_ID_PREFIX = "tooth-"

internal enum class ToothPair(val upper: Boolean, val position: Int, val nameInPlural: String, val nameInSingular: String, val months: IntRange) {
    LOWER_CENTRAL(false, 1, "центральные резцы", "центральный резец", 6..10),
    UPPER_CENTRAL(true, 1, "центральные резцы", "центральный резец", 8..12),
    UPPER_LATERAL(true, 2, "боковые резцы", "боковой резец", 9..13),
    LOWER_LATERAL(false, 2, "боковые резцы", "боковой резец", 10..16),
    UPPER_FIRST_MOLAR(true, 4, "первые моляры", "первый моляр", 13..19),
    LOWER_FIRST_MOLAR(false, 4, "первые моляры", "первый моляр", 14..18),
    UPPER_CANINE(true, 3, "клыки", "клык", 16..22),
    LOWER_CANINE(false, 3, "клыки", "клык", 17..23),
    LOWER_SECOND_MOLAR(false, 5, "вторые моляры", "второй моляр", 23..31),
    UPPER_SECOND_MOLAR(true, 5, "вторые моляры", "второй моляр", 25..33);

    val label = "${if (upper) "Верхние" else "Нижние"} $nameInPlural"
    val ageRange = "${months.first}–${months.last} мес."
    val teeth = listOf(BabyTooth(this, left = false), BabyTooth(this, left = true))
}

internal data class BabyTooth(val pair: ToothPair, val left: Boolean) {
    val number: Int
        get() {
            val quadrant = if (pair.upper) {
                if (left) 6 else 5
            } else {
                if (left) 7 else 8
            }
            return quadrant * 10 + pair.position
        }
    val id get() = "$TOOTH_ID_PREFIX$number"
    val side get() = if (left) "слева" else "справа"
    val label get() = "${if (pair.upper) "Верхний" else "Нижний"} ${pair.nameInSingular} $side"

    fun record(day: LocalDate) = CareItem(id, CARE_TOOTH, label, day.toString(), done = true)
}

internal val babyTeeth = ToothPair.entries.flatMap { it.teeth }
internal val babyTeethById = babyTeeth.associateBy(BabyTooth::id)

internal fun toothRecords(care: List<CareItem>): Map<String, CareItem> =
    care.filter { it.kind == CARE_TOOTH && it.id in babyTeethById }.associateBy(CareItem::id)

internal fun typicalToothPairs(months: Long, markedIds: Set<String>): List<ToothPair> =
    ToothPair.entries.filter { months in it.months && it.teeth.any { tooth -> tooth.id !in markedIds } }

internal fun nextToothPair(months: Long, markedIds: Set<String>): ToothPair? =
    ToothPair.entries.firstOrNull { it.months.first > months && it.teeth.any { tooth -> tooth.id !in markedIds } }

internal fun toothAgeAtRecord(months: Long, pair: ToothPair): String = when {
    months < pair.months.first -> "$months мес. · раньше указанного диапазона"
    months > pair.months.last -> "$months мес. · позже указанного диапазона"
    else -> "$months мес. · в указанном диапазоне"
}
