package ru.babycheck

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val calendarLocale = Locale.forLanguageTag("ru")
private val calendarMonthName = DateTimeFormatter.ofPattern("LLLL yyyy", calendarLocale)
private val calendarDayName = DateTimeFormatter.ofPattern("d MMMM", calendarLocale)
private val calendarFullDayName = DateTimeFormatter.ofPattern("d MMMM yyyy", calendarLocale)
private val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private const val STOOL_MARKER = "💩"

@Composable
internal fun StoolCalendar(
    events: List<Event>,
    today: LocalDate,
    zone: ZoneId,
    lastStool: String?,
    busy: Boolean,
    close: () -> Unit,
    add: (LocalDate) -> Unit,
    edit: (Event) -> Unit,
    delete: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val day = minOf(LocalDate.ofEpochDay(selectedEpochDay), today)
    val records = remember(events, zone) { stoolDays(events, zone) }
    val dayEvents = records[day].orEmpty()

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(STOOL_LABEL, style = MaterialTheme.typography.titleLarge)
                    Text(lastStool ?: "Записей пока нет", style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = close) { Text("Закрыть") }
            }
        }
        item {
            MarkedMonthCalendar(day, today, count = { records[it].orEmpty().size }, markerEmoji = STOOL_MARKER) {
                selectedEpochDay = it.toEpochDay()
            }
        }
        item {
            Text("$STOOL_MARKER — день, когда малыш покакал", style = MaterialTheme.typography.bodySmall)
        }
        item {
            Text(day.format(calendarDayName), style = MaterialTheme.typography.titleMedium)
            if (dayEvents.isEmpty()) Text("За этот день записей нет", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { add(day) }, enabled = !busy) { Text("Добавить запись") }
        }
        items(dayEvents, key = Event::id) { event -> DiaryEntryCard(event, busy, edit, delete) }
    }
}

@Composable
internal fun MarkedMonthCalendar(
    day: LocalDate,
    lastDay: LocalDate? = null,
    count: (LocalDate) -> Int,
    reaction: (LocalDate) -> Boolean = { false },
    markerEmoji: String? = null,
    select: (LocalDate) -> Unit,
) {
    val month = YearMonth.from(day)
    val weeks = remember(month) { calendarWeeks(month) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CalendarMonthButton("‹", "Предыдущий месяц") { select(day.minusMonths(1)) }
                Text(
                    month.format(calendarMonthName).replaceFirstChar { it.titlecase(calendarLocale) },
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium,
                )
                CalendarMonthButton("›", "Следующий месяц", enabled = lastDay == null || month < YearMonth.from(lastDay)) {
                    val next = day.plusMonths(1)
                    select(if (lastDay == null) next else minOf(next, lastDay))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                weekdays.forEach { weekday ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(weekday, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        if (date == null) {
                            Box(Modifier.weight(1f))
                        } else {
                            CalendarDay(
                                date, count(date), date == day, lastDay == null || date <= lastDay, reaction(date),
                                Modifier.weight(1f), markerEmoji, onClick = { select(date) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarMonthButton(arrow: String, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick, modifier = Modifier.semantics { contentDescription = description }, enabled = enabled) {
        Text(arrow, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun CalendarDay(
    date: LocalDate, count: Int, isSelected: Boolean, enabled: Boolean, reaction: Boolean,
    modifier: Modifier, markerEmoji: String?, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val foreground = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        isSelected -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    Column(
        modifier.heightIn(min = 48.dp)
            .padding(1.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) colors.primaryContainer else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "${date.format(calendarFullDayName)}, записей $count" +
                    (if (reaction) ", отмечена реакция" else "")
                selected = isSelected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(date.dayOfMonth.toString(), Modifier.clearAndSetSemantics {}, color = foreground)
        if (markerEmoji != null) {
            // Reserve the same line under every date, including unmarked days.
            Text(
                if (count > 0) markerEmoji else " ",
                modifier = Modifier.clearAndSetSemantics {},
                fontSize = 16.sp, lineHeight = 20.sp, maxLines = 1,
            )
        } else {
            Box(
                Modifier.size(5.dp)
                    .background(when {
                        reaction -> colors.error
                        count > 0 -> colors.primary
                        else -> Color.Transparent
                    }, CircleShape),
            )
        }
    }
}
