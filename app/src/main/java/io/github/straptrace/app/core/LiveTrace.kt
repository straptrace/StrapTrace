package io.github.straptrace.app.core

/** The last few seconds of signal, for the live chart and live status. */
class LiveTrace {
    private var timeline = Timeline()
    private val chunks = ArrayDeque<Placed>()

    fun add(batch: EcgBatch): List<Segment> {
        chunks.addLast(timeline.place(batch))
        val cutoff = chunks.last().timesNs.last() - KEEP_NS
        while (chunks.first().timesNs.last() < cutoff) chunks.removeFirst()
        return joinSegments(chunks)
    }

    fun clear() {
        timeline = Timeline()
        chunks.clear()
    }

    private companion object {
        const val KEEP_NS = 8_000_000_000L
    }
}

/** Rates the most recent seconds of a live trace. */
fun rateRecent(segments: List<Segment>, seconds: Int = 4): Quality {
    val end = segments.lastOrNull()?.timesNs?.last() ?: return Quality.NO_SIGNAL
    val cutoff = end - seconds * 1_000_000_000L
    val meter = QualityMeter()
    for (segment in segments) {
        val from = segment.timesNs.indexOfFirst { it > cutoff }
        if (from < 0) continue
        meter.breakSegment()
        meter.add(segment.microvolts, from)
    }
    return meter.rate(continuity = 1.0)
}
