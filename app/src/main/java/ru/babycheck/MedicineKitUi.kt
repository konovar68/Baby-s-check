package ru.babycheck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

internal val kitDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
internal fun MedicineKit(
    medicines: List<MedicineItem>,
    weight: RecordedWeight?,
    profile: Profile,
    today: LocalDate,
    busy: Boolean,
    addWeight: () -> Unit,
    save: (MedicineItem) -> Unit,
    delete: (MedicineItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<MedicineItem?>(null) }
    var removing by remember { mutableStateOf<MedicineItem?>(null) }

    LazyColumn(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
        item {
            Text("Аптечка", style = MaterialTheme.typography.titleLarge)
            Text(weight?.let { "Последний вес · ${it.kg.medicineText()} кг · ${diaryTimestamp(it.timestamp)}" } ?: "Вес ребёнка пока не записан")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { editing = MedicineItem(UUID.randomUUID().toString(), "") }, enabled = !busy) {
                    Text("Добавить препарат")
                }
                TextButton(onClick = addWeight, enabled = !busy) { Text("Записать вес") }
            }
            if (medicines.isEmpty()) Text("Добавьте лекарство и данные с его упаковки или из инструкции.")
        }
        items(medicines, key = MedicineItem::id) { item ->
            Card(onClick = { openedId = item.id }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    val subtitle = listOf(item.ingredient, item.form).filter(String::isNotBlank).joinToString(" · ")
                    if (subtitle.isNotBlank()) Text(subtitle)
                    if (item.expiresOn.isNotEmpty()) {
                        val expires = LocalDate.parse(item.expiresOn)
                        Text(
                            if (expires < today) "Срок годности истёк · ${expires.format(kitDate)}" else "Годен до ${expires.format(kitDate)}",
                            color = if (expires < today) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (item.instructions != null) Text("Есть данные для расчёта", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (editing == null && removing == null) {
        medicines.firstOrNull { it.id == openedId }?.let { item ->
            MedicineDetails(item, weight, profile, today, busy,
                edit = { editing = item }, remove = { removing = item }, dismiss = { openedId = null })
        }
    }
    editing?.let { item ->
        key(item.id) {
            MedicineEditor(item, today, dismiss = { editing = null }, save = {
                save(it)
                editing = null
                openedId = it.id
            })
        }
    }
    removing?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text("Удалить препарат?") }, text = { Text(item.name) },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                delete(item)
                removing = null
                openedId = null
            }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun MedicineDetails(
    item: MedicineItem,
    weight: RecordedWeight?,
    profile: Profile,
    today: LocalDate,
    busy: Boolean,
    edit: () -> Unit,
    remove: () -> Unit,
    dismiss: () -> Unit,
) {
    val instructions = item.instructions
    val birth = remember(profile.birthday) {
        profile.birthday.takeIf(String::isNotBlank)?.let(LocalDate::parse)
    }
    val expiration = item.expiresOn.takeIf(String::isNotBlank)?.let(LocalDate::parse)
    val zone = ZoneId.systemDefault()
    val check = remember(instructions, weight, birth, today, zone, expiration) {
        instructions?.let { calculateLiquidDose(it, weight, birth, today, zone, expiration) }
    }
    var confirmed by remember(item, weight, birth, today, zone) { mutableStateOf(false) }
    var showDose by remember(item, weight, birth, today, zone) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(item.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.ingredient.isNotEmpty()) Text(item.ingredient)
                if (item.form.isNotEmpty()) Text(item.form)
                if (expiration != null) Text("Годен до ${expiration.format(kitDate)}")
                if (item.note.isNotEmpty()) Text(item.note)
                if (instructions == null) {
                    Text("Данные инструкции для расчёта можно добавить в карточке препарата.")
                } else {
                    HorizontalDivider()
                    Text("Разовая доза по введённой инструкции", style = MaterialTheme.typography.titleMedium)
                    Text("${instructions.strengthMg.medicineText()} мг в ${instructions.strengthMl.medicineText()} мл")
                    Text("Применение · ${instructions.indication}")
                    Text("Источник · ${instructions.source}")
                    if (weight != null) Text("Вес · ${weight.kg.medicineText()} кг · ${diaryTimestamp(weight.timestamp)}")
                    Text("Интервал и суточный предел · ${instructions.frequency}")
                    when (check) {
                        is DoseCheck.Blocked -> Text(check.message(), color = MaterialTheme.colorScheme.error)
                        is DoseCheck.Dose -> {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .toggleable(confirmed, enabled = !busy, role = Role.Checkbox) {
                                        confirmed = it
                                        showDose = false
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Checkbox(confirmed, onCheckedChange = null, enabled = !busy)
                                Text("Вес актуален. Препарат, концентрация и применение совпадают с инструкцией.")
                            }
                            Button(onClick = { showDose = true }, enabled = confirmed && !busy) {
                                Text("Рассчитать разовую дозу")
                            }
                            if (showDose && confirmed && !busy) {
                                Text("${check.ml.medicineText()} мл за один приём", style = MaterialTheme.typography.headlineSmall)
                                Text("Перед применением проверьте противопоказания и способ измерения в инструкции.")
                            }
                        }
                        null -> Unit
                    }
                }
                TextButton(onClick = remove, enabled = !busy) { Text("Удалить препарат", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Закрыть") } },
        dismissButton = { TextButton(onClick = edit, enabled = !busy) { Text("Изменить") } },
    )
}

private fun DoseCheck.Blocked.message(): String = when (this) {
    DoseCheck.Blocked.MISSING_WEIGHT -> "Для расчёта нужна запись о весе после даты рождения."
    DoseCheck.Blocked.MISSING_BIRTHDAY -> "Укажите дату рождения ребёнка в профиле."
    DoseCheck.Blocked.EXPIRED -> "Срок годности истёк. Расчёт недоступен."
    DoseCheck.Blocked.INVALID_INSTRUCTIONS -> "Проверьте данные инструкции и диапазоны."
    DoseCheck.Blocked.OUTSIDE_RANGE -> "Для этого веса и возраста подходящей строки в сохранённой инструкции нет."
    DoseCheck.Blocked.ABOVE_LIMIT -> "Расчёт превышает разовый предел из инструкции. Сверьте схему с врачом или фармацевтом."
    DoseCheck.Blocked.VOLUME_NOT_EXACT -> "Для этого объёма требуется округление. Уточните способ измерения у фармацевта."
}
