package ru.babycheck

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

internal data class GrowthBand(val low: Double, val median: Double, val high: Double)
private data class Measurement(val date: LocalDate, val value: Double)
private val chartDate = DateTimeFormatter.ofPattern("dd.MM.yy")
private fun number(n: Double) = String.format(Locale.ROOT, "%.2f", n).trimEnd('0').trimEnd('.').replace('.', ',')

internal fun parseBands(lines: Sequence<String>) = lines.map { row ->
    val parts = row.split(',')
    GrowthBand(parts[0].toDouble(), parts[1].toDouble(), parts[2].toDouble())
}.toList()

@Composable
internal fun ChartsPage(
    all: List<Event>, now: Long, sleepStart: Long?, profile: Profile, openProfile: () -> Unit, add: (String) -> Unit,
) {
    var growth by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!growth, { growth = false }, label = { Text("Сон") })
        FilterChip(growth, { growth = true }, label = { Text("Рост и вес") })
    }
    key(growth) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (growth) GrowthCharts(all, profile, openProfile, add) else SleepChart(all, now, sleepStart)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GrowthCharts(all: List<Event>, profile: Profile, openProfile: () -> Unit, add: (String) -> Unit) {
    val birth = profile.birthday.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) }
    val sex = profile.growthSex
    val enabled = birth != null && sex.isNotBlank()
    Text("Рост и вес", style = MaterialTheme.typography.titleLarge)
    TextButton(onClick = openProfile) {
        Text(if (enabled) "ВОЗ · ${if (sex == "girl") "девочки" else "мальчики"} · изменить"
            else "Указать дату рождения и выбрать таблицы ВОЗ")
    }
    if (enabled) {
        Text("Закрашенная область — с 3-го по 97-й перцентиль ВОЗ, линия внутри — медиана. До двух лет измеряют длину лёжа, затем рост стоя.", style = MaterialTheme.typography.bodySmall)
    }
    Text("График помогает следить за динамикой. Оценивать развитие ребёнка лучше вместе с педиатром.", style = MaterialTheme.typography.bodySmall)
    for (kind in listOf("Рост", "Вес")) {
        val points = remember(all, kind) {
            all.filter { it.kind == kind && it.value != null }.sortedBy { it.start }
                .map { Measurement(diaryDate(it.start).toLocalDate(), checkNotNull(it.value)) }
        }
        val assets = LocalContext.current.assets
        val bands by produceState<List<GrowthBand>>(emptyList(), sex, enabled, kind, points.isEmpty()) {
            value = emptyList()
            if (enabled && points.isNotEmpty()) value = withContext(Dispatchers.IO) {
                val metric = if (kind == "Рост") "height" else "weight"
                assets.open("growth/$metric-$sex.csv").bufferedReader().useLines { parseBands(it) }
            }
        }
        val unit = if (kind == "Рост") "см" else "кг"
        val tint = if (kind == "Рост") Lilac else Peach
        Card(Modifier.fillMaxWidth().padding(top = 14.dp), colors = CardDefaults.cardColors(containerColor = tint.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$kind · $unit", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = { add(kind) }) { Text("＋ Замер") }
                }
                if (points.isEmpty()) {
                    Text("Добавьте первый замер, чтобы увидеть график.")
                } else {
                    val last = points.last()
                    Text("${number(last.value)} $unit · ${last.date.format(chartDate)}", style = MaterialTheme.typography.titleMedium, color = tint.ink)
                    GrowthPlot(points, birth, bands, tint, kind)
                    if (enabled && bands.isNotEmpty() && birth != null) {
                        val ref = bands.getOrNull((last.date.toEpochDay() - birth.toEpochDay()).toInt())
                        Text(if (ref == null) "Таблица ВОЗ доступна от рождения до 5 лет."
                            else "На дату замера · ВОЗ ${number(ref.low)}–${number(ref.high)} $unit, медиана ${number(ref.median)} $unit",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    var expanded by rememberSaveable { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Свернуть" else "Замеры · ${points.size}") }
                    if (expanded) points.asReversed().forEach { point ->
                        Text("${point.date.format(chartDate)} · ${number(point.value)} $unit")
                    }
                }
            }
        }
    }
}

@Composable
private fun GrowthPlot(points: List<Measurement>, birth: LocalDate?, bands: List<GrowthBand>, tint: DiaryTint, kind: String) {
    val start = points.first().date.toEpochDay()
    val end = maxOf(start + 14, points.last().date.toEpochDay())
    val refStart = birth?.toEpochDay() ?: start
    val refs = remember(start, end, refStart, bands) {
        bands.indices.filter { refStart + it in start..end }
    }
    val low = floor(minOf(points.minOf { it.value }, refs.minOfOrNull { bands[it].low } ?: Double.MAX_VALUE))
    val high = maxOf(low + 1, ceil(maxOf(points.maxOf { it.value }, refs.maxOfOrNull { bands[it].high } ?: 0.0)))
    Row(Modifier.fillMaxWidth().height(170.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            listOf(high, (low + high) / 2, low).forEach { Text(number(it), style = MaterialTheme.typography.labelSmall) }
        }
        Canvas(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp, horizontal = 5.dp)
            .semantics { contentDescription = "$kind по датам, замеров ${points.size}" }) {
            fun xy(day: Long, value: Double) = Offset(
                size.width * ((day - start).toFloat() / (end - start)),
                size.height * ((high - value) / (high - low)).toFloat(),
            )
            for (v in listOf(low, (low + high) / 2, high)) {
                drawLine(tint.ink.copy(alpha = 0.2f), xy(start, v), xy(end, v), 1.dp.toPx())
            }
            if (refs.size >= 2) {
                val area = Path()
                val median = Path()
                refs.forEachIndexed { index, i ->
                    val upper = xy(refStart + i, bands[i].high)
                    val mid = xy(refStart + i, bands[i].median)
                    if (index == 0) {
                        area.moveTo(upper.x, upper.y)
                        median.moveTo(mid.x, mid.y)
                    } else {
                        area.lineTo(upper.x, upper.y)
                        median.lineTo(mid.x, mid.y)
                    }
                }
                for (i in refs.asReversed()) {
                    val lower = xy(refStart + i, bands[i].low)
                    area.lineTo(lower.x, lower.y)
                }
                area.close()
                drawPath(area, tint.sticker)
                drawPath(median, tint.ink.copy(alpha = 0.45f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            val positions = points.map { xy(it.date.toEpochDay(), it.value) }
            positions.zipWithNext().forEach { (a, b) -> drawLine(tint.ink, a, b, 2.dp.toPx()) }
            positions.forEach { drawCircle(tint.ink, 4.dp.toPx(), it) }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(LocalDate.ofEpochDay(start).format(chartDate), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
        Text(LocalDate.ofEpochDay(end).format(chartDate), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall)
    }
}
