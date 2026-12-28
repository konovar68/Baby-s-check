package ru.babycheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import java.time.format.DateTimeFormatter

internal class TransferDraft : ViewModel() {
    var pendingExport: String? = null
    var lockedBackup by mutableStateOf<BackupDocument.Encrypted?>(null)
    var preview by mutableStateOf<Transfer?>(null)
}

@Composable
internal fun BackupPasswordDialog(
    creating: Boolean,
    busy: Boolean,
    error: String?,
    dismiss: () -> Unit,
    confirm: (CharArray) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val valid = if (creating) password.length >= 8 && password == repeat else password.isNotEmpty()
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(if (creating) "Пароль резервной копии" else "Открыть защищённую копию") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (creating) "Используйте длинную фразу от 8 до 256 символов. Сохраните её, чтобы открыть копию на другом телефоне." else "Введите пароль, который вы задали при создании копии.")
                OutlinedTextField(
                    value = password,
                    onValueChange = { if (it.length <= 256) password = it },
                    label = { Text("Пароль") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
                if (creating) OutlinedTextField(
                    value = repeat,
                    onValueChange = { if (it.length <= 256) repeat = it },
                    label = { Text("Повторите пароль") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !busy,
                    isError = repeat.isNotEmpty() && repeat != password,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, onClick = {
                val entered = password.toCharArray()
                password = ""
                repeat = ""
                confirm(entered)
            }) { Text(if (creating) "Создать копию" else "Открыть") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Отмена") } },
    )
}

private val backupDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
internal fun RestorePreviewDialog(
    incoming: Transfer,
    plan: ImportPlan,
    carePlan: ItemImport<CareItem>,
    medicinePlan: ItemImport<MedicineItem>,
    medicalPlan: ItemImport<MedicalBackupRecord>?,
    update: Boolean,
    restoreProfile: Boolean,
    busy: Boolean,
    addedFoods: Int,
    onUpdate: (Boolean) -> Unit,
    onRestoreProfile: (Boolean) -> Unit,
    dismiss: () -> Unit,
    apply: () -> Unit,
) {
    var expanded by remember(incoming) { mutableStateOf(false) }
    val period = remember(incoming) {
        val first = incoming.events.minOfOrNull(Event::start)
        val last = incoming.events.maxOfOrNull(Event::start)
        if (first == null || last == null) null else {
            val start = diaryDate(first).format(backupDate)
            val end = diaryDate(last).format(backupDate)
            if (start == end) start else "$start — $end"
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text("Предпросмотр импорта") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Text("Профиль в копии · ${incoming.profile.name}", style = MaterialTheme.typography.titleSmall)
                    period?.let { Text("Период · $it") }
                    Text("Записей в копии · ${incoming.events.size}")
                }
                item {
                    Text("Добавится · ${plan.added.size}")
                    Text("Обновится · ${plan.changed.size}")
                    Text("Будет пропущено · ${plan.skipped}")
                    if (incoming.customFoods.isNotEmpty()) Text("Свои продукты · добавится $addedFoods")
                    if (incoming.care.isNotEmpty()) {
                        val skippedCare = incoming.care.size - carePlan.added - carePlan.changed
                        Text("Планы, зубы, умелки и размеры — новых ${carePlan.added}, обновлений ${carePlan.changed}, пропусков $skippedCare")
                    }
                    if (incoming.medicines.isNotEmpty()) {
                        val skippedMedicines = incoming.medicines.size - medicinePlan.added - medicinePlan.changed
                        Text("Аптечка — новых ${medicinePlan.added}, обновлений ${medicinePlan.changed}, пропусков $skippedMedicines")
                    }
                    if (incoming.medical.isNotEmpty() && medicalPlan != null) {
                        val skippedMedical = incoming.medical.size - medicalPlan.added - medicalPlan.changed
                        Text("Медкарта — новых ${medicalPlan.added}, обновлений ${medicalPlan.changed}, пропусков $skippedMedical")
                    }
                }
                item {
                    RestoreOption("Обновить существующие записи", update, !busy, onUpdate)
                    if (update) Text("Записи с тем же ID будут заменены данными из копии, даже если она старее.", style = MaterialTheme.typography.bodySmall)
                    RestoreOption("Восстановить профиль из копии", restoreProfile, !busy, onRestoreProfile)
                }
                if (plan.added.isNotEmpty() || plan.changed.isNotEmpty()) {
                    item {
                        TextButton(onClick = { expanded = !expanded }, enabled = !busy) {
                            Text(if (expanded) "Скрыть список записей" else "Показать записи для восстановления")
                        }
                    }
                    if (expanded) {
                        if (plan.added.isNotEmpty()) item { Text("Новые записи", style = MaterialTheme.typography.titleSmall) }
                        items(plan.added, key = { it.id }) { RestoreEntry(it) }
                        if (plan.changed.isNotEmpty()) item { Text("Обновляемые записи", style = MaterialTheme.typography.titleSmall) }
                        items(plan.changed, key = { it.id }) { RestoreEntry(it) }
                    }
                }
                item { Text("Восстанавливайте записи одного ребёнка в его дневник.", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && (restoreProfile || addedFoods > 0 || plan.added.isNotEmpty() || plan.changed.isNotEmpty() ||
                    carePlan.writes.isNotEmpty() || medicinePlan.writes.isNotEmpty() || medicalPlan?.writes?.isNotEmpty() == true),
                onClick = apply,
            ) { Text("Применить") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun RestoreOption(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = change).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Text(label)
    }
}

@Composable
private fun RestoreEntry(event: Event) {
    val summary = listOf(eventKindLabel(event.kind), event.detail, event.value?.toString().orEmpty()).filter(String::isNotBlank)
    Column {
        Text(summary.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(diaryTimestamp(event.start), style = MaterialTheme.typography.bodySmall)
    }
}
