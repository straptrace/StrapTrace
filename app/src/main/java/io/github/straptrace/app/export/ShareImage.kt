package io.github.straptrace.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import io.github.straptrace.app.core.SHARE_EXCERPT_NS
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.formatDateTime
import io.github.straptrace.app.core.formatDuration
import io.github.straptrace.app.core.gapSummary
import io.github.straptrace.app.core.sensorModel
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The picture sent to other apps. It carries its own scale and context because some apps drop the accompanying text.
 * Always black on white paper, whatever the app theme.
 */
object ShareImage {
    private const val MM = 6f
    private const val MARGIN = 50f
    private const val HEADER = 150f
    private const val STRIP_GAP = 44f
    private const val FOOTER = 90f

    fun draw(data: SessionData, startNs: Long): Bitmap {
        val meta = data.meta
        val endNs = minOf(startNs + SHARE_EXCERPT_NS, maxOf(data.durationNs, startNs + 1))
        val strips = ((endNs - startNs + EcgStrip.SPAN_NS - 1) / EcgStrip.SPAN_NS).toInt()
        val heightMm = stripHeightMm(data, startNs, endNs)
        val stripStep = heightMm * MM + STRIP_GAP
        val width = (EcgStrip.WIDTH_MM * MM + 2 * MARGIN).toInt()
        val height = (HEADER + strips * stripStep + FOOTER).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        canvas.drawText("ECG recording · StrapTrace", MARGIN, 52f, text(34f).apply { isFakeBoldText = true })
        val small = text(23f).apply { color = Color.rgb(60, 60, 60) }
        val shown = "${formatDuration(startNs / 1_000_000)} to ${formatDuration(endNs / 1_000_000)}"
        canvas.drawText(
            "${formatDateTime(meta.startedAtMs)} · ${sensorModel(meta.deviceName)}, single lead · " +
                "showing $shown of ${formatDuration(meta.durationMs)}",
            MARGIN, 88f, small,
        )
        for (row in 0 until strips) {
            EcgStrip.draw(canvas, data, startNs + row * EcgStrip.SPAN_NS, MARGIN, HEADER + row * stripStep, heightMm, MM)
        }
        canvas.drawText(
            "25 mm/s · 10 mm/mV · large square = 0.2 s and 0.5 mV · 130 Hz · not filtered by StrapTrace",
            MARGIN, height - 62f, small,
        )
        canvas.drawText(
            "Recording quality: ${meta.quality.label}. ${gapSummary(meta)} Not a diagnosis.",
            MARGIN, height - 28f, small,
        )
        return bitmap
    }

    /** Usually 40 mm; taller when the trace would otherwise be cut off, so the scale never has to change. */
    private fun stripHeightMm(data: SessionData, startNs: Long, endNs: Long): Int {
        var peak = 0
        for (segment in data.segments) {
            for (i in segment.timesNs.indices) {
                if (segment.timesNs[i] in startNs..endNs) peak = maxOf(peak, abs(segment.microvolts[i]))
            }
        }
        val squaresEachWay = ceil(peak / 500.0).toInt().coerceIn(4, 10)
        return squaresEachWay * 2 * 5
    }
}
