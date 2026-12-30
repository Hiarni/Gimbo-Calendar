package de.luma.calendar.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import de.luma.calendar.model.ShiftExport
import de.luma.calendar.model.ShiftExportLabels
import de.luma.calendar.model.ShiftExports
import java.io.OutputStream
import java.time.LocalDate
import java.util.Locale

data class PdfPageLayout(val rows: IntRange, val summary: Boolean, val lines: IntRange = IntRange.EMPTY)

object ShiftExportPdf {
    const val WIDTH = 595
    const val HEIGHT = 842
    private const val MARGIN = 36f
    private const val SUMMARY = 300f
    private const val FIRST_TOP = 118f
    private const val OTHER_TOP = 62f
    private const val BOTTOM = 800f
    private const val HEAD = 18f
    private const val ROW = 13.5f
    private const val LINE = 15f
    private val WEIGHTS = floatArrayOf(58f, 24f, 66f, 30f, 30f, 36f, 32f, 38f, 38f, 50f, 50f, 0f)

    fun summaryHeight(lines: Int) = ROW + 14f + lines * LINE

    fun layout(rows: Int, summaryLines: Int): List<PdfPageLayout> {
        val pages = ArrayList<PdfPageLayout>()
        var next = 0
        while (true) {
            val top = (if (pages.isEmpty()) FIRST_TOP else OTHER_TOP) + HEAD
            val capacity = ((BOTTOM - top) / ROW).toInt().coerceAtLeast(1)
            val take = minOf(capacity, rows - next)
            val used = top + take * ROW
            val last = next + take >= rows
            val fits = last && BOTTOM - used >= summaryHeight(summaryLines)
            pages += PdfPageLayout(next until next + take, fits, if (fits) 0 until summaryLines else IntRange.EMPTY)
            next += take
            if (fits) return pages
            if (last) {
                val most = ((BOTTOM - OTHER_TOP - summaryHeight(0)) / LINE).toInt()
                (0..(summaryLines - 1).coerceAtLeast(0) step most).forEach { pages += PdfPageLayout(IntRange.EMPTY, true, it until minOf(it + most, summaryLines)) }
                return pages
            }
        }
    }

    internal fun widths(is24Hour: Boolean = true): FloatArray {
        val weights = WEIGHTS.copyOf().also { if (!is24Hour) { it[3] = 40f; it[4] = 40f } }
        val usable = WIDTH - 2 * MARGIN
        val fixed = weights.sum()
        return weights.map { if (it == 0f) usable - fixed else it }.toFloatArray()
    }

    private fun fit(text: String, paint: Paint, width: Float): String {
        if (paint.measureText(text) <= width) return text
        val count = paint.breakText(text, true, (width - paint.measureText("…")).coerceAtLeast(0f), null)
        return text.take(count).trimEnd() + "…"
    }

    private fun Canvas.cells(values: List<String>, y: Float, paint: Paint, widths: FloatArray) {
        var x = MARGIN
        values.forEachIndexed { i, value ->
            val w = widths[i]; val inner = w - 4f
            val text = fit(value, paint, inner)
            if (i in ShiftExports.NUMERIC) drawText(text, x + w - 2f - paint.measureText(text), y, paint) else drawText(text, x + 2f, y, paint)
            x += w
        }
    }

    fun write(export: ShiftExport, labels: ShiftExportLabels, locale: Locale, out: OutputStream, created: LocalDate = LocalDate.now(), is24Hour: Boolean = true): Int {
        val document = PdfDocument()
        try {
            val pages = draw(export, labels, locale, created, is24Hour) { index, paint ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create())
                paint(page.canvas)
                document.finishPage(page)
            }
            document.writeTo(out)
            return pages
        } finally { document.close() }
    }

    fun dates(locale: Locale): java.time.format.DateTimeFormatter = if (locale.language == "de") ShiftExports.dateFormat(locale) else de.luma.calendar.i18n.Formats.pattern(locale, "yMMdd")
    fun clock(locale: Locale, is24Hour: Boolean): java.time.format.DateTimeFormatter = de.luma.calendar.i18n.Formats.pattern(locale, if (is24Hour) "Hm" else "hm")

    fun draw(export: ShiftExport, labels: ShiftExportLabels, locale: Locale, created: LocalDate, is24Hour: Boolean = true, page: (Int, (Canvas) -> Unit) -> Unit): Int {
        val dates = dates(locale)
        val rows = ShiftExports.rows(export, labels, locale, dates, clock(locale, is24Hour))
        val summary = ShiftExports.summary(export, labels, locale, signed = true)
        val pages = layout(rows.size, summary.size)
        val widths = widths(is24Hour)
        val ink = 0xFF1C1B1F.toInt(); val soft = 0xFF5F5B66.toInt(); val rule = 0xFFD9D5DE.toInt(); val band = 0xFFF3F0F6.toInt(); val mark = 0xFFFBEDEA.toInt()
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 16f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = ink }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8.5f; color = soft }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = ink }
        val bold = Paint(body).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val head = Paint(bold).apply { color = soft; textSize = 7.5f }
        val fill = Paint().apply { style = Paint.Style.FILL }
        pages.forEachIndexed { index, layout ->
            page(index) { canvas ->
                var y: Float
                if (index == 0) {
                    canvas.drawText(fit("${labels.title} · ${export.plan.name}", title, WIDTH - 2 * MARGIN), MARGIN, 58f, title)
                    canvas.drawText("${labels.period}: ${ShiftExports.range(export, locale, dates)}", MARGIN, 78f, small)
                    canvas.drawText(String.format(locale, labels.created, created.format(dates)), MARGIN, 92f, small)
                    y = FIRST_TOP
                } else {
                    canvas.drawText(fit("${labels.title} · ${export.plan.name} · ${ShiftExports.range(export, locale, dates)}", small, WIDTH - 2 * MARGIN), MARGIN, 44f, small)
                    y = OTHER_TOP
                }
                if (!layout.rows.isEmpty() || index == 0) {
                    fill.color = band; canvas.drawRect(MARGIN, y, WIDTH - MARGIN, y + HEAD, fill)
                    canvas.cells(ShiftExports.header(labels), y + 12f, head, widths)
                    y += HEAD
                }
                layout.rows.forEach { i ->
                    val row = export.period.days[i]
                    val special = row.holiday || row.day.date.dayOfWeek == java.time.DayOfWeek.SUNDAY
                    if (special) { fill.color = mark; canvas.drawRect(MARGIN, y, WIDTH - MARGIN, y + ROW, fill) }
                    row.day.type?.let { type -> fill.color = type.color.toInt(); canvas.drawRect(MARGIN + widths[0] + widths[1], y + 3f, MARGIN + widths[0] + widths[1] + 2.5f, y + ROW - 3f, fill) }
                    canvas.cells(rows[i], y + 9.5f, body, widths)
                    fill.color = rule; canvas.drawRect(MARGIN, y + ROW - .4f, WIDTH - MARGIN, y + ROW, fill)
                    y += ROW
                }
                if (layout.summary) {
                    if (layout.lines.first == 0) {
                        fill.color = band; canvas.drawRect(MARGIN, y, WIDTH - MARGIN, y + ROW, fill)
                        canvas.cells(ShiftExports.sumRow(export, labels, locale), y + 9.5f, bold, widths)
                        y += ROW + 14f
                    }
                    summary.slice(layout.lines).forEach { (label, value) ->
                        canvas.drawText(fit(label, body, SUMMARY - bold.measureText(value) - 8f), MARGIN, y + 10f, body)
                        canvas.drawText(value, MARGIN + SUMMARY - bold.measureText(value), y + 10f, bold)
                        y += LINE
                    }
                }
                val footer = String.format(locale, labels.page, index + 1, pages.size)
                canvas.drawText(footer, WIDTH - MARGIN - small.measureText(footer), HEIGHT - 24f, small)
            }
        }
        return pages.size
    }
}
