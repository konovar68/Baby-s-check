package ru.babycheck

import android.app.TimePickerDialog
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun DaytimeCard(rhythm: DayRhythm, now: Long, zone: ZoneId) {
    val context = LocalContext.current
    val prefs = context.diaryStore.prefs
    val changes by context.diaryStore.dayChanges.collectAsState()
    val key = "daytime.${rhythm.day}"
    var rise by remember(key, changes) { mutableLongStateOf(prefs.getLong("$key.rise", -1L)) }
    var bed by remember(key, changes) { mutableLongStateOf(prefs.getLong("$key.bed", -1L)) }
    val result = remember(rhythm, rise, bed, zone, now) {
        rhythm.daytime(now, zone, rise, bed)
    }
    var edit by remember(key) { mutableStateOf(false) }
    fun time(at: Long) = Instant.ofEpochMilli(at).atZone(zone).format(clock)
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("daytime-card"),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val range = when {
                    result.wake == null -> "Дневной режим"
                    result.bedtime != null -> "День · ${time(result.wake)} — ${time(result.bedtime)}"
                    result.partial -> "По записям с ${time(result.wake)}"
                    else -> "С подъёма в ${time(result.wake)}"
                }
                Text(range, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { edit = true }) { Text("Уточнить") }
            }
            if (result.wake == null) {
                Text(if (rhythm.segments.any { it.kind == RhythmKind.SLEEP && it.ongoing })
                    "Идёт сон. Дневной режим появится после пробуждения."
                else "За этот день пока нет подъёма для дневной сводки.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RhythmTotal("Дневной сон", result.sleepMs, Lilac, DiaryGlyph.MOON, Modifier.weight(1f), showZero = true)
                    RhythmTotal("Бодрствование", result.awakeMs, Butter, DiaryGlyph.SUN, Modifier.weight(1f), showZero = true)
                }
                val status = when {
                    result.bedtime != null -> "до ночного сна"
                    now >= rhythm.end -> "до последней записи"
                    result.segments.lastOrNull()?.kind == RhythmKind.SLEEP -> "сейчас спит"
                    else -> "включая текущее бодрствование"
                }
                if (result.partial) Text("Учтено время с первого известного пробуждения. Для полной сводки можно уточнить утренний подъём.", style = MaterialTheme.typography.bodySmall)
                Text("Дневных снов · ${result.naps} · $status", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (edit) {
        var morning by remember { mutableLongStateOf(rise) }
        var evening by remember { mutableLongStateOf(bed) }
        val preview = rhythm.daytime(now, zone, morning, evening)
        fun pick(initial: Long?, fallback: Int, change: (Long) -> Unit) {
            val value = initial?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalTime() }
            TimePickerDialog(context, { _, h, m ->
                change(rhythm.day.atTime(h, m).atZone(zone).toInstant().toEpochMilli())
            }, value?.hour ?: fallback, value?.minute ?: 0, true).show()
        }
        val error = when {
            morning > now || evening > now -> "Время ещё не наступило."
            evening >= 0 && preview.wake == null -> "Сначала укажите подъём."
            evening >= 0 && preview.wake != null && evening <= preview.wake -> "Ночной сон должен начаться после подъёма."
            else -> null
        }
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text("Границы дня") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Автоматически берём первое пробуждение с 05:00 до полудня. Если подъём не записан, показываем доступную часть дня. После завершения вечернего сна отсчёт возобновляется. В прошедших днях граница ночи определяется с 19:00 или по сну через полночь.")
                    OutlinedButton(onClick = { pick(morning.takeIf { it >= 0 } ?: preview.wake, 6) { morning = it } }) {
                        Text("Подъём · " + if (morning >= 0) time(morning) else "авто")
                    }
                    OutlinedButton(onClick = { pick(evening.takeIf { it >= 0 } ?: preview.bedtime, 20) { evening = it } }) {
                        Text("Ночной сон · " + if (evening >= 0) time(evening) else "авто")
                    }
                    TextButton(onClick = { morning = -1; evening = -1 }) { Text("Вернуть авторасчёт") }
                    Text("Только для этой даты. Записи сна не изменятся.", style = MaterialTheme.typography.bodySmall)
                    if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = error == null, onClick = {
                    prefs.edit().apply {
                        if (morning < 0) remove("$key.rise") else putLong("$key.rise", morning)
                        if (evening < 0) remove("$key.bed") else putLong("$key.bed", evening)
                    }.apply()
                    context.diaryStore.dayBoundsChanged()
                    rise = morning
                    bed = evening
                    edit = false
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { edit = false }) { Text("Отмена") } },
        )
    }
}

@Composable
internal fun PinSleepTimer() {
    val context = LocalContext.current
    var manual by remember { mutableStateOf(false) }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        val manager = AppWidgetManager.getInstance(context)
        val provider = ComponentName(context, SleepTimerWidget::class.java)
        manual = !runCatching {
            manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null)
        }.getOrDefault(false)
    }) { Text("Таймер сна 2×1 на рабочий стол") }
    if (manual) {
        AlertDialog(
            onDismissRequest = { manual = false },
            title = { Text("Как добавить таймер") },
            text = {
                Text("Зажмите свободное место на рабочем столе. Откройте «Виджеты», найдите «${context.getString(R.string.diary_launcher_name)}» и перетащите «Таймер сна» 2×1 на экран.")
            },
            confirmButton = { TextButton(onClick = { manual = false }) { Text("Понятно") } },
        )
    }
}
