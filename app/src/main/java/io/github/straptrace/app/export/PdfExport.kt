package io.github.straptrace.app.export

import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import io.github.straptrace.app.core.DISCLAIMER
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.describe
import io.github.straptrace.app.core.formatDateTime
import io.github.straptrace.app.core.formatDuration
import io.github.straptrace.app.core.gapSummary
import java.io.OutputStream

/** A summary page followed by ECG strips at the usual 25 mm/s and 10 mm/mV, on landscape A4. */
object PdfExport {
    private const val PAGE_WIDTH = 842
    private const val PAGE_HEIGHT = 595
    private const val MM = 72f / 25.4f
    private const val MARGIN = 40f
    private const val STRIP_HEIGHT_MM = 40
    private const val STRIPS_PER_PAGE = 4
    private const val MAX_SHOWN_NS = 30 * 60 * 1_000_000_000L

    fun write(data: SessionData, out: OutputStream) {
        val document = PdfDocument()
        try {
            var pageNumber = 1
            fun page(draw: (Canvas) -> Unit) {
                val page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber++).create()
                )
                draw(page.canvas)
                document.finishPage(page)
            }
            page { drawSummary(it, data) }
            val strips = ((minOf(data.durationNs, MAX_SHOWN_NS) + EcgStrip.SPAN_NS - 1) / EcgStrip.SPAN_NS).toInt()
            for (first in 0 until strips step STRIPS_PER_PAGE) {
                page { canvas ->
                    val heading = "StrapTrace · ${formatDateTime(data.meta.startedAtMs)} · 25 mm/s · 10 mm/mV"
                    canvas.drawText(heading, MARGIN, 24f, text(10f))
                    for (row in 0 until minOf(STRIPS_PER_PAGE, strips - first)) {
                        drawStrip(canvas, data, first + row, row)
                    }
                }
            }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    private fun drawSummary(canvas: Canvas, data: SessionData) {
        val meta = data.meta
        canvas.drawText("StrapTrace ECG recording", MARGIN, 60f, text(22f).apply { isFakeBoldText = true })
        val lines = buildList {
            add("Recorded: ${formatDateTime(meta.startedAtMs)}")
            add("Sensor: ${meta.deviceName}")
            add("Length: ${formatDuration(meta.durationMs)}")
            add("Recording quality: ${meta.quality.label}. ${describe(meta)}")
            add("Sample continuity: ${meta.continuityPercent?.let { "$it%" } ?: "Not available"}")
            add("Heart rate (estimate): ${meta.averageHeartRate?.let { "$it bpm average" } ?: "Not available"}")
            add(gapSummary(meta))
            data.gaps.take(8).forEach {
                add("    No data from ${formatDuration(it.first / 1_000_000)} to ${formatDuration(it.last / 1_000_000)}")
            }
            if (data.gaps.size > 8) add("    and ${data.gaps.size - 8} more")
            if (meta.note.isNotEmpty()) add("Note: ${meta.note}")
            add("")
            add("Single-lead signal at 130 Hz, not filtered by StrapTrace. Strip scale is true when printed at 100%.")
            if (data.durationNs > MAX_SHOWN_NS) {
                add("This PDF shows the first 30 minutes. The CSV export has the whole recording.")
            }
            add("")
            add(DISCLAIMER)
        }
        val paint = text(12f)
        var y = 92f
        for (paragraph in lines.flatMap { it.lines() }) {
            var rest = paragraph
            do {
                var count = paint.breakText(rest, true, PAGE_WIDTH - 2 * MARGIN, null)
                if (count < rest.length) {
                    val space = rest.lastIndexOf(' ', count)
                    if (space > 0) count = space + 1
                }
                canvas.drawText(rest.substring(0, count), MARGIN, y, paint)
                rest = rest.substring(count)
                y += 18f
            } while (rest.isNotEmpty())
        }
    }

    private fun drawStrip(canvas: Canvas, data: SessionData, index: Int, row: Int) {
        val left = (PAGE_WIDTH - EcgStrip.WIDTH_MM * MM) / 2
        val top = 46f + row * (STRIP_HEIGHT_MM * MM + 17f)
        EcgStrip.draw(canvas, data, index * EcgStrip.SPAN_NS, left, top, STRIP_HEIGHT_MM, MM)
    }
}
