package ru.babycheck

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun MedicalRecordEditor(
    edit: MedicalEdit,
    today: LocalDate,
    saving: Boolean,
    dismiss: () -> Unit,
    save: (MedicalRecord) -> Unit,
) {
    val context = LocalContext.current
    val item = edit.record
    val visit = item.kind == MEDICAL_VISIT
    var takingPhotos by remember { mutableStateOf(false) }
    val blocked = takingPhotos || saving
    val values = item.values.filter { it.result.isNotBlank() }.map {
        LabValue(it.name.trim(), it.result.trim(), it.unit.trim())
    }

    AlertDialog(
        onDismissRequest = { if (!blocked) dismiss() },
        title = { Text(if (visit) (if (edit.existing) "Изменить визит" else "Записать визит")
                else (if (edit.existing) "Изменить анализ" else "Записать анализ")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MedicalTitleChoices(if (visit) "Выбрать специалиста" else "Выбрать исследование",
                    if (visit) medicalSpecialists else medicalTestNames, enabled = !blocked) { selected ->
                    val suggestsBlood = selected == BLOOD_COUNT || selected == "Биохимический анализ крови"
                    edit.record = edit.record.copy(
                        title = selected,
                        blood = !visit && suggestsBlood,
                        values = if (selected == BLOOD_COUNT && item.values.isEmpty()) bloodCountTemplate else item.values,
                    )
                }
                OutlinedTextField(item.title, { edit.record = edit.record.copy(title = it.take(250)) },
                    label = { Text(if (visit) "Специалист" else "Название исследования") }, enabled = !blocked, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = {
                    val day = LocalDate.parse(edit.record.day)
                    DatePickerDialog(context, { _, y, m, d ->
                        edit.record = edit.record.copy(day = LocalDate.of(y, m + 1, d).toString())
                    }, day.year, day.monthValue - 1, day.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                }, enabled = !blocked) {
                    val label = when {
                        visit -> "Дата визита"
                        item.blood -> "Дата забора крови"
                        else -> "Дата исследования"
                    }
                    Text("$label · ${LocalDate.parse(item.day).format(medicalDate)}")
                }
                OutlinedTextField(item.provider, { edit.record = edit.record.copy(provider = it.take(250)) },
                    label = { Text(if (visit) "Имя врача или клиника" else "Лаборатория или клиника") },
                    enabled = !blocked, modifier = Modifier.fillMaxWidth())
                if (!visit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(item.blood, { edit.record = edit.record.copy(blood = it) }, enabled = !blocked)
                        Text("Отметить забор крови")
                    }
                }
                MedicalPhotoEditor(edit, saving, working = { takingPhotos = it })
                OutlinedTextField(item.conclusion, { edit.record = edit.record.copy(conclusion = it.take(8000)) },
                    label = { Text("Заключение") }, enabled = !blocked, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(item.recommendations, { edit.record = edit.record.copy(recommendations = it.take(8000)) },
                    label = { Text("Назначения и уход") }, enabled = !blocked, modifier = Modifier.fillMaxWidth())
                if (!visit) MedicalValueEditor(edit, !blocked)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !blocked && item.title.isNotBlank() && LocalDate.parse(item.day) <= today && values.all { it.name.isNotBlank() },
                onClick = {
                    save(item.copy(title = item.title.trim(), provider = item.provider.trim(), conclusion = item.conclusion.trim(),
                        recommendations = item.recommendations.trim(), values = if (visit) emptyList() else values))
                },
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !blocked) { Text("Отмена") } },
    )
}

@Composable
private fun MedicalTitleChoices(label: String, choices: List<String>, enabled: Boolean, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, enabled = enabled) { Text(label) }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            choices.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { select(option); open = false })
            }
        }
    }
}

@Composable
private fun MedicalValueEditor(edit: MedicalEdit, enabled: Boolean) {
    val values = edit.record.values
    Text("Показатели", style = MaterialTheme.typography.titleMedium)
    values.forEachIndexed { index, value ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                fun change(update: LabValue) {
                    edit.record = edit.record.copy(values = edit.record.values.toMutableList().apply { set(index, update) })
                }
                OutlinedTextField(value.name, { change(value.copy(name = it.take(100))) }, label = { Text("Показатель") },
                    singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value.result, { change(value.copy(result = it.take(100))) }, label = { Text("Результат") },
                        singleLine = true, enabled = enabled, modifier = Modifier.weight(1f))
                    OutlinedTextField(value.unit, { change(value.copy(unit = it.take(50))) }, label = { Text("Единица") },
                        singleLine = true, enabled = enabled, modifier = Modifier.weight(1f))
                }
                TextButton(onClick = {
                    edit.record = edit.record.copy(values = edit.record.values.filterIndexed { position, _ -> position != index })
                }, enabled = enabled) { Text("Убрать показатель") }
            }
        }
    }
    TextButton(onClick = {
        edit.record = edit.record.copy(values = edit.record.values + LabValue("", ""))
    }, enabled = enabled && values.size < 40) { Text("Добавить показатель") }
}
