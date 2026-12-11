package ru.babycheck

internal const val TEMPERATURE = "Температура"
internal const val SYMPTOM = "Симптом"
internal const val MEDICINE_GIVEN = "Данное лекарство" // Stored in diary records and backups.
internal val wellbeingKinds = listOf(TEMPERATURE, SYMPTOM, MEDICINE_GIVEN)

internal fun eventKindLabel(kind: String): String = if (kind == MEDICINE_GIVEN) "Прием лекарства" else kind

internal fun validTemperature(value: Double?): Boolean = value != null && value in 20.0..50.0
