package io.github.straptrace.app.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val DISCLAIMER = "StrapTrace records and displays a single-lead signal from a Polar H10. " +
    "It is not intended to diagnose, treat, or rule out medical conditions. Do not use it for emergencies."

fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val minutesAndSeconds = "%02d:%02d".format(seconds % 3600 / 60, seconds % 60)
    return if (seconds >= 3600) "${seconds / 3600}:$minutesAndSeconds" else minutesAndSeconds
}

/** A length in words, such as "5 min" or "21 min 24 s". */
fun formatLength(ms: Long): String {
    val seconds = ms / 1000
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val rest = seconds % 60
    return when {
        hours > 0 -> "$hours h $minutes min"
        minutes == 0L -> "$rest s"
        rest == 0L -> "$minutes min"
        else -> "$minutes min $rest s"
    }
}

fun formatDate(epochMs: Long): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

fun formatTime(epochMs: Long): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

fun formatDateTime(epochMs: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

/** The sensor without its serial number, for anything that leaves the phone for another service. */
fun sensorModel(deviceName: String): String = if (deviceName.startsWith("Polar H10")) "Polar H10" else deviceName

/** A short plain-language reading of the quality label, about recording usability only. */
fun describe(meta: SessionMeta): String = when {
    meta.status == SessionStatus.PARTIAL -> "The recording was interrupted. What was captured is saved."
    meta.quality == Quality.INCOMPLETE -> "Part of the signal is missing."
    meta.quality == Quality.GOOD -> "The signal was stable for this recording."
    meta.quality == Quality.FAIR -> "Usable, with some noise or small gaps."
    meta.quality == Quality.POOR -> "Much of the trace is noisy or has poor contact."
    else -> "No usable signal."
}

fun gapSummary(meta: SessionMeta): String {
    val missing = if (meta.gapMs < 1000) "less than 1 s" else formatDuration(meta.gapMs)
    val gaps = when (meta.gapCount) {
        0 -> "No gaps detected"
        1 -> "1 gap, $missing missing"
        else -> "${meta.gapCount} gaps, $missing missing"
    }
    return if (meta.status == SessionStatus.PARTIAL) "End of recording lost. Before that: $gaps." else "$gaps."
}
