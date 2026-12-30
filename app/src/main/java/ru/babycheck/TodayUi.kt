package ru.babycheck

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val russian = Locale.forLanguageTag("ru")
private val todayDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", russian)
private val planDate = DateTimeFormatter.ofPattern("d MMMM", russian)
private val sleepClock = DateTimeFormatter.ofPattern("HH:mm")

@Composable
internal fun TodayView(
    summary: TodaySummary,
    rhythm: DayRhythm,
    zone: ZoneId,
    now: Long,
    busy: Boolean,
    profile: Profile,
    editProfile: () -> Unit,
    profileAge: String?,
    timerActive: Boolean,
    addEvent: (String) -> Unit,
    editEvent: (Event) -> Unit,
    quickSleep: () -> Unit,
    quickFeeding: () -> Unit,
    lastStool: String?,
    openStoolCalendar: () -> Unit,
    wake: WakePrediction,
    sleeping: Boolean,
    nextPlan: CareItem?,
    openPlanner: () -> Unit,
    latestMedicine: Event?,
    openWellbeing: () -> Unit,
    timerCard: @Composable () -> Unit,
    walkCard: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 2.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TodayHero(profile, editProfile, profileAge, summary.day)
        TodayActions(summary, rhythm.duration(RhythmKind.SLEEP), busy, quickSleep, quickFeeding, { addEvent(DIAPER) })
        walkCard()
        if (timerActive) timerCard()
        DaytimeCard(rhythm, now, zone)
        TodayRecordCard(wake.window?.let { "$it-е бодрствование" } ?: "Бодрствование", DiaryGlyph.SUN, Butter, busy) {
            when {
                sleeping -> Text("Таймер сна запущен", style = MaterialTheme.typography.bodyMedium)
                wake.wake == null -> Text("Прогноз появится после пробуждения", style = MaterialTheme.typography.bodyMedium)
                else -> {
                    Text("С последнего записанного пробуждения · ${diaryDuration(now - wake.wake)}", style = MaterialTheme.typography.bodyMedium)
                    val target = wake.target
                    val message = when {
                        target == null -> "Для ориентира нужны три промежутка между снами за последние 14 дней. Свой интервал можно указать в напоминаниях."
                        target <= now -> "Расчётное время сна уже прошло"
                        else -> "Сон около ${diaryDate(target).format(sleepClock)} · через ${diaryDuration(target - now)}"
                    }
                    Text(message, style = MaterialTheme.typography.titleMedium)
                    if (target != null) {
                        val basis = when {
                            wake.manual -> "Интервал задан вручную"
                            wake.sampleDays > 0 -> "По ${wake.window}-му ВБ за ${wake.sampleDays} дн. из последних 14"
                            else -> "По всем промежуткам, пока мало похожих дней"
                        }
                        Text("$basis · ${diaryDuration(target - wake.wake)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        PinSleepTimer()

        val planTime = nextPlan?.let { plan ->
            val date = if (plan.day == summary.day.toString()) "Сегодня"
                else LocalDate.parse(plan.day).format(planDate)
            listOf(date, plan.time).filter(String::isNotBlank).joinToString(" · ")
        }
        TodayShortcut(
            if (nextPlan == null) "Планер" else "Ближайшее дело",
            nextPlan?.title ?: "Ближайших дел нет", DiaryGlyph.CALENDAR, Peach, busy, openPlanner, footnote = planTime,
        )

        val feeding = summary.lastFeeding
        TodayRecordCard("Последнее кормление", DiaryGlyph.BOTTLE, Butter, busy, feeding?.let { { editEvent(it) } }) {
            if (feeding == null) {
                Text("Кормлений пока нет", style = MaterialTheme.typography.bodyMedium)
            } else {
                val since = (now - (feeding.end ?: feeding.start)).coerceAtLeast(0)
                val elapsed = if (since < 60_000) "только что" else "${diaryDuration(since)} назад"
                val label = when (feeding.kind) {
                    FORMULA -> feeding.value?.let { "$FORMULA · ${it.toString().removeSuffix(".0")} мл" } ?: FORMULA
                    SOLIDS -> listOfNotNull(feeding.foodObservation?.meal?.title ?: SOLIDS, feeding.detail).joinToString(" · ")
                    else -> feeding.kind
                }
                Text("$label · $elapsed", maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
            summary.lastBreastfeeding?.let { Text("Последняя грудь · ${it.detail}", style = MaterialTheme.typography.bodySmall) }
        }
        val wellbeing = latestMedicine?.let { "${it.detail} · ${it.dose}" }
            ?: "Температура, симптомы и лекарства"
        TodayShortcut("Самочувствие", wellbeing, DiaryGlyph.HEART, Rose, busy, openWellbeing,
            footnote = latestMedicine?.let { "Дано · ${diaryTimestamp(it.start)}" })
        TodayShortcut(STOOL_LABEL, lastStool ?: "Записей пока нет", DiaryGlyph.DIAPER, Mint, busy, openStoolCalendar)

        if (!timerActive) timerCard()
        summary.lastSleep?.let { sleep ->
            val end = checkNotNull(sleep.end)
            TodayRecordCard("Последний сон", DiaryGlyph.MOON, Lilac, busy, { editEvent(sleep) }) {
                Text("${diaryDuration(end - sleep.start)} · до ${diaryTimestamp(end)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(onClick = { addEvent(SLEEP) }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            Text("+ Добавить событие")
        }
    }
}

@Composable
private fun TodayHero(profile: Profile, editProfile: () -> Unit, profileAge: String?, day: LocalDate) {
    Surface(Modifier.fillMaxWidth().testTag("today-overview"), shape = MaterialTheme.shapes.extraLarge, color = Lilac.surface) {
        Row(
            Modifier.background(Brush.horizontalGradient(listOf(Lilac.surface, Color(0xFFE6D6FF))))
                .heightIn(min = 142.dp).padding(start = 18.dp, top = 18.dp, end = 12.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                val date = day.format(todayDate).replaceFirstChar { it.titlecase(russian) }
                Text(date, style = MaterialTheme.typography.labelLarge, color = Lilac.ink)
                Text(profile.name, style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (profileAge != null) {
                    Surface(shape = MaterialTheme.shapes.small, color = Color(0xFFFAF5FF)) {
                        Text(profileAge, Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            color = Lilac.ink, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            val density = LocalDensity.current
            if (profile.avatar.isNotEmpty()) {
                ProfilePhoto(profile.avatar, Modifier.size(if (density.fontScale < 1.6f) 92.dp else 62.dp).clickable(onClick = editProfile))
            } else if (density.fontScale < 1.6f) HeroSun(Modifier.size(92.dp).clickable(onClick = editProfile))
        }
    }
}

@Composable
private fun HeroSun(modifier: Modifier) {
    Canvas(modifier) {
        val center = Offset(size.width * 0.53f, size.height * 0.50f)
        drawCircle(Color(0xFFEFE6FF), size.minDimension * 0.47f, center)
        rotate(-14f, center) {
            val star = sparklePath(center.x, center.y, size.minDimension * 0.44f)
            drawPath(star, Color(0xFFFFFBF7), style = Stroke(width = 5.dp.toPx()))
            drawPath(star, Color(0xFFFFC873))
            val ink = Color(0xFF704225)
            drawCircle(ink, 1.6.dp.toPx(), center + Offset(-6.dp.toPx(), -2.dp.toPx()))
            drawCircle(ink, 1.6.dp.toPx(), center + Offset(6.dp.toPx(), -2.dp.toPx()))
            drawArc(ink, 5f, 170f, useCenter = false,
                topLeft = center + Offset(-3.5.dp.toPx(), 1.dp.toPx()), size = Size(7.dp.toPx(), 5.dp.toPx()),
                style = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round))
        }
        drawPath(sparklePath(size.width * 0.17f, size.height * 0.20f, 7.dp.toPx()), Color(0xFFB7D987))
        drawPath(sparklePath(size.width * 0.85f, size.height * 0.76f, 8.dp.toPx()), Color(0xFFF49FBB))
        drawCircle(Color.White, 2.dp.toPx(), Offset(size.width * 0.17f, size.height * 0.75f))
    }
}

@Composable
private fun TodayActions(summary: TodaySummary, sleepMs: Long, busy: Boolean, sleep: () -> Unit, feed: () -> Unit, diaper: () -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val sleepValue = "За сутки · ${diaryDuration(sleepMs)}"
        val feedValue = "${summary.feedingCount} за день"
        val diaperValue = "${summary.diaperCount} за день"
        if (maxWidth < 304.dp || fontScale >= 1.25f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TodayShortcut(SLEEP, sleepValue, DiaryGlyph.MOON, Lilac, busy, sleep, Modifier.testTag("quick-sleep"))
                TodayShortcut("Кормление", feedValue, DiaryGlyph.BOTTLE, Rose, busy, feed)
                TodayShortcut(DIAPER, diaperValue, DiaryGlyph.DIAPER, Mint, busy, diaper)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TodayActionTile(SLEEP, sleepValue, DiaryGlyph.MOON, Lilac, !busy, sleep,
                    Modifier.weight(1f).testTag("quick-sleep"))
                TodayActionTile("Кормление", feedValue, DiaryGlyph.BOTTLE, Rose, !busy, feed, Modifier.weight(1f))
                TodayActionTile(DIAPER, diaperValue, DiaryGlyph.DIAPER, Mint, !busy, diaper, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TodayActionTile(
    title: String,
    value: String,
    glyph: DiaryGlyph,
    tint: DiaryTint,
    enabled: Boolean,
    click: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(onClick = click, enabled = enabled, modifier = modifier.heightIn(min = 106.dp),
        colors = CardDefaults.cardColors(containerColor = tint.surface)) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            DiarySticker(glyph, tint, Modifier.size(32.dp))
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.bodySmall, color = tint.ink)
        }
    }
}

@Composable
private fun TodayShortcut(
    title: String,
    description: String,
    glyph: DiaryGlyph,
    tint: DiaryTint,
    busy: Boolean,
    click: () -> Unit,
    modifier: Modifier = Modifier,
    footnote: String? = null,
) {
    Card(onClick = click, enabled = !busy, modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = tint.surface)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DiarySticker(glyph, tint, Modifier.size(40.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = tint.ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (footnote != null) Text(footnote, style = MaterialTheme.typography.labelMedium, color = tint.ink)
            }
            DiaryIcon(DiaryGlyph.CHEVRON, tint.ink, Modifier.size(17.dp))
        }
    }
}

@Composable
private fun TodayRecordCard(
    title: String,
    glyph: DiaryGlyph,
    tint: DiaryTint,
    busy: Boolean,
    edit: (() -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiarySticker(glyph, tint, Modifier.size(36.dp))
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (edit != null) TextButton(onClick = edit, enabled = !busy) { Text("Изменить") }
            }
            body()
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
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = if (active == null) Sky.surface else Lilac.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

@Composable
internal fun WalkCard(
    active: DiaryTimer?, totals: WalkDay, now: Long, busy: Boolean,
    start: () -> Unit, finish: (String) -> Unit, manual: () -> Unit,
) {
    val tint = if (active == null) Sky else Mint
    Card(Modifier.fillMaxWidth().testTag("walk-card"),
        colors = CardDefaults.cardColors(containerColor = tint.surface)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DiarySticker(DiaryGlyph.WALK, tint, Modifier.size(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(WALK, style = MaterialTheme.typography.titleMedium)
                    if (active != null) Text(walkClock(now - active.start), color = tint.ink,
                        style = MaterialTheme.typography.titleLarge)
                }
                Button(onClick = { if (active == null) start() else finish(active.id) },
                    enabled = !busy, modifier = Modifier.testTag("walk-toggle"),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(if (active == null) "Гулять" else "Завершить")
                }
            }
            if (totals.outside > 0) Text("Сегодня · ${totals.label()}", style = MaterialTheme.typography.bodyMedium, color = tint.ink)
            if (active != null) {
                Text("С ${diaryDate(active.start).format(sleepClock)} · Таймер сна работает отдельно",
                    style = MaterialTheme.typography.bodySmall, color = tint.ink)
            } else {
                TextButton(onClick = manual, enabled = !busy, modifier = Modifier.testTag("walk-manual")) {
                    Text("Записать прогулку вручную")
                }
            }
        }
    }
}
