package ru.babycheck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.util.Locale

private val todayDate = DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale.forLanguageTag("ru"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TodayView(
    summary: TodaySummary,
    now: Long,
    busy: Boolean,
    addEvent: (String) -> Unit,
    quickSleep: () -> Unit,
    quickFeeding: () -> Unit,
    timerCard: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("Сводка за сегодня", style = MaterialTheme.typography.titleLarge)
            Text(summary.day.format(todayDate), style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = quickSleep, modifier = Modifier.testTag("quick-sleep"), enabled = !busy) { Text(SLEEP) }
            OutlinedButton(onClick = quickFeeding, enabled = !busy) { Text("Кормление") }
            OutlinedButton(onClick = { addEvent(DIAPER) }, enabled = !busy) { Text(DIAPER) }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Последнее кормление", style = MaterialTheme.typography.titleMedium)
                val feeding = summary.lastFeeding
                if (feeding == null) {
                    Text("Кормлений пока нет")
                } else {
                    val since = (now - (feeding.end ?: feeding.start)).coerceAtLeast(0)
                    val elapsed = if (since < 60_000) "только что" else "${diaryDuration(since)} назад"
                    val label = when (feeding.kind) {
                        FORMULA -> feeding.value?.let { "$FORMULA · ${it.toString().removeSuffix(".0")} мл" } ?: FORMULA
                        SOLIDS -> "$SOLIDS · ${feeding.detail}"
                        else -> feeding.kind
                    }
                    Text("$label · $elapsed", maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                summary.lastBreastfeeding?.let { Text("Последняя грудь · ${it.detail}") }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Сон · ${diaryDuration(summary.sleepMs)}", style = MaterialTheme.typography.bodyMedium)
            Text("Кормлений · ${summary.feedingCount}", style = MaterialTheme.typography.bodyMedium)
            Text("Подгузников · ${summary.diaperCount}", style = MaterialTheme.typography.bodyMedium)
        }
        timerCard()
        Button(onClick = { addEvent(SLEEP) }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            Text("+ Добавить событие")
        }
    }
}

@Composable
internal fun FeedingTypeDialog(onSelect: (String) -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Кормление") },
        text = {
            Column {
                listOf(BREASTFEEDING, FORMULA, SOLIDS).forEach { kind ->
                    OutlinedButton(onClick = { onSelect(kind) }, modifier = Modifier.fillMaxWidth()) { Text(kind) }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
internal fun QuickTimedEntryDialog(
    kind: String,
    active: DiaryTimer?,
    start: (String) -> Unit,
    finish: (String) -> Unit,
    addManually: () -> Unit,
    dismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(kind) },
        text = {
            Column {
                when {
                    active?.kind == kind -> Button(onClick = { finish(active.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Завершить и сохранить")
                    }
                    active != null -> Text("Сейчас работает таймер «${active.kind}».")
                    kind == SLEEP -> Button(onClick = { start(LEFT) }, modifier = Modifier.fillMaxWidth()) { Text("Начать таймер сна") }
                    else -> listOf(LEFT, RIGHT).forEach { side ->
                        Button(onClick = { start(side) }, modifier = Modifier.fillMaxWidth()) { Text("$side грудь") }
                    }
                }
                OutlinedButton(onClick = addManually, modifier = Modifier.fillMaxWidth()) { Text("Записать вручную") }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Отмена") } },
    )
}

@Composable
internal fun DiaryTimerCard(
    active: DiaryTimer?,
    now: Long,
    kind: String,
    side: String,
    busy: Boolean,
    selectKind: (String) -> Unit,
    selectSide: (String) -> Unit,
    start: () -> Unit,
    finish: (String) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            if (active == null) {
                Text("Быстрый таймер", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(kind == SLEEP, { selectKind(SLEEP) }, label = { Text(SLEEP) }, enabled = !busy)
                    FilterChip(kind == BREASTFEEDING, { selectKind(BREASTFEEDING) }, label = { Text("Грудь") }, enabled = !busy)
                }
                if (kind == BREASTFEEDING) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(LEFT, RIGHT).forEach { option ->
                        FilterChip(side == option, { selectSide(option) }, label = { Text(option) }, enabled = !busy)
                    }
                }
                Button(onClick = start, enabled = !busy) { Text("Начать") }
            } else {
                val label = if (active.kind == BREASTFEEDING) "${active.kind} · ${active.side}" else active.kind
                Text("$label · ${diaryDuration(now - active.start)}", style = MaterialTheme.typography.titleMedium)
                Text("Начало · ${diaryTimestamp(active.start)}", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { finish(active.id) }, enabled = !busy) { Text("Завершить и сохранить") }
            }
        }
    }
}
