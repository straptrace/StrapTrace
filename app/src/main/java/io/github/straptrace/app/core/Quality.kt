package io.github.straptrace.app.core

import kotlin.math.abs

/** How usable a recording is. Never a statement about health. */
enum class Quality(val label: String) {
    GOOD("Good signal"),
    FAIR("Usable signal"),
    POOR("Poor signal"),
    NO_SIGNAL("No signal"),
    INCOMPLETE("Incomplete"),
}

enum class WindowRating { CLEAN, NOISY, BAD, FLAT }

private const val WINDOW_SAMPLES = 2 * SAMPLE_RATE_HZ

/**
 * Rates a trace in 2-second windows. It deliberately ignores rhythm: irregular beats are not poor signal.
 * The thresholds are provisional until tuned against real H10 recordings.
 */
class QualityMeter {
    private val buffer = IntArray(WINDOW_SAMPLES)
    private var filled = 0
    private val counts = IntArray(WindowRating.entries.size)

    fun add(microvolts: IntArray, from: Int = 0) {
        for (i in from until microvolts.size) {
            buffer[filled++] = microvolts[i]
            if (filled == buffer.size) {
                counts[classify(buffer, 0, filled).ordinal]++
                filled = 0
            }
        }
    }

    /** Call at every gap so one window never mixes samples from both sides. */
    fun breakSegment() {
        filled = 0
    }

    /** [continuity] is the share of the period that has samples, from 0 to 1. */
    fun rate(continuity: Double): Quality {
        val windows = counts.copyOf()
        if (windows.sum() == 0 && filled >= SAMPLE_RATE_HZ / 2) windows[classify(buffer, 0, filled).ordinal]++
        val total = windows.sum()
        if (total == 0) return Quality.NO_SIGNAL
        val flat = windows[WindowRating.FLAT.ordinal].toDouble() / total
        val bad = flat + windows[WindowRating.BAD.ordinal].toDouble() / total
        val noisy = bad + windows[WindowRating.NOISY.ordinal].toDouble() / total
        return when {
            flat >= 0.8 -> Quality.NO_SIGNAL
            continuity < 0.9 || bad > 0.3 -> Quality.POOR
            continuity < 0.98 || noisy > 0.2 -> Quality.FAIR
            else -> Quality.GOOD
        }
    }
}

private fun classify(samples: IntArray, from: Int, length: Int): WindowRating {
    var min = samples[from]
    var max = samples[from]
    for (i in from + 1 until from + length) {
        min = minOf(min, samples[i])
        max = maxOf(max, samples[i])
    }
    val peakToPeak = max - min
    if (peakToPeak < 100) return WindowRating.FLAT
    val steps = IntArray(length - 1) { abs(samples[from + it + 1] - samples[from + it]) }
    steps.sort()
    // A heartbeat is brief, so the typical sample-to-sample step is small unless there is noise.
    val noise = steps[steps.size / 2].toDouble() / peakToPeak
    return when {
        peakToPeak > 8_000 || max > 15_000 || min < -15_000 || noise > 0.08 -> WindowRating.BAD
        peakToPeak > 6_000 || noise > 0.035 -> WindowRating.NOISY
        else -> WindowRating.CLEAN
    }
}

class RatedWindow(val startNs: Long, val endNs: Long, val rating: WindowRating)

/** Rates each whole 2-second window. The remainder at the end of a segment is too short to rate. */
fun rateWindows(segments: List<Segment>): List<RatedWindow> = segments.flatMap { segment ->
    (0..segment.microvolts.size - WINDOW_SAMPLES step WINDOW_SAMPLES).map { from ->
        RatedWindow(
            startNs = segment.timesNs[from],
            endNs = segment.timesNs[from + WINDOW_SAMPLES - 1] + PERIOD_NS,
            rating = classify(segment.microvolts, from, WINDOW_SAMPLES),
        )
    }
}

data class CheckResult(val quality: Quality, val explanation: String)

/** The short guided check run before recording. */
class SignalCheck(private val startedAtMs: Long) {
    private val timeline = Timeline()
    private val meter = QualityMeter()
    private var samples = 0
    private var gapNs = 0L
    private var lastReceivedMs = startedAtMs

    fun add(batch: EcgBatch) {
        val placed = timeline.place(batch)
        if (placed.gapBeforeNs > 0) meter.breakSegment()
        meter.add(placed.microvolts)
        samples += placed.microvolts.size
        gapNs += placed.gapBeforeNs
        lastReceivedMs = batch.receivedAtMs
    }

    fun progress(nowMs: Long): Float = ((nowMs - startedAtMs).toFloat() / DURATION_MS).coerceIn(0f, 1f)

    fun finish(nowMs: Long, skinContact: Boolean?): CheckResult {
        if (samples == 0) return CheckResult(Quality.NO_SIGNAL, NO_SIGNAL_ADVICE)
        val silentNs = (nowMs - lastReceivedMs - STALL_MS).coerceAtLeast(0) * 1_000_000
        val receivedNs = samples * PERIOD_NS
        val continuity = receivedNs.toDouble() / (receivedNs + gapNs + silentNs)
        if (samples < MIN_SAMPLES || continuity < 0.9) {
            return CheckResult(Quality.POOR, "Data is not arriving steadily. Keep the phone close to you and try again.")
        }
        val quality = meter.rate(continuity)
        return when {
            quality == Quality.NO_SIGNAL -> CheckResult(quality, NO_SIGNAL_ADVICE)
            skinContact == false -> CheckResult(
                Quality.POOR, "The strap reports poor skin contact. Moisten the electrodes, tighten the strap and try again."
            )
            quality == Quality.POOR -> CheckResult(
                quality, "The signal is noisy. Sit still, relax your arms and check the strap contact, then try again."
            )
            quality == Quality.FAIR -> CheckResult(
                quality, "Usable, with some noise. For a cleaner trace, sit still and moisten the electrodes."
            )
            else -> CheckResult(quality, "Signal appears stable enough to begin a recording.")
        }
    }

    companion object {
        const val DURATION_MS = 15_000L
        private const val MIN_SAMPLES = 10 * SAMPLE_RATE_HZ
        private const val STALL_MS = 2_000L
        private const val NO_SIGNAL_ADVICE =
            "No usable signal. Moisten the electrode areas, wear the strap snugly just below the chest, then try again."
    }
}
