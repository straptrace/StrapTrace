package io.github.straptrace.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.Hub
import io.github.straptrace.app.R
import io.github.straptrace.app.core.SAMPLE_RATE_HZ
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.SessionMeta
import io.github.straptrace.app.core.SessionStatus
import io.github.straptrace.app.core.WindowRating
import io.github.straptrace.app.core.formatDateTime
import io.github.straptrace.app.core.formatDuration
import io.github.straptrace.app.core.formatLength
import java.util.Locale

private const val MIN_SPAN_NS = 1_000_000_000L
private const val MAX_SPAN_NS = 60_000_000_000L
private const val GAPS_LISTED = 8

/** The part of a recording on screen. */
class Viewport(private val durationNs: Long, start: Long = 0, span: Long = 6_000_000_000L) {
    var startNs by mutableLongStateOf(start)
        private set
    var spanNs by mutableLongStateOf(span)
        private set

    val maxStartNs: Long get() = (durationNs - spanNs).coerceAtLeast(0)
    val canZoomIn: Boolean get() = spanNs > MIN_SPAN_NS
    val canZoomOut: Boolean get() = spanNs < widestNs
    private val widestNs = durationNs.coerceIn(MIN_SPAN_NS, MAX_SPAN_NS)

    fun moveTo(ns: Long) {
        startNs = ns.coerceIn(0, maxStartNs)
    }

    /** [anchor] is the point that stays still, from 0 at the left edge to 1 at the right. */
    fun zoomBy(factor: Float, anchor: Float = 0.5f) {
        val fixed = startNs + (spanNs * anchor).toLong()
        spanNs = (spanNs / factor).toLong().coerceIn(MIN_SPAN_NS, widestNs)
        moveTo(fixed - (spanNs * anchor).toLong())
    }

    companion object {
        fun saver(durationNs: Long) = listSaver<Viewport, Long>(
            save = { listOf(it.startNs, it.spanNs) },
            restore = { Viewport(durationNs, it[0], it[1]) },
        )
    }
}

@Composable
fun AdvancedScreen(hub: Hub, meta: SessionMeta, data: SessionData?, onShare: (Long) -> Unit) {
    if (data == null) {
        Loading(Modifier.padding(top = 120.dp))
        return
    }
    val viewport = rememberSaveable(meta.id, saver = Viewport.saver(data.durationNs)) { Viewport(data.durationNs) }
    ActionPage(
        actions = {
            BigButton("Share this part with AI", icon = R.drawable.ic_share) { onShare(viewport.startNs) }
        },
    ) {
        Explorer(data, viewport)
        val details = data.details
        val low = details.minMicrovolts
        val high = details.maxMicrovolts
        Section("Measured") {
            TextGroup {
                DetailRow("Duration", formatDuration(meta.durationMs))
                DetailRow("Samples received", "%,d".format(details.sampleCount))
                DetailRow("Signal range", if (low != null && high != null) "$low to $high µV" else null)
                DetailRow("Gaps", "${meta.gapCount}")
                DetailRow("Missing time", if (meta.gapCount == 0) "None" else formatDuration(meta.gapMs))
            }
        }
        Section("Calculated from the samples") {
            TextGroup {
                val rate = details.measuredRateHz?.let { String.format(Locale.getDefault(), "%.1f Hz", it) }
                DetailRow("Sampling rate (nominal $SAMPLE_RATE_HZ Hz)", rate)
                DetailRow("Signal captured", meta.continuityPercent?.let { "$it%" })
                DetailRow("Time without notable noise", details.clearPercent?.let { "$it%" })
                DetailRow("Longest unbroken stretch", formatDuration(details.longestRunMs))
            }
        }
        Section("Estimated") {
            TextGroup {
                DetailRow("Average heart rate", meta.averageHeartRate?.let { "$it bpm" })
                Hint("From the strap's own readings, counted only while the signal was usable.")
            }
        }
        Section("Recording") {
            TextGroup {
                DetailRow("Started", formatDateTime(meta.startedAtMs))
                DetailRow("Sensor", meta.deviceName)
                DetailRow("Leads", "Single lead")
                DetailRow("Units", "Microvolts (µV)")
                DetailRow("Filtering by StrapTrace", "None")
                DetailRow("Ended", if (meta.status == SessionStatus.PARTIAL) "Interrupted" else "Normally")
            }
        }
        if (data.gaps.isNotEmpty()) {
            Section("Missing parts") {
                TextGroup {
                    for (gap in data.gaps.take(GAPS_LISTED)) {
                        val range = "${formatDuration(gap.first / 1_000_000)} to ${formatDuration(gap.last / 1_000_000)}"
                        DetailRow(range, formatLength((gap.last - gap.first) / 1_000_000))
                    }
                    if (data.gaps.size > GAPS_LISTED) Hint("and ${data.gaps.size - GAPS_LISTED} more")
                }
            }
        }
        SaveCopies(meta) { uri, pdf -> hub.export(meta.id, uri, pdf) }
        Hint("Noise ratings are provisional and never judge heart rhythm.")
    }
}

@Composable
private fun Explorer(data: SessionData, viewport: Viewport) {
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (viewport.startNs < viewport.maxStartNs) {
            val now = withFrameNanos { it }
            viewport.moveTo(viewport.startNs + now - last)
            last = now
        }
        playing = false
    }

    val gestures = Modifier
        .pointerInput(viewport) {
            detectHorizontalDragGestures { change, amount ->
                change.consume()
                playing = false
                viewport.moveTo(viewport.startNs - (amount / size.width * viewport.spanNs).toLong())
            }
        }
        // Inside the drag handler, so a pinch is taken before it can count as a drag or a page scroll.
        .pointerInput(viewport) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.count { it.pressed } >= 2) {
                        val centre = event.calculateCentroid()
                        if (centre.isSpecified) viewport.zoomBy(event.calculateZoom(), centre.x / size.width)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EcgChart(
            data.segments, data.gaps, viewport.spanNs,
            "ECG waveform. Use the position control below to move through it.",
            Modifier.fillMaxWidth().height(260.dp).chartCard().then(gestures),
        ) { viewport.startNs }
        Row(verticalAlignment = Alignment.CenterVertically) {
            WindowCaption(viewport, Modifier.weight(1f))
            IconButton({ viewport.zoomBy(0.5f) }, enabled = viewport.canZoomOut) {
                Icon(painterResource(R.drawable.ic_zoom_out), contentDescription = "Zoom out")
            }
            IconButton({ viewport.zoomBy(2f) }, enabled = viewport.canZoomIn) {
                Icon(painterResource(R.drawable.ic_zoom_in), contentDescription = "Zoom in")
            }
            FilledTonalIconButton(
                onClick = {
                    if (!playing && viewport.startNs >= viewport.maxStartNs) viewport.moveTo(0)
                    playing = !playing
                },
                enabled = viewport.maxStartNs > 0,
            ) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (playing) "Pause" else "Play",
                )
            }
        }
    }
    TextGroup {
        Text("Whole recording", style = MaterialTheme.typography.titleSmall)
        Overview(data, viewport) { playing = false }
        Legend()
    }
    Hint("Grid: 0.2 s across when zoomed in, 1 s when zoomed out, and 0.5 mV up. Pinch to zoom, swipe to move.")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    val colors = LocalSignalColors.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        LegendItem("Clear", colors.good, 4.dp)
        LegendItem("Some noise", colors.caution, 8.dp)
        LegendItem("Noisy", colors.problem, 12.dp)
        LegendItem("Missing", colors.missing, 16.dp)
    }
}

/** The swatch is as tall as the bars it explains, relative to each other. */
@Composable
private fun LegendItem(label: String, color: Color, height: Dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp, 16.dp), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().height(height).background(color))
        }
        Hint(label)
    }
}

/** Separate, so playback refreshes only this line of text. */
@Composable
private fun WindowCaption(viewport: Viewport, modifier: Modifier) {
    val seconds = String.format(Locale.getDefault(), "%.1f", viewport.spanNs / 1e9)
    Text(
        "$seconds seconds from ${formatDuration(viewport.startNs / 1_000_000)}", modifier,
        style = MaterialTheme.typography.titleSmall,
    )
}

/**
 * The whole recording as a strip of signal quality; tap or drag to move.
 * Taller bars mean more noise and an empty stretch means missing data, so it reads without colour too.
 */
@Composable
private fun Overview(data: SessionData, viewport: Viewport, onTouch: () -> Unit) {
    val colors = LocalSignalColors.current
    val frame = MaterialTheme.colorScheme.primary
    val duration = data.durationNs.coerceAtLeast(1)

    fun centreOn(fraction: Float) {
        onTouch()
        viewport.moveTo((fraction * duration).toLong() - viewport.spanNs / 2)
    }

    Canvas(
        Modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = "Position in the recording"
                val end = viewport.maxStartNs.toFloat()
                progressBarRangeInfo = ProgressBarRangeInfo(viewport.startNs.toFloat().coerceAtMost(end), 0f..end)
                setProgress {
                    viewport.moveTo(it.toLong())
                    true
                }
            }
            .pointerInput(viewport) { detectTapGestures { centreOn(it.x / size.width) } }
            .pointerInput(viewport) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    centreOn(change.position.x / size.width)
                }
            },
    ) {
        for (window in data.details.windows) {
            val (color, share) = when (window.rating) {
                WindowRating.CLEAN -> colors.good to 0.2f
                WindowRating.NOISY -> colors.caution to 0.5f
                WindowRating.BAD, WindowRating.FLAT -> colors.problem to 0.8f
            }
            val left = window.startNs.toFloat() / duration * size.width
            val width = (window.endNs - window.startNs).toFloat() / duration * size.width
            val height = size.height * share
            drawRect(color.copy(alpha = 0.7f), Offset(left, size.height - height), Size(width, height))
        }
        for (gap in data.gaps) {
            val left = gap.first.toFloat() / duration * size.width
            val width = (gap.last - gap.first).toFloat() / duration * size.width
            drawRect(colors.missing, Offset(left, 0f), Size(width, size.height))
        }
        val inset = 1.dp.toPx()
        val width = (viewport.spanNs.toFloat() / duration * size.width).coerceIn(6.dp.toPx(), size.width)
        val left = (viewport.startNs.toFloat() / duration * size.width).coerceAtMost(size.width - width)
        drawRect(
            frame, Offset(left + inset, inset), Size(width - 2 * inset, size.height - 2 * inset),
            style = Stroke(2 * inset),
        )
    }
}
