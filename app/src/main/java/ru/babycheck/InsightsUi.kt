package ru.babycheck

import android.app.DatePickerDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter

private fun length(ms: Long): String = "${ms / 3600000} ч ${ms / 60000 % 60} мин"
private val fullDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SleepChart(events: List<Event>, now: Long, activeSleepStart: Long? = null) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    var days by rememberSaveable { mutableIntStateOf(7) }
    var lastDay by rememberSaveable { mutableStateOf(today) }
    var selectedDay by rememberSaveable { mutableStateOf(today) }
    val last = minOf(lastDay, today)
    val chosen = minOf(selectedDay, today)
    val timelineRequest = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    fun selectDay(day: LocalDate) {
        selectedDay = minOf(day, today)
        if (selectedDay > last || selectedDay < last.minusDays(days - 1L)) lastDay = selectedDay
    }

    fun setPeriodEnd(day: LocalDate) {
        lastDay = minOf(day, today)
        selectedDay = lastDay
    }

    fun pickDate(day: LocalDate, change: (LocalDate) -> Unit) {
        DatePickerDialog(context, { _, y, m, d -> change(LocalDate.of(y, m + 1, d)) },
            day.year, day.monthValue - 1, day.dayOfMonth).apply { datePicker.maxDate = now }.show()
    }

    val sleepEvents = remember(events) { events.filter { it.kind == SLEEP && it.end != null } }
    val completed = remember(sleepEvents, now / MINUTE_MS) { sleepEvents.filter { it.end!! <= now } }
    val savedIntervals = remember(completed) { sleepIntervals(completed, Long.MIN_VALUE, Long.MAX_VALUE) }
    val rhythm = remember(savedIntervals, chosen, now / MINUTE_MS, zone, activeSleepStart, activeSleepStart != null && activeSleepStart < now) {
        dayRhythm(savedIntervals, chosen, now, zone, activeSleepStart)
    }
    val history = remember(completed, last, days, zone) { sleepRange(completed, last, days, zone) }
    val savedDay = history.firstOrNull { it.day == chosen } ?: sleepDay(completed, chosen, zone)
    Text("Сон и бодрствование", Modifier.bringIntoViewRequester(timelineRequest), style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(8.dp))
    SleepTimelineCard(rhythm, savedDay, now, zone, today, ::selectDay, { pickDate(chosen, ::selectDay) })

    Spacer(Modifier.height(20.dp))
    Text("Записанный сон по дням", style = MaterialTheme.typography.titleLarge)
    val total = history.sumOf { it.totalMs }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(7, 30).forEach { n ->
            FilterChip(days == n, { days = n; selectedDay = last }, label = { Text("$n дней") })
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { setPeriodEnd(last.minusDays(days.toLong())) }) { Text("‹ Ранее") }
        TextButton(onClick = { pickDate(last, ::setPeriodEnd) }) { Text("До ${last.format(fullDate)}") }
        TextButton(onClick = { setPeriodEnd(last.plusDays(days.toLong())) }, enabled = last < today) { Text("Позже ›") }
    }
    Text("Всего: ${length(total)} · В среднем за день: ${length(total / days)}", style = MaterialTheme.typography.bodyMedium)
    Text("Среднее включает все $days дней. Нулевой столбец означает отсутствие записанного сна.", style = MaterialTheme.typography.bodySmall)
    val maxHours = kotlin.math.ceil((history.maxOfOrNull { it.totalMs } ?: 0) / 3600000.0).toInt().coerceAtLeast(1)
    Text("Шкала: 0–$maxHours ч. Нажмите на день для подробностей.", style = MaterialTheme.typography.bodySmall)
    val scroll = rememberScrollState()
    LaunchedEffect(last, days) { withFrameNanos { }; scroll.scrollTo(scroll.maxValue) }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("sleep-chart")) {
        val width = maxWidth / 7
        Row(Modifier.horizontalScroll(scroll).height(154.dp)) {
            history.forEach { point ->
                Column(
                    Modifier.width(width).fillMaxHeight().clickable {
                        selectDay(point.day)
                        scope.launch { withFrameNanos { }; timelineRequest.bringIntoView() }
                    }.semantics { contentDescription = "Сон ${point.day.format(fullDate)}: ${length(point.totalMs)}" }
                        .padding(horizontal = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Bottom,
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${point.totalMs / 3600000}.${point.totalMs / 360000 % 10}", style = MaterialTheme.typography.labelSmall)
                        Box(Modifier.fillMaxWidth().height((112 * point.totalMs / (maxHours * 3600000.0)).coerceAtLeast(2.0).dp)
                            .background(if (point.day == chosen) MaterialTheme.colorScheme.primary else Lilac.sticker))
                    }
                    Text(point.day.format(DateTimeFormatter.ofPattern("dd.MM")), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 16.dp))
}
