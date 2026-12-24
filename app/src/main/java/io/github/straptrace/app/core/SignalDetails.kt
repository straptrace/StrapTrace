package io.github.straptrace.app.core

/** Technical facts about a saved trace, all derived from the stored samples. */
class SignalDetails(
    val sampleCount: Int,
    /** From the sensor's own timestamps; null when there are too few samples. */
    val measuredRateHz: Double?,
    val minMicrovolts: Int?,
    val maxMicrovolts: Int?,
    val longestRunMs: Long,
    val windows: List<RatedWindow>,
) {
    /** Share of rated windows without notable noise. */
    val clearPercent: Int? =
        if (windows.isEmpty()) null else windows.count { it.rating == WindowRating.CLEAN } * 100 / windows.size
}

fun detailsOf(segments: List<Segment>): SignalDetails {
    val steps = segments.sumOf { it.timesNs.size - 1L }
    val coveredNs = segments.sumOf { it.timesNs.last() - it.timesNs.first() }
    return SignalDetails(
        sampleCount = segments.sumOf { it.microvolts.size },
        measuredRateHz = if (steps > 0 && coveredNs > 0) steps * 1e9 / coveredNs else null,
        minMicrovolts = segments.minOfOrNull { it.microvolts.min() },
        maxMicrovolts = segments.maxOfOrNull { it.microvolts.max() },
        longestRunMs = (segments.maxOfOrNull { it.timesNs.last() - it.timesNs.first() + PERIOD_NS } ?: 0L) / 1_000_000,
        windows = rateWindows(segments),
    )
}

/**
 * Where the least noisy stretch of [spanNs] begins, on a whole second. The earliest wins a tie.
 * This looks only at noise and missing data, never at rhythm.
 */
fun SessionData.clearestStartNs(spanNs: Long): Long {
    val windows = details.windows
    val latest = (durationNs - spanNs).coerceAtLeast(0)
    var best = 0L
    var bestScore = -1L
    for (first in windows.indices) {
        val start = (windows[first].startNs + SECOND_NS / 2) / SECOND_NS * SECOND_NS
        if (start > latest) break
        var score = 0L
        var i = first
        while (i < windows.size && windows[i].endNs <= start + spanNs + SECOND_NS) {
            score += when (windows[i].rating) {
                WindowRating.CLEAN -> 2
                WindowRating.NOISY -> 1
                else -> 0
            }
            i++
        }
        if (score > bestScore) {
            bestScore = score
            best = start
        }
    }
    return best
}

private const val SECOND_NS = 1_000_000_000L
