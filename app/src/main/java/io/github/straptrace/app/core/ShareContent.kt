package io.github.straptrace.app.core

const val SHARE_EXCERPT_NS = 30_000_000_000L

const val DEFAULT_QUESTION = "Please help me understand this ECG recording. Describe the waveform at a general " +
    "educational level, explain any visible patterns, and identify limitations in the recording quality. " +
    "Do not treat this recording as a medical diagnosis."

/** What the user agreed to send. The raw data is opt-in because many apps accept only one attachment. */
data class ShareChoices(
    val image: Boolean = true,
    val details: Boolean = true,
    val rawData: Boolean = false,
    /** Empty when the user did not add one. */
    val note: String = "",
    val question: String = DEFAULT_QUESTION,
) {
    val isEmpty: Boolean get() = !image && !details && !rawData && note.isBlank() && question.isBlank()
}

/** The message sent with the attachments. Leaves out the strap's serial number. */
fun shareText(meta: SessionMeta, choices: ShareChoices, excerptStartNs: Long): String {
    val parts = mutableListOf<String>()
    if (choices.question.isNotBlank()) parts += choices.question.trim()
    if (choices.details) {
        parts += listOf(
            "ECG recording from StrapTrace",
            "Recorded: ${formatDateTime(meta.startedAtMs)}",
            "Length: ${formatDuration(meta.durationMs)}",
            "Sensor: ${sensorModel(meta.deviceName)} chest strap, single lead",
            "Sampling: $SAMPLE_RATE_HZ Hz nominal, in microvolts, not filtered by StrapTrace",
            "Recording quality: ${meta.quality.label}. ${describe(meta)}",
            "Signal captured: ${meta.continuityPercent?.let { "$it%" } ?: "not available"}. ${gapSummary(meta)}",
            "Heart rate (estimate): ${meta.averageHeartRate?.let { "$it bpm average" } ?: "not available"}",
        ).joinToString("\n")
    }
    if (choices.note.isNotBlank()) parts += "My note: ${choices.note.trim()}"
    val attachments = buildList {
        if (choices.image) {
            val endMs = minOf(excerptStartNs / 1_000_000 + SHARE_EXCERPT_NS / 1_000_000, meta.durationMs)
            add(
                "Image: ${formatDuration(excerptStartNs / 1_000_000)} to ${formatDuration(endMs)} of the recording, " +
                    "at 25 mm/s and 10 mm/mV"
            )
        }
        if (choices.rawData) add("CSV: every sample. A new segment number means data is missing before it")
    }
    if (attachments.isNotEmpty()) parts += "Attached\n" + attachments.joinToString("\n")
    return parts.joinToString("\n\n")
}
