package ru.babycheck

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sleepInk = Color(0xFF7953B5)
private val wakeInk = Color(0xFFD89034)
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm")
private val rhythmDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SleepTimelineCard(
    rhythm: DayRhythm,
    savedDay: SleepDay,
    now: Long,
    zone: ZoneId,
    today: LocalDate,
    changeDay: (LocalDate) -> Unit,
    pickDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val emptyTrack = MaterialTheme.colorScheme.surfaceContainerHighest
    OutlinedCard(
        modifier.fillMaxWidth().testTag("sleep-timeline"),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { changeDay(rhythm.day.minusDays(1)) },
                    modifier = Modifier.semantics { contentDescription = "Предыдущий день" },
                ) { DiaryIcon(DiaryGlyph.CHEVRON, Lilac.ink, Modifier.rotate(180f)) }
                TextButton(onClick = pickDay, modifier = Modifier.weight(1f)) {
                    Text(rhythm.day.format(rhythmDate), textAlign = TextAlign.Center)
                }
                IconButton(
                    onClick = { changeDay(rhythm.day.plusDays(1)) },
                    enabled = rhythm.day < today,
                    modifier = Modifier.semantics { contentDescription = "Следующий день" },
                ) { DiaryIcon(DiaryGlyph.CHEVRON, if (rhythm.day < today) Lilac.ink else MaterialTheme.colorScheme.outline) }
            }
            DaytimeCard(rhythm, now, zone)
            HorizontalDivider()
            Text("За сутки · с 00:00", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RhythmTotal("Сон", rhythm.duration(RhythmKind.SLEEP), Lilac, DiaryGlyph.MOON, Modifier.weight(1f))
                RhythmTotal("Бодрствование", rhythm.duration(RhythmKind.AWAKE), Butter, DiaryGlyph.SUN, Modifier.weight(1f))
            }
            RhythmTrack(rhythm, zone, emptyTrack)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RhythmLegend("Сон", sleepInk)
                RhythmLegend("Бодрствование", wakeInk)
                RhythmLegend("Нет данных", emptyTrack)
            }
            if (savedDay.sessions > 0) {
                Text(
                    "Завершённых снов · ${savedDay.sessions} · В среднем ${diaryDuration(savedDay.averageMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (rhythm.segments.isEmpty()) {
                Text("За этот день пока нет отрезков", style = MaterialTheme.typography.bodyMedium)
            } else {
                HorizontalDivider()
                rhythm.segments.forEach { segment -> RhythmEntry(segment, rhythm.end, zone) }
            }
            Text(
                "За сутки учитываем все записанные сны и промежутки между ними, включая ночные. Серые участки без данных не входят в расчёт.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun RhythmTotal(title: String, ms: Long, tint: DiaryTint, glyph: DiaryGlyph, modifier: Modifier, showZero: Boolean = false) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = tint.surface) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DiarySticker(glyph, tint, Modifier.size(29.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, color = tint.ink)
            Text(if (showZero || ms > 0) diaryDuration(ms) else "—", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun RhythmTrack(rhythm: DayRhythm, zone: ZoneId, emptyTrack: Color) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val trackWidth = maxWidth
        val compact = trackWidth < 260.dp || fontScale >= 1.4f
        val labelWidth = if (fontScale >= 1.4f) 66.dp else 42.dp
        val hours = if (compact) listOf(0, 12, 24) else listOf(0, 6, 12, 18, 24)
        val labels = hours.map { hour ->
            val time = if (hour == 24) rhythm.end else rhythm.day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
            rhythm.position(time)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Canvas(
                Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp))
                    .semantics { contentDescription = "Шкала сна и бодрствования за сутки" },
            ) {
                drawRect(emptyTrack)
                rhythm.segments.forEach { segment ->
                    val start = rhythm.position(segment.start) * size.width
                    val end = rhythm.position(segment.end) * size.width
                    drawRect(
                        if (segment.kind == RhythmKind.SLEEP) sleepInk else wakeInk,
                        topLeft = Offset(start, 0f), size = Size(end - start, size.height),
                    )
                }
                labels.drop(1).dropLast(1).forEach { position ->
                    val x = position * size.width
                    drawLine(Color.White.copy(alpha = 0.65f), Offset(x, 0f), Offset(x, 5.dp.toPx()), 1.dp.toPx())
                }
            }
            Box(Modifier.fillMaxWidth()) {
                hours.forEachIndexed { index, hour ->
                    val x = (trackWidth * labels[index] - labelWidth / 2)
                        .coerceIn(0.dp, (trackWidth - labelWidth).coerceAtLeast(0.dp))
                    Text(
                        "${hour.toString().padStart(2, '0')}:00",
                        modifier = Modifier.offset(x = x).width(labelWidth),
                        textAlign = when (hour) { 0 -> TextAlign.Start; 24 -> TextAlign.End; else -> TextAlign.Center },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun RhythmLegend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun RhythmEntry(segment: RhythmSegment, endOfDay: Long, zone: ZoneId) {
    val sleep = segment.kind == RhythmKind.SLEEP
    val tint = if (sleep) Lilac else Butter
    val title = if (sleep) "Сон" else "Бодрствование"
    fun clock(at: Long): String = Instant.ofEpochMilli(at).atZone(zone).format(clockFormat)
    val until = if (segment.end == endOfDay) "24:00" else clock(segment.end)
    Row(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DiarySticker(if (sleep) DiaryGlyph.MOON else DiaryGlyph.SUN, tint, Modifier.size(32.dp))
        Column(Modifier.weight(1f)) {
            Text(if (segment.ongoing && segment.end != endOfDay) "$title · сейчас" else title, style = MaterialTheme.typography.labelLarge)
            Text("${clock(segment.start)} — $until", style = MaterialTheme.typography.bodySmall)
        }
        Text(diaryDuration(segment.duration), style = MaterialTheme.typography.labelLarge)
    }
}
