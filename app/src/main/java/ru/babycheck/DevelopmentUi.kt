package ru.babycheck

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

private val shortDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
internal fun SkillsScreen(
    care: List<CareItem>, profile: Profile, today: LocalDate, busy: Boolean,
    save: (CareItem) -> Unit, delete: (CareItem) -> Unit, openProfile: () -> Unit, modifier: Modifier,
) {
    val records = remember(care) { care.filter { it.kind == CARE_SKILL }.associateBy { it.id } }
    val months = ageInMonths(profile.birthday, today)
    val current = skillStage(months)
    var age by rememberSaveable(current) { mutableIntStateOf(current) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableStateOf(today) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val stage = milestones.filter { it.months == age }
    val groups = remember(records) { records.values.groupBy { LocalDate.parse(it.day) } }
    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!calendar, { calendar = false }, label = { Text("По возрасту") })
            FilterChip(calendar, { calendar = true }, label = { Text("Календарь · ${records.size}") })
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (calendar) {
                item {
                    MarkedMonthCalendar(day, today, { groups[it].orEmpty().size }) { day = it }
                    Text(day.format(shortDate), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium)
                }
                if (groups[day].isNullOrEmpty()) item {
                    Text("Нет отметок за этот день. Выберите навык во вкладке «По возрасту» и укажите дату.")
                }
                items(groups[day].orEmpty(), key = { it.id }) { record ->
                    SkillHistoryRow(record, busy) { selected = record.id }
                }
                if (records.isNotEmpty()) item { Text("Все достижения", style = MaterialTheme.typography.titleLarge) }
                items(records.values.sortedByDescending { it.day }, key = { "history-${it.id}" }) { record ->
                    SkillHistoryRow(record, busy) { selected = record.id }
                }
            } else {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Lilac.surface), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Уже умеет · ${records.size} из ${milestones.size}", style = MaterialTheme.typography.titleLarge)
                            if (months == null) {
                                TextButton(onClick = openProfile) { Text("Указать дату рождения") }
                            } else {
                                Text("Возраст · $months мес. Выберите период ниже.", color = Lilac.ink)
                            }
                            Text("Возраст — ориентир. У каждого ребёнка свой темп. Если малыш утратил навык или что-то беспокоит, обсудите это с педиатром.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    Column {
                        milestoneAges.chunked(4).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                row.forEach { m ->
                                    FilterChip(m == age, { age = m }, modifier = Modifier.weight(1f),
                                        label = { Text("$m мес.", style = MaterialTheme.typography.labelSmall) })
                                }
                            }
                        }
                    }
                }
                item {
                    Text("К $age мес. · ${stage.count { it.id in records }} из ${stage.size}", style = MaterialTheme.typography.titleMedium)
                }
                items(stage, key = { it.id }) { skill ->
                    val record = records[skill.id]
                    Card(onClick = { selected = skill.id }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = if (record == null) Sky.surface else Mint.surface)) {
                        Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(record != null, onCheckedChange = { selected = skill.id }, enabled = !busy)
                            Text(skill.title, style = MaterialTheme.typography.titleMedium)
                        }
                        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text("Идея для игры", style = MaterialTheme.typography.labelLarge, color = Sky.ink)
                            Text(skill.play)
                            Text(record?.let { "Получилось · " + LocalDate.parse(it.day).format(shortDate) } ?: "Отметить дату",
                                style = MaterialTheme.typography.labelLarge, color = Mint.ink)
                        }
                    }
                }
                item { Text("Возрастные ориентиры · CDC, Learn the Signs. Act Early.", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    milestones.firstOrNull { it.id == selected }?.let { skill ->
        val old = records[skill.id]
        ProgressEditor(old, skill.title, null, today, profile.birthday, { selected = null },
            { date, note -> save(CareItem(skill.id, CARE_SKILL, skill.title, date, note = note, done = true)) }, delete)
    }
}

@Composable
private fun SkillHistoryRow(item: CareItem, busy: Boolean, click: () -> Unit) {
    Card(onClick = click, enabled = !busy, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Mint.surface)) {
        Column(Modifier.padding(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            Text(LocalDate.parse(item.day).format(shortDate), color = Mint.ink)
            if (item.note.isNotEmpty()) Text(item.note)
        }
    }
}

@Composable
internal fun SizesScreen(
    care: List<CareItem>, profile: Profile, today: LocalDate, busy: Boolean,
    save: (CareItem) -> Unit, delete: (CareItem) -> Unit, modifier: Modifier,
) {
    val history = remember(care) { care.filter { it.kind == CARE_SIZE }.sortedByDescending { it.day } }
    var kind by rememberSaveable { mutableStateOf<SizeKind?>(null) }
    var recordId by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf<SizeKind?>(null) }
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Последние замеры", style = MaterialTheme.typography.titleLarge) }
        items(SizeKind.entries, key = { it.name }) { type ->
            val rows = history.filter { it.title == type.name }
            val tint = listOf(Lilac, Peach, Mint, Sky, Rose)[type.ordinal]
            Card(colors = CardDefaults.cardColors(containerColor = tint.surface), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(type.label, style = MaterialTheme.typography.titleMedium)
                    rows.firstOrNull()?.let { last ->
                        Text("${last.note} ${type.unit}".trim(), style = MaterialTheme.typography.headlineSmall, color = tint.ink)
                        Text(LocalDate.parse(last.day).format(shortDate), style = MaterialTheme.typography.bodySmall)
                    }
                    Text(type.hint, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(enabled = !busy, onClick = { recordId = null; kind = type }) { Text("Добавить") }
                        if (rows.isNotEmpty()) TextButton(onClick = { expanded = if (expanded == type) null else type }) {
                            Text(if (expanded == type) "Свернуть" else "История · ${rows.size}")
                        }
                    }
                    if (expanded == type) rows.forEach { item ->
                        TextButton(onClick = { recordId = item.id; kind = type }, enabled = !busy) {
                            Text("${LocalDate.parse(item.day).format(shortDate)} · ${item.note} ${type.unit}  ›")
                        }
                    }
                }
            }
        }
    }
    kind?.let { type ->
        val old = history.firstOrNull { it.id == recordId }
        ProgressEditor(old, type.label, type, today, profile.birthday, { kind = null },
            { date, value ->
                save(CareItem(old?.id ?: "size-${UUID.randomUUID()}", CARE_SIZE, type.name, date, note = value, done = true))
            }, delete, duplicate = { date -> history.any { it.title == type.name && it.day == date && it.id != old?.id } })
    }
}

@Composable
private fun ProgressEditor(
    old: CareItem?, title: String, size: SizeKind?, today: LocalDate, birthday: String, close: () -> Unit,
    save: (String, String) -> Unit, delete: (CareItem) -> Unit, duplicate: (String) -> Boolean = { false },
) {
    val context = LocalContext.current
    var day by rememberSaveable { mutableStateOf(old?.day?.let { LocalDate.parse(it) } ?: today) }
    var value by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val error = when {
        day > today || (birthday.isNotBlank() && day < LocalDate.parse(birthday)) -> "Проверьте дату относительно даты рождения."
        duplicate(day.toString()) -> "Замер за этот день уже есть. Его можно изменить в истории."
        size != null && !size.valid(value.trim()) -> if (size.unit.isEmpty()) "Укажите размер." else "Укажите длину в сантиметрах."
        else -> null
    }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (removing) Text("Удалить отметку за ${day.format(shortDate)}?") else {
                TextButton(onClick = {
                    DatePickerDialog(context, { _, y, m, d -> day = LocalDate.of(y, m + 1, d) },
                        day.year, day.monthValue - 1, day.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show()
                }) { Text("Дата · ${day.format(shortDate)}") }
                OutlinedTextField(value, { value = it.take(if (size == null) 2000 else 32) },
                    singleLine = size != null, label = { Text(when (size?.unit) {
                        null -> "Заметка (необязательно)"
                        "" -> "Размер"
                        else -> "Значение, см"
                    }) }, modifier = Modifier.fillMaxWidth())
                if (error != null && (value.isNotEmpty() || duplicate(day.toString()) || size == null)) Text(error, color = MaterialTheme.colorScheme.error)
                if (old != null) TextButton(onClick = { removing = true }) { Text("Удалить отметку") }
            }
        }
    }, confirmButton = {
        TextButton(enabled = removing || error == null, onClick = {
            if (removing) old?.let(delete) else save(day.toString(), value.trim())
            close()
        }) { Text(if (removing) "Удалить" else "Сохранить") }
    }, dismissButton = { TextButton(onClick = close) { Text("Отмена") } })
}
