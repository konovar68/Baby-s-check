package ru.babycheck

internal val medicalSpecialists = listOf(
    "Педиатр", "Офтальмолог", "Невролог", "ЛОР", "Детский хирург", "Ортопед", "Дерматолог",
    "Аллерголог", "Гастроэнтеролог", "Кардиолог", "Стоматолог", "Неонатолог", "Другой специалист",
)

internal const val BLOOD_COUNT = "Общий анализ крови"
internal val medicalTestNames = listOf(BLOOD_COUNT, "Биохимический анализ крови", "Общий анализ мочи", "Копрограмма", "УЗИ", "Другое исследование")

private data class BloodField(val name: String, val identifiers: String, val units: String)
private val bloodFields = listOf(
    BloodField("Гемоглобин", "гемоглобин|HGB|Hb", "г\\s*/\\s*л|г\\s*/\\s*дл|g/d[lL]|g/[lL]"),
    BloodField("Эритроциты", "эритроциты|RBC", "[×xх*]?\\s*10\\s*(?:\\^12|¹²)\\s*/\\s*[лlL]"),
    BloodField("Лейкоциты", "лейкоциты|WBC", "[×xх*]?\\s*10\\s*(?:\\^9|⁹)\\s*/\\s*[лlL]"),
    BloodField("Тромбоциты", "тромбоциты|PLT", "[×xх*]?\\s*10\\s*(?:\\^9|⁹)\\s*/\\s*[лlL]"),
    BloodField("Гематокрит", "гематокрит|HCT", "%"),
    BloodField("MCV", "MCV", "фл|f[lL]"),
    BloodField("СОЭ", "СОЭ|ESR", "мм\\s*/\\s*ч|mm/h"),
)

internal val bloodCountTemplate = bloodFields.map { LabValue(it.name, "") }

internal data class MedicalScanDraft(
    val specialist: String? = null,
    val conclusion: String = "",
    val recommendations: String = "",
    val values: List<LabValue> = emptyList(),
)

private val sectionHeading = Regex(
    "(?imu)^[ \\t]*(заключение(?: врача)?|диагноз|рекомендации(?: врача)?|назначения(?: врача)?)[ \\t]*(?:[:—–-][ \\t]*|$)",
)
private val specialistLine = Regex("(?imu)^[ \\t]*(?:врач|специальность)[ \\t]*:[ \\t]*([^\\r\\n]+)")

internal fun medicalScanDraft(text: String, kind: String): MedicalScanDraft {
    val sections = sectionHeading.findAll(text).toList()
    val conclusion = mutableListOf<String>()
    val recommendations = mutableListOf<String>()
    sections.forEachIndexed { index, heading ->
        val end = sections.getOrNull(index + 1)?.range?.first ?: text.length
        val body = text.substring(heading.range.last + 1, end).trim()
        if (body.isNotEmpty()) {
            if (heading.groupValues[1].startsWith("заключение", ignoreCase = true) ||
                heading.groupValues[1].equals("диагноз", ignoreCase = true)
            ) conclusion.add(body) else recommendations.add(body)
        }
    }
    val namedSpecialist = if (kind == MEDICAL_VISIT) specialistLine.find(text)?.groupValues?.get(1)?.trim() else null
    val specialist = medicalSpecialists.firstOrNull { it.equals(namedSpecialist, ignoreCase = true) }
    val values = if (kind == MEDICAL_TEST) bloodFields.mapNotNull { field ->
        val line = Regex("(?iu)^[ \\t]*(?:${field.identifiers})(?:[ \\t]+\\([A-Z]+\\))?[ \\t:]+([<>]?[0-9]+(?:[.,][0-9]+)?)[ \\t]+(${field.units})[ \\t]*$")
        text.lineSequence().mapNotNull { row -> line.matchEntire(row) }.singleOrNull()?.let { match ->
            LabValue(field.name, match.groupValues[1], match.groupValues[2])
        }
    } else emptyList()
    return MedicalScanDraft(specialist, conclusion.joinToString("\n\n").take(8000),
        recommendations.joinToString("\n\n").take(8000), values)
}
