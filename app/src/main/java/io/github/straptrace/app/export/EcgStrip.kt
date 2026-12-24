package io.github.straptrace.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.formatDuration

internal fun text(size: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size }

/** A 10-second strip on ECG paper at 25 mm/s and 10 mm/mV, shared by the PDF and the shared image. */
internal object EcgStrip {
    private const val SECONDS = 10
    const val SPAN_NS = SECONDS * 1_000_000_000L
    const val WIDTH_MM = SECONDS * 25

    /** [mm] is the size of one millimetre of ECG paper in canvas units. */
    fun draw(canvas: Canvas, data: SessionData, startNs: Long, left: Float, top: Float, heightMm: Int, mm: Float) {
        val endNs = startNs + SPAN_NS
        val width = WIDTH_MM * mm
        val height = heightMm * mm
        val minor = line(Color.rgb(248, 210, 210), 0.105f * mm)
        val major = line(Color.rgb(236, 150, 150), 0.21f * mm)
        for (column in 0..WIDTH_MM) {
            val x = left + column * mm
            canvas.drawLine(x, top, x, top + height, if (column % 5 == 0) major else minor)
        }
        for (row in 0..heightMm) {
            val y = top + row * mm
            canvas.drawLine(left, y, left + width, y, if (row % 5 == 0) major else minor)
        }
        val label = text(3.2f * mm)
        canvas.drawText(formatDuration(startNs / 1_000_000), left, top - 1.4f * mm, label)

        fun x(timeNs: Long) = left + (timeNs - startNs) / 1e9f * 25 * mm
        fun y(microvolts: Int) = top + height / 2 - microvolts / 1000f * 10 * mm

        canvas.save()
        canvas.clipRect(left, top, left + width, top + height)
        val shade = Paint().apply { color = Color.argb(70, 120, 120, 120) }
        for (gap in data.gaps) {
            if (gap.last <= startNs || gap.first >= endNs) continue
            canvas.drawRect(x(gap.first), top, x(gap.last), top + height, shade)
            canvas.drawText("No data", x(maxOf(gap.first, startNs)) + 1.4f * mm, top + 4.2f * mm, label)
        }
        val trace = line(Color.BLACK, 0.25f * mm)
        for (segment in data.segments) {
            val found = segment.timesNs.binarySearch(startNs)
            var i = if (found < 0) -found - 1 else found
            if (i >= segment.timesNs.size || segment.timesNs[i] >= endNs) continue
            val path = Path()
            path.moveTo(x(segment.timesNs[i]), y(segment.microvolts[i]))
            while (++i < segment.timesNs.size && segment.timesNs[i] <= endNs) {
                path.lineTo(x(segment.timesNs[i]), y(segment.microvolts[i]))
            }
            canvas.drawPath(path, trace)
        }
        canvas.restore()
    }

    private fun line(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = width
        style = Paint.Style.STROKE
    }
}
