package ru.babycheck

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val reportDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val reportTimestamp = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

internal fun writeReportPdf(report: DiaryReport, output: OutputStream) {
    val document = PdfDocument()
    try {
        val pages = ReportPages(document)
        try {
            pages.render(report)
        } finally {
            pages.finishPage()
        }
        document.writeTo(output)
    } finally {
        document.close()
    }
}

private const val PAGE_WIDTH = 595
private const val PAGE_HEIGHT = 842
private const val PAGE_MARGIN = 42f
private const val CONTENT_BOTTOM = PAGE_HEIGHT - 54f
private const val CHART_HEIGHT = 148f

private class ReportPages(private val document: PdfDocument) {
    private val accent = Color.rgb(38, 91, 77)
    private val ink = Color.rgb(33, 45, 43)
    private val muted = Color.rgb(76, 91, 86)
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(218, 227, 223) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; strokeWidth = 2f }
    private val title = textPaint(26f, ink, bold = true)
    private val heading = textPaint(16f, accent, bold = true)
    private val body = textPaint(12f, ink)
    private val secondary = textPaint(11f, muted)
    private val label = textPaint(9f, muted)
    private var page: PdfDocument.Page? = null
    private var pageNumber = 0
    private var y = PAGE_MARGIN
    private val canvas: Canvas get() = checkNotNull(page).canvas

    fun render(report: DiaryReport) {
        nextPage()
        paragraph("Отчёт для педиатра", title)
        paragraph("${report.period.first.format(reportDateFormat)} — ${report.period.last.format(reportDateFormat)}", secondary)
        paragraph("Ребёнок · ${report.profile.name}", body, gap = 2f)
        runCatching { LocalDate.parse(report.profile.birthday) }.getOrNull()?.let { birth ->
            paragraph("Дата рождения · ${birth.format(reportDateFormat)}", secondary)
        }

        section("За выбранный период")
        val breast = report.feedings.count { it.kind == BREASTFEEDING }
        val formula = report.feedings.filter { it.kind == FORMULA }
        val solids = report.feedings.count { it.kind == SOLIDS }
        val totalMl = formula.mapNotNull(Event::value).fold(BigDecimal.ZERO) { total, amount ->
            total.add(BigDecimal.valueOf(amount))
        }
        paragraph("Записанный сон · ${diaryDuration(report.sleep.sumOf(SleepDay::totalMs))} · дней с записями ${report.sleep.size}", body)
        paragraph("Грудное кормление · $breast   /   Смесь · ${formula.size}   /   Прикорм · $solids", body)
        if (formula.isNotEmpty()) paragraph("Всего смеси по записям · ${totalMl.stripTrailingZeros().toPlainString().replace('.', ',')} мл", body)

        measurementChart("Рост · см", report.heights, report)
        measurementChart("Вес · кг", report.weights, report)

        if (report.heights.isNotEmpty() || report.weights.isNotEmpty()) {
            section("Измерения")
            (report.heights + report.weights).sortedBy(Event::start).forEach { event ->
                val unit = if (event.kind == "Рост") "см" else "кг"
                paragraph("${stamp(event.start, report)} · ${event.kind} · ${decimal(checkNotNull(event.value))} $unit", body)
            }
        }

        section("Сон по дням")
        if (report.sleep.isEmpty()) paragraph("За период записей сна нет.", secondary)
        report.sleep.forEach { day ->
            paragraph("${day.day.format(reportDateFormat)} · ${diaryDuration(day.totalMs)} · сессий ${day.sessions}", body)
        }

        section("Кормления и прикорм")
        if (report.feedings.isEmpty()) paragraph("За период записей кормления нет.", secondary)
        report.feedings.forEach { event ->
            val details = listOfNotNull(
                stamp(event.start, report),
                event.kind,
                event.foodObservation?.mealSummary?.takeIf(String::isNotBlank),
                event.detail.takeIf(String::isNotBlank),
                event.value?.let { "${decimal(it)} ${if (event.kind == FORMULA) "мл" else "г"}" },
                event.end?.takeIf { event.kind == BREASTFEEDING }?.let { diaryDuration(it - event.start) },
            )
            val note = event.note.takeIf(String::isNotBlank)
            paragraph(details.joinToString(" · "), body, gap = if (note == null) 7f else 2f, keepWithNext = if (note == null) 0f else 13f)
            note?.let {
                val caption = if (event.kind == SOLIDS) "Реакция и заметки" else "Заметки"
                paragraph("$caption · $it", secondary)
            }
        }
    }

    private fun measurementChart(name: String, measurements: List<Event>, report: DiaryReport) {
        ensureSpace(if (measurements.isEmpty()) 48f else CHART_HEIGHT + 45f)
        section(name)
        if (measurements.isEmpty()) {
            paragraph("За период измерений нет.", secondary)
            return
        }

        val plot = RectF(PAGE_MARGIN + 60f, y + 9f, PAGE_WIDTH - PAGE_MARGIN - 8f, y + CHART_HEIGHT - 24f)
        val min = measurements.minOf { checkNotNull(it.value) }
        val max = measurements.maxOf { checkNotNull(it.value) }
        val span = max - min
        val intervalStart = report.period.first.atStartOfDay(report.zone).toInstant().toEpochMilli()
        val intervalEnd = report.period.last.plusDays(1).atStartOfDay(report.zone).toInstant().toEpochMilli()
        val duration = (intervalEnd - intervalStart).coerceAtLeast(1L).toDouble()
        fun placeY(fraction: Double): Float = plot.bottom - plot.height() * fraction.toFloat()

        label.textAlign = Paint.Align.RIGHT
        val fractions = if (span == 0.0) listOf(0.5) else listOf(0.0, 0.5, 1.0)
        fractions.forEach { fraction ->
            val tick = min + span * fraction
            val text = decimal(tick).takeIf { label.measureText(it) <= 52f }
                ?: String.format(Locale.ROOT, "%.2g", tick).replace('.', ',')
            val tickY = placeY(fraction)
            canvas.drawLine(plot.left, tickY, plot.right, tickY, grid)
            canvas.drawText(text, plot.left - 7f, tickY + 3f, label)
        }
        canvas.drawLine(plot.left, plot.top, plot.left, plot.bottom, grid)
        canvas.drawLine(plot.left, plot.bottom, plot.right, plot.bottom, grid)

        var previousX = 0f
        var previousY = 0f
        measurements.forEachIndexed { index, event ->
            val x = plot.left + plot.width() * ((event.start - intervalStart) / duration).toFloat().coerceIn(0f, 1f)
            val ratio = if (span == 0.0) 0.5 else (checkNotNull(event.value) - min) / span
            val pointY = placeY(ratio)
            if (index > 0) canvas.drawLine(previousX, previousY, x, pointY, line)
            canvas.drawCircle(x, pointY, 2.8f, line)
            previousX = x
            previousY = pointY
        }

        if (report.period.first == report.period.last) {
            label.textAlign = Paint.Align.CENTER
            canvas.drawText(report.period.first.format(reportDateFormat), plot.centerX(), plot.bottom + 16f, label)
        } else {
            label.textAlign = Paint.Align.LEFT
            canvas.drawText(report.period.first.format(reportDateFormat), plot.left, plot.bottom + 16f, label)
            label.textAlign = Paint.Align.RIGHT
            canvas.drawText(report.period.last.format(reportDateFormat), plot.right, plot.bottom + 16f, label)
        }
        y += CHART_HEIGHT
    }

    private fun section(name: String) {
        ensureSpace(44f)
        y += 7f
        paragraph(name, heading, gap = 5f, keepWithNext = 16f)
    }

    private fun paragraph(value: String, paint: TextPaint, gap: Float = 7f, keepWithNext: Float = 0f) {
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, (PAGE_WIDTH - 2 * PAGE_MARGIN).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        var firstLine = 0
        while (firstLine < layout.lineCount) {
            val top = layout.getLineTop(firstLine)
            ensureSpace((layout.getLineBottom(firstLine) - top).toFloat() + keepWithNext)
            var lastLine = firstLine
            while (lastLine + 1 < layout.lineCount && y + layout.getLineBottom(lastLine + 1) - top <= CONTENT_BOTTOM) {
                lastLine++
            }
            val height = layout.getLineBottom(lastLine) - top
            val checkpoint = canvas.save()
            canvas.clipRect(PAGE_MARGIN, y, PAGE_WIDTH - PAGE_MARGIN, y + height)
            canvas.translate(PAGE_MARGIN, y - top)
            layout.draw(canvas)
            canvas.restoreToCount(checkpoint)
            y += height
            firstLine = lastLine + 1
        }
        y += gap
    }

    private fun ensureSpace(height: Float) {
        if (y + height > CONTENT_BOTTOM) nextPage()
    }

    private fun nextPage() {
        finishPage()
        pageNumber++
        page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        y = PAGE_MARGIN
    }

    fun finishPage() {
        val current = page ?: return
        val baseline = PAGE_HEIGHT - 27f
        label.textAlign = Paint.Align.LEFT
        current.canvas.drawText("Дневник малыша", PAGE_MARGIN, baseline, label)
        label.textAlign = Paint.Align.RIGHT
        current.canvas.drawText(pageNumber.toString(), PAGE_WIDTH - PAGE_MARGIN, baseline, label)
        document.finishPage(current)
        page = null
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun stamp(ms: Long, report: DiaryReport) = Instant.ofEpochMilli(ms).atZone(report.zone).format(reportTimestamp)
    private fun decimal(value: Double) = value.toString().removeSuffix(".0").replace('.', ',')
}
