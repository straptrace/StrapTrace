package io.github.straptrace.app.core

/** Where one batch sits on a session's time axis. */
class Placed(
    /** Nanoseconds since the first sample of the timeline. */
    val timesNs: LongArray,
    val microvolts: IntArray,
    /** Missing time before this batch; 0 when it continues the previous one. */
    val gapBeforeNs: Long,
)

/** A run of samples with no missing data. */
class Segment(val timesNs: LongArray, val microvolts: IntArray)

/**
 * Builds a time axis from sensor batches and makes missing data explicit.
 * Sensor timestamps are used within a stream. Across stream restarts the phone clock is used,
 * because the H10 clock resets when the sensor switches off.
 */
class Timeline {
    private var started = false
    private var lastSensorNs = 0L
    private var lastTimeNs = 0L
    private var lastReceivedMs = 0L

    fun place(batch: EcgBatch): Placed {
        val count = batch.sensorNs.size
        require(count > 0 && count == batch.microvolts.size)
        var sensor = batch.sensorNs
        if (count > 1 && (sensor[count - 1] - sensor[0]) / (count - 1) > PERIOD_NS * 6 / 5) {
            // After a lost packet the SDK spreads these samples over the missing time.
            val end = sensor[count - 1]
            sensor = LongArray(count) { end - (count - 1 - it) * PERIOD_NS }
        }

        var first = 0L
        var gap = 0L
        if (started) {
            val step = sensor[0] - lastSensorNs
            val phoneNs = (batch.receivedAtMs - lastReceivedMs) * 1_000_000
            if (!batch.streamStart && step > 0 && step <= phoneNs + CLOCK_JUMP_NS) {
                first = lastTimeNs + step
                if (step > PERIOD_NS * 5 / 2) gap = step - PERIOD_NS
            } else {
                gap = maxOf(phoneNs - count * PERIOD_NS, PERIOD_NS)
                first = lastTimeNs + PERIOD_NS + gap
            }
        }

        val times = LongArray(count) { first + (sensor[it] - sensor[0]) }
        started = true
        lastSensorNs = batch.sensorNs[count - 1]
        lastTimeNs = times[count - 1]
        lastReceivedMs = batch.receivedAtMs
        return Placed(times, batch.microvolts, gap)
    }

    private companion object {
        const val CLOCK_JUMP_NS = 5_000_000_000L
    }
}

fun joinSegments(chunks: Iterable<Placed>): List<Segment> {
    val segments = mutableListOf<Segment>()
    val run = mutableListOf<Placed>()
    fun flush() {
        if (run.isEmpty()) return
        val size = run.sumOf { it.timesNs.size }
        val times = LongArray(size)
        val values = IntArray(size)
        var offset = 0
        for (chunk in run) {
            chunk.timesNs.copyInto(times, offset)
            chunk.microvolts.copyInto(values, offset)
            offset += chunk.timesNs.size
        }
        segments += Segment(times, values)
        run.clear()
    }
    for (chunk in chunks) {
        if (chunk.gapBeforeNs > 0) flush()
        run += chunk
    }
    flush()
    return segments
}

/** Missing stretches of a session as start and end offsets, including before and after the data. */
fun gapsOf(segments: List<Segment>, durationNs: Long): List<LongRange> {
    val gaps = mutableListOf<LongRange>()
    var covered = 0L
    for (segment in segments) {
        val start = segment.timesNs.first()
        if (start - covered > PERIOD_NS) gaps += covered..start
        covered = segment.timesNs.last() + PERIOD_NS
    }
    if (durationNs - covered > PERIOD_NS) gaps += covered..durationNs
    return gaps
}
