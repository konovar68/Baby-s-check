package ru.babycheck

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private const val ADD_BAND = -1

@Composable
internal fun MedicineEditor(item: MedicineItem, today: LocalDate, dismiss: () -> Unit, save: (MedicineItem) -> Unit) {
    val context = LocalContext.current
    val initial = item.instructions
    var name by rememberSaveable { mutableStateOf(item.name) }
    var ingredient by rememberSaveable { mutableStateOf(item.ingredient) }
    var form by rememberSaveable { mutableStateOf(item.form) }
    var expiry by rememberSaveable { mutableStateOf(item.expiresOn) }
    var note by rememberSaveable { mutableStateOf(item.note) }
    var includeInstructions by rememberSaveable { mutableStateOf(initial != null) }
    var source by rememberSaveable { mutableStateOf(initial?.source.orEmpty()) }
    var indication by rememberSaveable { mutableStateOf(initial?.indication.orEmpty()) }
    var strengthMg by rememberSaveable { mutableStateOf(initial?.strengthMg?.medicineText().orEmpty()) }
    var strengthMl by rememberSaveable { mutableStateOf(initial?.strengthMl?.medicineText().orEmpty()) }
    var frequency by rememberSaveable { mutableStateOf(initial?.frequency.orEmpty()) }
    var bands by remember { mutableStateOf(initial?.bands.orEmpty()) }
    var bandIndex by remember { mutableStateOf<Int?>(null) }

    val activeIndex = bandIndex
    if (activeIndex != null) {
        val otherBands = if (activeIndex == ADD_BAND) bands else bands.filterIndexed { index, _ -> index != activeIndex }
        DoseBandEditor(
            band = bands.getOrNull(activeIndex),
            otherBands = otherBands,
            dismiss = { bandIndex = null },
            save = { band ->
                bands = if (activeIndex == ADD_BAND) bands + band
                else bands.toMutableList().apply { set(activeIndex, band) }
                bandIndex = null
            },
            remove = if (activeIndex != ADD_BAND) {
                { bands = otherBands; bandIndex = null }
            } else null,
        )
        return
    }

    val mg = strengthMg.positiveMedicineNumber()
    val ml = strengthMl.positiveMedicineNumber()
    val instructions = if (includeInstructions && mg != null && ml != null) {
        LiquidInstructions(source.trim(), indication.trim(), mg, ml, frequency.trim(), bands)
    } else null
    val valid = name.isNotBlank() &&
        (!includeInstructions || (ingredient.isNotBlank() && form.isNotBlank() && instructions?.isValid() == true))

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (item.name.isBlank()) "Добавить препарат" else "Изменить препарат") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(250) }, label = { Text("Название с упаковки") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ingredient, { ingredient = it.take(250) }, label = { Text("Действующее вещество") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(form, { form = it.take(250) }, label = { Text("Лекарственная форма") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        val date = expiry.takeIf(String::isNotEmpty)?.let(LocalDate::parse) ?: today
                        DatePickerDialog(context, { _, y, m, d -> expiry = LocalDate.of(y, m + 1, d).toString() },
                            date.year, date.monthValue - 1, date.dayOfMonth).show()
                    }) { Text(expiry.takeIf(String::isNotEmpty)?.let { "Годен до ${LocalDate.parse(it).format(kitDate)}" } ?: "Срок годности") }
                    if (expiry.isNotEmpty()) TextButton(onClick = { expiry = "" }) { Text("Очистить") }
                }
                OutlinedTextField(note, { note = it.take(2000) }, label = { Text("Заметка") }, modifier = Modifier.fillMaxWidth())
                FilterChip(includeInstructions, { includeInstructions = !includeInstructions },
                    label = { Text("Данные для расчёта дозы") })
                if (includeInstructions) {
                    Text("Для жидких препаратов внутрь. Перенесите данные из инструкции к вашей упаковке.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(source, { source = it.take(1000) }, label = { Text("Производитель и источник инструкции") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(indication, { indication = it.take(500) }, label = { Text("Для какого применения эта схема") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DoseNumber(strengthMg, { strengthMg = it }, "Мг с упаковки", Modifier.weight(1f))
                        DoseNumber(strengthMl, { strengthMl = it }, "В объёме, мл", Modifier.weight(1f))
                    }
                    OutlinedTextField(frequency, { frequency = it.take(1000) }, label = { Text("Интервал и суточный предел из инструкции") }, modifier = Modifier.fillMaxWidth())
                    bands.forEachIndexed { index, dose ->
                        OutlinedButton(onClick = { bandIndex = index }, modifier = Modifier.fillMaxWidth()) {
                            Text("${dose.minWeightKg.medicineText()}–${dose.maxWeightKg.medicineText()} кг · ${dose.minAgeMonths}–${dose.maxAgeMonthsExclusive} мес")
                        }
                    }
                    TextButton(onClick = { bandIndex = ADD_BAND }, enabled = bands.size < 16) { Text("Добавить диапазон возраста и веса") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                save(item.copy(name = name.trim(), ingredient = ingredient.trim(), form = form.trim(),
                    expiresOn = expiry, note = note.trim(), instructions = instructions))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun DoseBandEditor(
    band: DoseBand?,
    otherBands: List<DoseBand>,
    dismiss: () -> Unit,
    save: (DoseBand) -> Unit,
    remove: (() -> Unit)?,
) {
    var formula by rememberSaveable { mutableStateOf(band?.mgPerKg != null) }
    var minAge by rememberSaveable { mutableStateOf(band?.minAgeMonths?.toString().orEmpty()) }
    var maxAge by rememberSaveable { mutableStateOf(band?.maxAgeMonthsExclusive?.toString().orEmpty()) }
    var minWeight by rememberSaveable { mutableStateOf(band?.minWeightKg?.medicineText().orEmpty()) }
    var maxWeight by rememberSaveable { mutableStateOf(band?.maxWeightKg?.medicineText().orEmpty()) }
    var fixedDose by rememberSaveable { mutableStateOf(band?.fixedMl?.medicineText().orEmpty()) }
    var mgPerKg by rememberSaveable { mutableStateOf(band?.mgPerKg?.medicineText().orEmpty()) }
    var maxSingleMg by rememberSaveable { mutableStateOf(band?.maxSingleMg?.medicineText().orEmpty()) }

    val ageFrom = minAge.takeIf { it.length <= 3 }?.toIntOrNull()
    val ageUntil = maxAge.takeIf { it.length <= 3 }?.toIntOrNull()
    val kgFrom = minWeight.positiveMedicineNumber()
    val kgUntil = maxWeight.positiveMedicineNumber()
    val candidate = if (ageFrom != null && ageUntil != null && kgFrom != null && kgUntil != null) {
        DoseBand(ageFrom, ageUntil, kgFrom, kgUntil, fixedMl = if (formula) null else fixedDose.positiveMedicineNumber(),
            mgPerKg = if (formula) mgPerKg.positiveMedicineNumber() else null,
            maxSingleMg = if (formula) maxSingleMg.positiveMedicineNumber() else null)
    } else null
    val overlap = candidate?.let { dose -> otherBands.any(dose::overlaps) } == true
    val valid = candidate?.isValid() == true && !overlap

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Строка из инструкции") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Используйте строки инструкции с возрастом в месяцах. Верхняя граница возраста исключается, обе границы веса включаются.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DoseNumber(minAge, { minAge = it }, "От, мес.", Modifier.weight(1f), integer = true)
                    DoseNumber(maxAge, { maxAge = it }, "До, мес.", Modifier.weight(1f), integer = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DoseNumber(minWeight, { minWeight = it }, "От, кг", Modifier.weight(1f))
                    DoseNumber(maxWeight, { maxWeight = it }, "До, кг", Modifier.weight(1f))
                }
                FilterChip(!formula, { formula = false }, label = { Text("Готовый объём из таблицы") })
                FilterChip(formula, { formula = true }, label = { Text("Формула из инструкции") })
                if (formula) {
                    DoseNumber(mgPerKg, { mgPerKg = it }, "Разовая доза, мг/кг")
                    DoseNumber(maxSingleMg, { maxSingleMg = it }, "Разовый предел, мг")
                } else {
                    DoseNumber(fixedDose, { fixedDose = it }, "Разовый объём, мл")
                }
                if (overlap) Text("Диапазон пересекается с другой строкой по весу и возрасту.", color = MaterialTheme.colorScheme.error)
                if (remove != null) TextButton(onClick = remove) { Text("Удалить строку") }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { candidate?.let(save) }) { Text("Сохранить строку") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun DoseNumber(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    integer: Boolean = false,
) {
    OutlinedTextField(value, onChange, label = { Text(label) },
        modifier = modifier.fillMaxWidth(), singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal))
}
