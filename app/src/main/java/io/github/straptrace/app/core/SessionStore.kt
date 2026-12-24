package io.github.straptrace.app.core

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

enum class SessionStatus { RECORDING, COMPLETE, PARTIAL }

data class SessionMeta(
    val id: String,
    /** Wall-clock start. */
    val startedAtMs: Long,
    val deviceName: String,
    val status: SessionStatus,
    val quality: Quality = Quality.INCOMPLETE,
    val durationMs: Long = 0,
    val gapCount: Int = 0,
    val gapMs: Long = 0,
    /** Time between pressing Start and the first sample, when long enough to count as missing. */
    val leadingGapMs: Long = 0,
    val averageHeartRate: Int? = null,
    val note: String = "",
) {
    /**
     * Rounded down, so a recording with any notable gap never reads 100%.
     * Unknown for an interrupted session, because how much is missing from its end is unknown.
     */
    val continuityPercent: Int?
        get() = if (status == SessionStatus.PARTIAL || durationMs <= 0) {
            null
        } else {
            ((durationMs - gapMs) * 100 / durationMs).toInt()
        }
}

class SessionData(val meta: SessionMeta, val segments: List<Segment>) {
    val durationNs = meta.durationMs * 1_000_000
    val gaps = gapsOf(segments, durationNs)
    val details by lazy { detailsOf(segments) }
}

/** One directory per session: a properties file for details and a raw file for samples. */
class SessionStore(private val root: File) {
    fun rawFile(id: String) = File(dir(id), "ecg.bin")

    private fun dir(id: String) = File(root, id)

    private fun metaFile(id: String) = File(dir(id), "meta.properties")

    fun create(deviceName: String, startedAtMs: Long): SessionMeta {
        var id = startedAtMs.toString()
        while (dir(id).exists()) id += "x"
        if (!dir(id).mkdirs()) throw IOException("Could not create session folder")
        return SessionMeta(id, startedAtMs, deviceName, SessionStatus.RECORDING).also(::save)
    }

    @Synchronized
    fun save(meta: SessionMeta) {
        val properties = Properties()
        properties["startedAtMs"] = meta.startedAtMs.toString()
        properties["deviceName"] = meta.deviceName
        properties["status"] = meta.status.name
        properties["quality"] = meta.quality.name
        properties["durationMs"] = meta.durationMs.toString()
        properties["gapCount"] = meta.gapCount.toString()
        properties["gapMs"] = meta.gapMs.toString()
        properties["leadingGapMs"] = meta.leadingGapMs.toString()
        meta.averageHeartRate?.let { properties["averageHeartRate"] = it.toString() }
        properties["note"] = meta.note
        // Write beside the target and swap, so a crash never leaves half a file.
        val temporary = File(dir(meta.id), "meta.tmp")
        temporary.outputStream().use {
            properties.store(it, null)
            it.fd.sync()
        }
        Files.move(
            temporary.toPath(), metaFile(meta.id).toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING,
        )
    }

    @Synchronized
    fun load(id: String): SessionMeta? {
        val file = metaFile(id)
        if (!file.exists()) return null
        return try {
            val p = Properties().apply { file.inputStream().use { load(it) } }
            SessionMeta(
                id = id,
                startedAtMs = p.getProperty("startedAtMs").toLong(),
                deviceName = p.getProperty("deviceName"),
                status = SessionStatus.valueOf(p.getProperty("status")),
                quality = Quality.valueOf(p.getProperty("quality")),
                durationMs = p.getProperty("durationMs").toLong(),
                gapCount = p.getProperty("gapCount").toInt(),
                gapMs = p.getProperty("gapMs").toLong(),
                leadingGapMs = p.getProperty("leadingGapMs").toLong(),
                averageHeartRate = p.getProperty("averageHeartRate")?.toInt(),
                note = p.getProperty("note", ""),
            )
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun all(): List<SessionMeta> = root.list().orEmpty().mapNotNull(::load)

    /** Saved sessions, newest first. */
    fun list(): List<SessionMeta> =
        all().filter { it.status != SessionStatus.RECORDING }.sortedByDescending { it.startedAtMs }

    fun delete(id: String) {
        dir(id).deleteRecursively()
    }

    @Synchronized
    fun setNote(id: String, note: String) {
        load(id)?.let { save(it.copy(note = note.trim())) }
    }

    fun data(id: String): SessionData? {
        val meta = load(id) ?: return null
        val timeline = Timeline()
        val offset = meta.leadingGapMs * 1_000_000
        val placed = SessionFile.read(rawFile(id)).map { batch ->
            val chunk = timeline.place(batch)
            Placed(LongArray(chunk.timesNs.size) { chunk.timesNs[it] + offset }, chunk.microvolts, chunk.gapBeforeNs)
        }
        return SessionData(meta, joinSegments(placed))
    }

    /** A few seconds from near the start, for a thumbnail. Reads only the beginning of the file. */
    fun preview(id: String): IntArray? {
        val timeline = Timeline()
        val opening = joinSegments(SessionFile.read(rawFile(id), PREVIEW_BATCHES).map(timeline::place))
        val longest = opening.maxByOrNull { it.microvolts.size } ?: return null
        return longest.microvolts.takeLast(PREVIEW_SAMPLES).toIntArray()
    }

    /**
     * Derives duration, gaps and quality from what is actually on disk.
     * [status] is COMPLETE after a normal stop and PARTIAL after an interruption.
     */
    fun summarize(meta: SessionMeta, status: SessionStatus, trailingGapMs: Long): SessionMeta {
        val timeline = Timeline()
        val meter = QualityMeter()
        var endNs = 0L
        var innerGapNs = 0L
        var gapCount = 0
        for (batch in SessionFile.read(rawFile(meta.id))) {
            val placed = timeline.place(batch)
            if (placed.gapBeforeNs > 0) {
                gapCount++
                innerGapNs += placed.gapBeforeNs
                meter.breakSegment()
            }
            meter.add(placed.microvolts)
            endNs = placed.timesNs.last() + PERIOD_NS
        }
        if (meta.leadingGapMs > 0) gapCount++
        if (trailingGapMs > 0) gapCount++
        val durationMs = meta.leadingGapMs + endNs / 1_000_000 + trailingGapMs
        val gapMs = meta.leadingGapMs + innerGapNs / 1_000_000 + trailingGapMs
        val continuity = if (durationMs > 0) (durationMs - gapMs).toDouble() / durationMs else 0.0
        val quality = when {
            status == SessionStatus.PARTIAL || continuity < 0.9 -> Quality.INCOMPLETE
            else -> meter.rate(continuity).let { if (it == Quality.NO_SIGNAL) Quality.POOR else it }
        }
        return meta.copy(
            status = status, quality = quality, durationMs = durationMs, gapCount = gapCount, gapMs = gapMs,
        )
    }

    /** Closes off sessions left open by a crash or a killed app. */
    fun recoverInterrupted(startedBeforeMs: Long): List<SessionMeta> =
        all().filter { it.status == SessionStatus.RECORDING && it.startedAtMs < startedBeforeMs }
            // One unreadable session must not block recovery of the others.
            .mapNotNull { runCatching { summarize(it, SessionStatus.PARTIAL, trailingGapMs = 0).also(::save) }.getOrNull() }

    private companion object {
        const val PREVIEW_BATCHES = 16
        const val PREVIEW_SAMPLES = 3 * SAMPLE_RATE_HZ
    }
}
