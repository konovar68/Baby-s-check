package ru.babycheck

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
private val datedFormat = DateTimeFormatter.ofPattern("dd.MM HH:mm")

@Composable
internal fun WakeStatus(wake: WakePrediction, sleeping: Boolean, now: Long, zone: ZoneId, busy: Boolean) {
    val context = LocalContext.current
    val current = Instant.ofEpochMilli(now).atZone(zone)
    val today = current.toLocalDate()
    fun time(value: Long): String {
        val date = Instant.ofEpochMilli(value).atZone(zone)
        return date.format(if (date.toLocalDate() == today) timeFormat else datedFormat)
    }
    when {
        sleeping -> Text("Идёт сон. Отсчёт начнётся, когда вы завершите таймер.")
        wake.bedtime != null && Instant.ofEpochMilli(wake.bedtime).atZone(zone).toLocalDate() == today -> {
            Text("Ночной сон с ${time(wake.bedtime)}. Прогноз возобновится после пробуждения.")
            TextButton(enabled = !busy, onClick = {
                val store = context.diaryStore
                store.prefs.edit().remove("daytime.$today.bed").apply()
                store.dayBoundsChanged()
            }) { Text("Отменить время отбоя") }
        }
        wake.wake == null -> {
            var future by remember(today) { mutableStateOf(false) }
            Text("Завершите таймер сна или укажите, когда малыш проснулся сегодня.")
            TextButton(enabled = !busy, onClick = {
                TimePickerDialog(context, { _, h, m ->
                    val at = today.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
                    future = at > System.currentTimeMillis()
                    if (!future) {
                        val store = context.diaryStore
                        store.prefs.edit().putLong("daytime.$today.rise", at).apply()
                        store.dayBoundsChanged()
                    }
                }, current.hour, current.minute, true).show()
            }) { Text("Указать пробуждение") }
            if (future) Text("Выберите уже наступившее время.", color = MaterialTheme.colorScheme.error)
        }
        else -> {
            Text("Бодрствует с ${time(wake.wake)} · ${durationClock(now - wake.wake)}",
                style = MaterialTheme.typography.bodyMedium)
            val target = wake.target
            if (target == null) {
                Text("Для прогноза пока мало записей. Укажите обычную длительность бодрствования или запишите ещё несколько снов.")
            } else {
                Text("Предполагаемый сон · ${time(target)}", style = MaterialTheme.typography.titleMedium)
                Text(sleepCountdown(target, now), modifier = Modifier.testTag("sleep-countdown"),
                    style = MaterialTheme.typography.titleLarge, color = Butter.ink)
                val basis = when {
                    wake.manual -> "Интервал задан вручную"
                    wake.sampleDays > 0 -> "По ${wake.window}-му ВБ за ${wake.sampleDays} дн. из последних 14"
                    else -> "По промежуткам между снами"
                }
                Text("$basis · ${diaryDuration(target - wake.wake)}", style = MaterialTheme.typography.bodySmall)
            }
            var edit by remember { mutableStateOf(false) }
            TextButton(enabled = !busy, onClick = { edit = true }) {
                Text(if (target == null) "Задать интервал" else "Настроить прогноз")
            }
            if (edit) IntervalDialog(context.diaryReminders) { edit = false }
        }
    }
}

@Composable
private fun IntervalDialog(reminders: DiaryReminders, close: () -> Unit) {
    val config by reminders.settings.collectAsState()
    var text by remember { mutableStateOf(config.wake.intervalMinutes?.toString().orEmpty()) }
    val minutes = text.toIntOrNull()?.takeIf { it in 15..480 }
    fun setInterval(value: Int?) {
        reminders.updateWakeSettings(config.wake.copy(intervalMinutes = value))
        close()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Прогноз сна") },
        text = {
            Column {
                Text("Свой интервал будет действовать после каждого сна, пока вы не вернёте расчёт по дневнику.")
                OutlinedTextField(text, { text = it.filter(Char::isDigit).take(3) },
                    label = { Text("Бодрствование, мин") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text(minutes?.let { diaryDuration(it * MINUTE_MS) } ?: "От 15 до 480 минут") })
                if (config.wake.intervalMinutes != null) {
                    TextButton(onClick = { setInterval(null) }) { Text("Вернуть расчёт по дневнику") }
                }
            }
        },
        confirmButton = { TextButton(enabled = minutes != null, onClick = { setInterval(minutes) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = close) { Text("Отмена") } },
    )
}
