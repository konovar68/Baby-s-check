package ru.babycheck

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

internal val medicalDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

internal class MedicalEdit(initial: MedicalRecord, val existing: Boolean, initialPhotos: List<ByteArray>) {
    var record by mutableStateOf(initial)
    var photos by mutableStateOf(initialPhotos)
}

class MedicalDraft : ViewModel() {
    internal var edit by mutableStateOf<MedicalEdit?>(null)
}

@Composable
internal fun MedicalHistory(
    records: List<MedicalRecord>,
    db: DiaryDb,
    draft: MedicalDraft,
    today: LocalDate,
    busy: Boolean,
    modifier: Modifier = Modifier,
) {
    var tab by rememberSaveable { mutableStateOf(MEDICAL_VISIT) }
    var query by rememberSaveable { mutableStateOf("") }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<MedicalRecord?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val latestBlood = remember(records, today) { latestBloodDraw(records, today) }
    val visible = remember(records, tab, query) {
        val term = query.trim()
        records.filter { item ->
            item.kind == tab && (item.title.contains(term, ignoreCase = true) ||
                item.provider.contains(term, ignoreCase = true) || item.values.any { it.name.contains(term, ignoreCase = true) })
        }
    }

    Column(modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(tab == MEDICAL_VISIT, onClick = { tab = MEDICAL_VISIT; query = "" }, label = { Text("Визиты") })
            FilterChip(tab == MEDICAL_TEST, onClick = { tab = MEDICAL_TEST; query = "" }, label = { Text("Анализы") })
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                if (tab == MEDICAL_TEST) {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Lilac.surface)) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Последний забор крови", style = MaterialTheme.typography.titleMedium)
                            Text(latestBlood?.format(medicalDate) ?: "Пока нет записей")
                        }
                    }
                }
                Button(onClick = {
                    draft.edit = MedicalEdit(MedicalRecord(UUID.randomUUID().toString(), tab, "", today.toString()),
                        existing = false, initialPhotos = emptyList())
                }, enabled = !busy && !loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (tab == MEDICAL_VISIT) "＋ Записать визит" else "＋ Записать анализ")
                }
                if (records.any { it.kind == tab }) OutlinedTextField(
                    query, { query = it.take(100) }, singleLine = true,
                    label = { Text(if (tab == MEDICAL_VISIT) "Найти врача или клинику" else "Найти анализ или показатель") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (visible.isEmpty()) Text(if (query.isBlank()) "Записей пока нет" else "Подходящих записей нет")
            }
            items(visible, key = MedicalRecord::id) { record ->
                Card(onClick = { opened = record.id }, modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        val tint = if (tab == MEDICAL_VISIT) Rose else Sky
                        DiarySticker(if (tab == MEDICAL_VISIT) DiaryGlyph.HEART else DiaryGlyph.BOOK, tint)
                        Column(Modifier.weight(1f)) {
                            Text(record.title, style = MaterialTheme.typography.titleMedium)
                            Text(LocalDate.parse(record.day).format(medicalDate), style = MaterialTheme.typography.bodySmall)
                            if (record.provider.isNotBlank()) Text(record.provider, style = MaterialTheme.typography.bodySmall)
                            if (record.kind == MEDICAL_TEST) {
                                record.values.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }.take(3).forEach {
                                    Text(renderLabValue(it), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        DiaryIcon(DiaryGlyph.CHEVRON, tint.ink, Modifier.size(16.dp))
                    }
                }
            }
        }
    }

    if (draft.edit == null && removing == null) records.firstOrNull { it.id == opened }?.let { record ->
        MedicalRecordDetails(record, db, busy || loading,
            edit = {
                loading = true
                scope.launch {
                    try {
                        val photos = db.medical().photos(record.id).map(MedicalPhoto::jpeg)
                        draft.edit = MedicalEdit(record, existing = true, initialPhotos = photos)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = "Не удалось открыть фото записи."
                    } finally { loading = false }
                }
            },
            remove = { removing = record }, dismiss = { opened = null },
        )
    }
    draft.edit?.let { edit ->
        key(edit.record.id) {
            MedicalRecordEditor(edit, today, saving = loading, dismiss = { draft.edit = null }) { updated ->
                loading = true
                scope.launch {
                    try {
                        db.saveMedical(updated, edit.photos)
                        draft.edit = null
                        opened = updated.id
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = "Не удалось сохранить запись медкарты."
                    } finally { loading = false }
                }
            }
        }
    }
    removing?.let { record ->
        AlertDialog(
            onDismissRequest = { removing = null }, title = { Text("Удалить запись?") },
            text = { Text("«${record.title}» и её фото будут удалены из медкарты.") },
            confirmButton = { TextButton(enabled = !loading, onClick = {
                loading = true
                scope.launch {
                    try {
                        db.medical().delete(record.id)
                        opened = null
                        removing = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = "Не удалось удалить запись."
                        removing = null
                    } finally { loading = false }
                }
            }) { Text("Удалить") } },
            dismissButton = { TextButton(enabled = !loading, onClick = { removing = null }) { Text("Отмена") } },
        )
    }
    error?.let { message ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("Медкарта") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("Понятно") } })
    }
}

internal fun renderLabValue(value: LabValue): String =
    listOf(value.name, listOf(value.result, value.unit).filter(String::isNotBlank).joinToString(" ")).joinToString(" · ")

@Composable
private fun MedicalRecordDetails(
    record: MedicalRecord,
    db: DiaryDb,
    busy: Boolean,
    edit: () -> Unit,
    remove: () -> Unit,
    dismiss: () -> Unit,
) {
    var photos by remember(record.id) { mutableStateOf<List<ByteArray>>(emptyList()) }
    var photoError by remember(record.id) { mutableStateOf(false) }
    LaunchedEffect(record.id) {
        try {
            photos = db.medical().photos(record.id).map(MedicalPhoto::jpeg)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            photoError = true
        }
    }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(record.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(LocalDate.parse(record.day).format(medicalDate), style = MaterialTheme.typography.titleMedium)
                if (record.provider.isNotBlank()) Text(record.provider)
                if (record.blood) Text("Забор крови", style = MaterialTheme.typography.labelLarge)
                record.values.forEach { Text(renderLabValue(it)) }
                if (record.conclusion.isNotBlank()) {
                    Text("Заключение", style = MaterialTheme.typography.titleMedium)
                    Text(record.conclusion)
                }
                if (record.recommendations.isNotBlank()) {
                    Text("Назначения и уход", style = MaterialTheme.typography.titleMedium)
                    Text(record.recommendations)
                }
                MedicalPhotoButtons(photos)
                if (photoError) Text("Не удалось загрузить фото.", color = MaterialTheme.colorScheme.error)
                TextButton(onClick = remove, enabled = !busy) {
                    Text("Удалить запись", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = edit, enabled = !busy) { Text("Изменить") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Закрыть") } },
    )
}
