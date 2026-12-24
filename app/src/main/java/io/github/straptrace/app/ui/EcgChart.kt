package io.github.straptrace.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.Hub
import io.github.straptrace.app.core.PERIOD_NS
import io.github.straptrace.app.core.Segment
import kotlin.math.abs
import kotlin.math.ceil

private const val MINOR_NS = 200_000_000L
private const val SECOND_NS = 1_000_000_000L
private const val GRID_MICROVOLTS = 500
private const val LIVE_SPAN_NS = 5_000_000_000L
private const val LIVE_MAX_LAG_NS = 1_500_000_000L

private fun Segment.indicesIn(startNs: Long, endNs: Long): IntRange {
    val first = timesNs.binarySearch(startNs).let { if (it < 0) -it - 1 else it }
    val afterLast = timesNs.binarySearch(endNs).let { if (it < 0) -it - 1 else it + 1 }
    return first until afterLast
}

/**
 * The trace over [spanNs]. The line always breaks where data is missing.
 * [startNs] is read while drawing, so scrolling redraws the chart without rebuilding the screen.
 */
@Composable
fun EcgChart(
    segments: List<Segment>,
    gaps: List<LongRange>,
    spanNs: Long,
    description: String,
    modifier: Modifier = Modifier,
    startNs: () -> Long,
) {
    val colors = LocalSignalColors.current
    Canvas(modifier.semantics { contentDescription = description }) {
        val from = startNs()
        val until = from + spanNs
        var peak = 1000
        for (segment in segments) {
            for (i in segment.indicesIn(from, until)) peak = maxOf(peak, abs(segment.microvolts[i]))
        }
        // Whole grid squares, so the scale changes rarely while the trace moves.
        val range = ceil(peak * 1.05f / GRID_MICROVOLTS) * GRID_MICROVOLTS

        fun x(timeNs: Long) = (timeNs - from).toFloat() / spanNs * size.width
        fun y(microvolts: Int) = size.height / 2 * (1 - microvolts / range)

        clipRect {
            // Fine lines turn into a grey wash when zoomed out, so only whole seconds are kept.
            val fine = size.width * MINOR_NS / spanNs >= 6.dp.toPx()
            val step = if (fine) MINOR_NS else SECOND_NS
            var time = from.floorDiv(step) * step
            while (time <= until) {
                val color = if (time % SECOND_NS == 0L) colors.gridMajor else colors.gridMinor
                drawLine(color, Offset(x(time), 0f), Offset(x(time), size.height), 1.dp.toPx())
                time += step
            }
            var level = -range.toInt()
            while (level <= range) {
                val color = if (level == 0) colors.gridMajor else colors.gridMinor
                drawLine(color, Offset(0f, y(level)), Offset(size.width, y(level)), 1.dp.toPx())
                level += GRID_MICROVOLTS
            }
            for (gap in gaps) {
                if (gap.last <= from || gap.first >= until) continue
                drawRect(colors.missing, Offset(x(gap.first), 0f), Size(x(gap.last) - x(gap.first), size.height))
            }
            for (segment in segments) {
                val indices = segment.indicesIn(from, until)
                if (indices.isEmpty()) continue
                val path = Path()
                path.moveTo(x(segment.timesNs[indices.first]), y(segment.microvolts[indices.first]))
                for (i in indices) path.lineTo(x(segment.timesNs[i]), y(segment.microvolts[i]))
                drawPath(path, colors.trace, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
            }
        }
    }
}

/** The surface every waveform in the app sits on. */
@Composable
fun Modifier.chartCard(): Modifier {
    val colors = MaterialTheme.colorScheme
    return clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerLowest)
        .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.medium)
}

/** The incoming signal, moved smoothly although samples arrive in packets about half a second apart. */
@Composable
fun LiveChart(trace: List<Segment>, receiving: Boolean, height: Dp, modifier: Modifier = Modifier) {
    val gaps = trace.zipWithNext { before, after -> before.timesNs.last() + PERIOD_NS..after.timesNs.first() }
    val latest by rememberUpdatedState(trace.lastOrNull()?.timesNs?.last() ?: 0L)
    var shownEnd by remember { mutableLongStateOf(latest) }
    LaunchedEffect(Unit) {
        // Zero when the user has turned animations off.
        val still = coroutineContext[MotionDurationScale]?.scaleFactor == 0f
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val behind = latest - shownEnd
            shownEnd = if (still || behind < 0 || behind > LIVE_MAX_LAG_NS) latest else minOf(latest, shownEnd + now - last)
            last = now
        }
    }
    // Faded once nothing arrives, so a frozen trace never looks live.
    val shown = modifier.fillMaxWidth().height(height).chartCard().alpha(if (receiving) 1f else 0.4f)
    EcgChart(trace, gaps, LIVE_SPAN_NS, "Live ECG signal", shown) {
        shownEnd - LIVE_SPAN_NS
    }
}

/** A few seconds of a saved trace. Decorative: the row around it describes the recording. */
@Composable
fun TraceThumbnail(hub: Hub, sessionId: String, modifier: Modifier = Modifier) {
    val samples by produceState<IntArray?>(null, sessionId) { value = hub.preview(sessionId) }
    val color = LocalSignalColors.current.trace
    Canvas(modifier.clearAndSetSemantics {}) {
        val values = samples ?: return@Canvas
        if (values.size < 2) return@Canvas
        val low = values.min()
        val range = (values.max() - low).coerceAtLeast(500)
        val path = Path()
        values.forEachIndexed { i, value ->
            val x = i * size.width / (values.size - 1)
            val y = size.height * (1 - (value - low).toFloat() / range)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
    }
}
