package ru.babycheck

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val reminderTime = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun ReminderDialog(reminders: DiaryReminders, dismiss: () -> Unit) {
    val context = LocalContext.current
    val config by reminders.settings.collectAsState()
    var canNotify by remember { mutableStateOf(reminders.canNotify()) }
    var quietError by remember { mutableStateOf(false) }
    var wakeMinutes by remember(config.wake.intervalMinutes) { mutableStateOf(config.wake.intervalMinutes?.toString().orEmpty()) }
    val scope = rememberCoroutineScope()
    fun notificationPermissionChanged() {
        canNotify = reminders.canNotify()
        if (canNotify) scope.launch { reminders.refreshWakeAlarm() }
    }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationPermissionChanged() }
    val openSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { notificationPermissionChanged() }

    fun selectTime(time: LocalTime, select: (LocalTime) -> Unit) {
        TimePickerDialog(context, { _, hour, minute -> select(LocalTime.of(hour, minute)) }, time.hour, time.minute, true).show()
    }

    fun updateQuietHours(quiet: QuietHours) {
        quietError = quiet.start == quiet.end
        if (!quietError) reminders.updateQuietHours(quiet)
    }

    fun requestPermission(enabled: Boolean) {
        canNotify = reminders.canNotify()
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Напоминания") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (kind in ReminderKind.entries.filter { it.meal == null }) {
                    val reminder = config.daily.getValue(kind)
                    ReminderSwitch(if (kind == ReminderKind.SLEEP) "Сон по расписанию" else kind.title, reminder.enabled) { enabled ->
                        reminders.updateReminder(kind, reminder.copy(enabled = enabled))
                        requestPermission(enabled)
                    }
                    if (reminder.enabled) TextButton(onClick = {
                        selectTime(reminder.time) { reminders.updateReminder(kind, reminder.copy(time = it)) }
                    }) { Text("Ежедневно в ${reminder.time.format(reminderTime)}") }
                }
                HorizontalDivider()
                ReminderSwitch("Напомнить по времени пробуждения", config.wake.notify) { enabled ->
                    reminders.updateWakeSettings(config.wake.copy(notify = enabled))
                    requestPermission(enabled)
                }
                Text("Сравниваем одинаковые по счёту периоды бодрствования за 14 дней. Пока нет двух таких дней, используем общую медиану. Свой интервал имеет приоритет. Напоминание ставится за 15 минут до него.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(wakeMinutes, { wakeMinutes = it.filter(Char::isDigit).take(3) },
                    label = { Text("Свой интервал, мин") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                val enteredMinutes = wakeMinutes.toIntOrNull()?.takeIf { it in 15..480 }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(enabled = enteredMinutes != null && enteredMinutes != config.wake.intervalMinutes,
                        onClick = { reminders.updateWakeSettings(config.wake.copy(intervalMinutes = enteredMinutes)) }) {
                        Text("Применить")
                    }
                    TextButton(enabled = config.wake.intervalMinutes != null || wakeMinutes.isNotBlank(),
                        onClick = {
                            wakeMinutes = ""
                            reminders.updateWakeSettings(config.wake.copy(intervalMinutes = null))
                        }) { Text("По записям") }
                }
                HorizontalDivider()
                Text("Прикорм", style = MaterialTheme.typography.titleLarge)
                Text("Выберите время еды для каждого приёма. Пропустим сигнал, если идёт таймер сна или попытка уже записана. Время можно менять по наблюдениям за аппетитом.", style = MaterialTheme.typography.bodySmall)
                for (kind in ReminderKind.entries.filter { it.meal != null }) {
                    val reminder = config.daily.getValue(kind)
                    ReminderSwitch(kind.title, reminder.enabled) { enabled ->
                        reminders.updateReminder(kind, reminder.copy(enabled = enabled))
                        requestPermission(enabled)
                    }
                    if (reminder.enabled) {
                        TextButton(onClick = {
                            selectTime(reminder.time) { reminders.updateReminder(kind, reminder.copy(time = it)) }
                        }) { Text("Ежедневно в ${reminder.time.format(reminderTime)}") }
                        ReminderSwitch("За 30 минут", reminder.early) {
                            reminders.updateReminder(kind, reminder.copy(early = it))
                        }
                        Text(if (reminder.early) "Сигнал в ${reminder.time.minusMinutes(30).format(reminderTime)}"
                            else "Сигнал в момент приёма пищи", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (!canNotify && (config.daily.values.any { it.enabled } || config.wake.notify)) {
                    Text("Включите уведомления в настройках Android.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        openSettings.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }) { Text("Настройки уведомлений") }
                }
                HorizontalDivider()
                val quiet = config.quiet
                ReminderSwitch("Тихие часы", quiet.enabled) { updateQuietHours(quiet.copy(enabled = it)) }
                if (quiet.enabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { selectTime(quiet.start) { updateQuietHours(quiet.copy(start = it)) } }) {
                            Text("С ${quiet.start.format(reminderTime)}")
                        }
                        TextButton(onClick = { selectTime(quiet.end) { updateQuietHours(quiet.copy(end = it)) } }) {
                            Text("До ${quiet.end.format(reminderTime)}")
                        }
                    }
                    if (quietError) Text("Выберите разное время начала и окончания.", color = MaterialTheme.colorScheme.error)
                    Text("Уведомления сдвигаются до конца тихих часов. Напоминание о ближайшем сне пропускается, если его время уже прошло.", style = MaterialTheme.typography.bodySmall)
                }
                Text("Android может доставить уведомление позже выбранного времени.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Готово") } },
    )
}

@Composable
private fun ReminderSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}
