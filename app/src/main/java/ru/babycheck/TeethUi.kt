package ru.babycheck

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val toothDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
internal fun TeethScreen(
    care: List<CareItem>, profile: Profile, today: LocalDate, busy: Boolean,
    save: (CareItem) -> Unit, delete: (CareItem) -> Unit, openProfile: () -> Unit, modifier: Modifier = Modifier,
) {
    val records = remember(care) { toothRecords(care) }
    val history = remember(records) { records.values.sortedWith(compareBy(CareItem::day, CareItem::id)) }
    val age = ageInMonths(profile.birthday, today)
    val current = remember(age, records) { age?.let { typicalToothPairs(it, records.keys) }.orEmpty() }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var unmarkId by rememberSaveable { mutableStateOf<String?>(null) }
    var showRanges by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Lilac.surface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DiarySticker(DiaryGlyph.TOOTH, Lilac, Modifier.size(44.dp))
                    Column {
                        Text("Молочные зубы", style = MaterialTheme.typography.titleLarge)
                        Text("Отмечено ${records.size} из ${babyTeeth.size}", color = Lilac.ink)
                    }
                }
                LinearProgressIndicator(
                    progress = { records.size.toFloat() / babyTeeth.size }, modifier = Modifier.fillMaxWidth(),
                    color = Lilac.ink, trackColor = Lilac.sticker,
                )
            }
        }
        Text("Нажмите на зуб, чтобы отметить дату. Галочка показывает, что зуб уже появился.")
        TeethChart(records.keys, current, enabled = !busy, openTooth = { selectedId = it.id })

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Sky.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Когда обычно появляются", style = MaterialTheme.typography.titleMedium)
                when {
                    age == null -> {
                        Text("Добавьте дату рождения, чтобы подсветить на схеме зубы, которые могут появляться в этом возрасте.")
                        TextButton(onClick = openProfile, enabled = !busy) { Text("Открыть профиль") }
                    }
                    current.isNotEmpty() -> {
                        Text("Сейчас · $age мес. Эти пары подсвечены на схеме:")
                        current.forEach { Text("${it.label} · ${it.ageRange}", color = it.tint.ink) }
                    }
                    records.size < babyTeeth.size -> nextToothPair(age, records.keys)?.let {
                        Text("Ближайший по возрасту ориентир — ${it.label.replaceFirstChar(Char::lowercaseChar)}, ${it.ageRange}")
                    }
                }
                Text("Сроки и порядок прорезывания у детей различаются.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { showRanges = !showRanges }) {
                    Text(if (showRanges) "Свернуть таблицу" else "Все возрастные диапазоны")
                }
                if (showRanges) {
                    ToothPair.entries.forEach { pair ->
                        val count = pair.teeth.count { it.id in records }
                        ListItem(
                            headlineContent = { Text("${pair.position}. ${pair.label}") },
                            supportingContent = { Text("${pair.ageRange} · $count из 2 отмечено") },
                            colors = ListItemDefaults.colors(containerColor = Sky.surface),
                        )
                    }
                    ToothSource("Таблица American Dental Association", "https://www.mouthhealthy.org/all-topics-a-z/eruption-charts")
                }
            }
        }

        if (history.isNotEmpty()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Mint.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("История прорезывания", style = MaterialTheme.typography.titleMedium)
                    val firstDay = history.first().day
                    val firstLabel = if (history.count { it.day == firstDay } == 1) "Первый зуб" else "Первые зубы"
                    Text("$firstLabel · ${LocalDate.parse(firstDay).format(toothDate)}", color = Mint.ink)
                    history.forEach { record ->
                        val tooth = babyTeethById.getValue(record.id)
                        val day = LocalDate.parse(record.day)
                        val months = ageInMonths(profile.birthday, day)
                        Surface(
                            onClick = { selectedId = tooth.id }, enabled = !busy,
                            shape = MaterialTheme.shapes.small, color = Mint.surface,
                        ) {
                            ListItem(
                                headlineContent = { Text(tooth.label) },
                                supportingContent = { Text("${day.format(toothDate)}${months?.let { " · $it мес." }.orEmpty()}") },
                                trailingContent = { DiaryIcon(DiaryGlyph.CHEVRON, Mint.ink) },
                                colors = ListItemDefaults.colors(containerColor = Mint.surface),
                            )
                        }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Peach.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Если беспокоят дёсны", style = MaterialTheme.typography.titleMedium)
                Text("Попробуйте охлаждённый в холодильнике прорезыватель или мягко помассируйте дёсны чистым пальцем. Давайте прорезыватель под присмотром и держите его вне морозилки.")
                Text("При сильной боли, температуре 38 °C и выше или плохом самочувствии ребёнка свяжитесь с педиатром.")
                ToothSource("Советы NHS", "https://www.nhs.uk/baby/babys-development/teething/tips-for-helping-your-teething-baby/")
            }
        }
    }

    selectedId?.let(babyTeethById::get)?.let { tooth ->
        val saved = records[tooth.id]
        val sibling = tooth.pair.teeth.first { it.left != tooth.left }
        ToothEditor(
            tooth, saved, records[sibling.id], profile.birthday, today, busy,
            dismiss = { selectedId = null },
            save = { save(it); selectedId = null },
            unmark = { selectedId = null; unmarkId = tooth.id },
        )
    }

    unmarkId?.let(records::get)?.let { record ->
        AlertDialog(
            onDismissRequest = { unmarkId = null },
            title = { Text("Убрать отметку о зубе?") },
            text = { Text(babyTeethById.getValue(record.id).label) },
            confirmButton = {
                TextButton(onClick = { delete(record); unmarkId = null }, enabled = !busy) { Text("Убрать отметку") }
            },
            dismissButton = { TextButton(onClick = { unmarkId = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun ToothEditor(
    tooth: BabyTooth, saved: CareItem?, sibling: CareItem?, birthday: String, today: LocalDate, busy: Boolean,
    dismiss: () -> Unit, save: (CareItem) -> Unit, unmark: () -> Unit,
) {
    val context = LocalContext.current
    var day by rememberSaveable(tooth.id, saved?.day) { mutableStateOf(saved?.let { LocalDate.parse(it.day) } ?: today) }
    val recordedAge = ageInMonths(birthday, day)
    val beforeBirth = birthday.isNotBlank() && recordedAge == null
    val siblingDay = sibling?.let { LocalDate.parse(it.day).format(toothDate) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(tooth.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Обычно · ${tooth.pair.ageRange}")
                Text("Парный зуб · ${siblingDay ?: "дата пока не отмечена"}", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = {
                    val initial = minOf(day, today)
                    DatePickerDialog(context, { _, year, month, date -> day = LocalDate.of(year, month + 1, date) },
                        initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
                        datePicker.maxDate = System.currentTimeMillis()
                    }.show()
                }) { Text("Дата появления · ${day.format(toothDate)}") }
                recordedAge?.let { Text(toothAgeAtRecord(it, tooth.pair), style = MaterialTheme.typography.bodySmall) }
                if (beforeBirth || day > today) {
                    Text(if (beforeBirth) "Выберите дату не раньше рождения." else "Выберите сегодняшнюю или более раннюю дату.",
                        color = MaterialTheme.colorScheme.error)
                }
                if (saved != null) TextButton(onClick = unmark, enabled = !busy) { Text("Убрать отметку") }
            }
        },
        confirmButton = {
            TextButton(onClick = { save(tooth.record(day)) }, enabled = !busy && !beforeBirth && day <= today) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun ToothSource(label: String, url: String) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    TextButton(onClick = {
        try {
            uriHandler.openUri(url)
        } catch (_: IllegalArgumentException) {
            Toast.makeText(context, "Не удалось открыть источник", Toast.LENGTH_SHORT).show()
        }
    }) { Text(label) }
}
