package ru.babycheck

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class ReportPdfTest {
    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun reportKeepsRussianTextAndLongNotesAcrossPages() {
        val date = LocalDate.of(2026, 12, 8)
        val zone = ZoneId.of("Europe/Moscow")
        val start = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val note = "Начало заметки. " + "Запись о самочувствии ребёнка. ".repeat(220) + "Конец заметки."
        val report = diaryReport(
            listOf(
                Event(kind = "Рост", start = start, value = 69.5),
                Event(kind = "Вес", start = start, value = 7.8),
                Event(kind = SOLIDS, start = start, detail = "Кабачок", note = note),
            ),
            Profile("Миша", "2026-04-04"), ReportPeriod(date, date), zone,
        )
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("report-check-", ".pdf", cache)
        try {
            file.outputStream().use { writeReportPdf(report, it) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            PdfRenderer(descriptor).use { renderer ->
                assertTrue(renderer.pageCount > 1)
                val text = (0 until renderer.pageCount).joinToString(" ") { index ->
                    renderer.openPage(index).use { page -> page.textContents.joinToString(" ") { it.text } }
                }.replace(Regex("\\s+"), " ")
                listOf("Миша", "69,5", "7,8", "Кабачок", "Начало заметки", "Конец заметки").forEach {
                    assertTrue("Missing report text: $it", text.contains(it))
                }
            }
        } finally {
            file.delete()
        }
    }
}
