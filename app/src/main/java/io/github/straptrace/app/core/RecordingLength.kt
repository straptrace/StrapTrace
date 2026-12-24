package io.github.straptrace.app.core

/** Plain-language choices for how long to record. [durationMs] is null when the user stops it themselves. */
enum class RecordingLength(val label: String, val detail: String, val durationMs: Long?) {
    QUICK("30 s", "A quick snapshot, about as long as a typical smartwatch ECG.", 30_000),
    STANDARD("5 min", "A good choice for everyday use.", 5 * 60_000),
    LONG("30 min", "For a longer look while you rest or work quietly.", 30 * 60_000),
    OPEN("Until stop", "Runs until you tap Stop, for up to 24 hours.", null);

    companion object {
        /** Samples arrive in packets, so a little extra time guarantees the full length is captured. */
        const val STOP_MARGIN_MS = 800L

        /** The phone is only kept awake this long, so an open recording is saved here instead of failing quietly. */
        const val MAX_MS = 24 * 60 * 60 * 1000L
    }
}
