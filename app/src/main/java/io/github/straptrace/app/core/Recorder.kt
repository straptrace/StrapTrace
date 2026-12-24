package io.github.straptrace.app.core

import java.io.IOException

/** Turns incoming batches into a saved session. Safe to call from any thread. */
class Recorder(private val store: SessionStore) {
    private class Active(var meta: SessionMeta, val writer: SessionFile.Writer, val startedMs: Long) {
        var lastReceivedMs = startedMs
        var lastSyncMs = startedMs
        var hasSamples = false
        var heartRateSum = 0L
        var heartRateCount = 0
    }

    private var active: Active? = null

    @get:Synchronized
    val isRecording: Boolean get() = active != null

    /** [nowMs] is the phone's monotonic clock, the same one that stamps batches. */
    @Synchronized
    fun start(deviceName: String, wallMs: Long, nowMs: Long) {
        check(active == null) { "Already recording" }
        val meta = store.create(deviceName, wallMs)
        active = Active(meta, SessionFile.Writer(store.rawFile(meta.id)), nowMs)
    }

    @Synchronized
    fun startedMs(): Long? = active?.startedMs

    @Synchronized
    @Throws(IOException::class)
    fun add(batch: EcgBatch) {
        val session = active ?: return
        session.writer.write(batch)
        session.lastReceivedMs = batch.receivedAtMs
        if (!session.hasSamples) {
            session.hasSamples = true
            val firstSampleMs = batch.receivedAtMs - batch.sensorNs.size * PERIOD_NS / 1_000_000
            val leading = firstSampleMs - session.startedMs
            if (leading > NOTABLE_GAP_MS) {
                session.meta = session.meta.copy(leadingGapMs = leading)
                store.save(session.meta)
            }
        }
        if (batch.receivedAtMs - session.lastSyncMs >= SYNC_EVERY_MS) {
            session.writer.sync()
            session.lastSyncMs = batch.receivedAtMs
        }
    }

    @Synchronized
    fun addHeartRate(beatsPerMinute: Int) {
        val session = active ?: return
        session.heartRateSum += beatsPerMinute
        session.heartRateCount++
    }

    /** Returns the saved session, or null if nothing was being recorded. */
    fun stop(nowMs: Long): SessionMeta? {
        val session = synchronized(this) { active.also { active = null } } ?: return null
        // A failed final flush must not hide the data already on disk.
        val closed = runCatching { session.writer.close() }.isSuccess
        val silentMs = nowMs - session.lastReceivedMs
        val trailing = if (silentMs > NOTABLE_GAP_MS) silentMs else 0
        val heartRate = if (session.heartRateCount >= MIN_HEART_RATE_READINGS) {
            (session.heartRateSum / session.heartRateCount).toInt()
        } else {
            null
        }
        val status = if (closed) SessionStatus.COMPLETE else SessionStatus.PARTIAL
        return store.summarize(session.meta.copy(averageHeartRate = heartRate), status, trailing)
            .also(store::save)
    }

    private companion object {
        const val NOTABLE_GAP_MS = 2_000L
        const val SYNC_EVERY_MS = 5_000L
        const val MIN_HEART_RATE_READINGS = 20
    }
}
