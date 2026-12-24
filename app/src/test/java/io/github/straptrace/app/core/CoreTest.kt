package io.github.straptrace.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.StringWriter
import java.time.ZoneOffset
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

private const val PACKET = 73
private const val PACKET_MS = PACKET * PERIOD_NS / 1_000_000

/** A crude ECG: a small slow wave with a sharp spike at each beat. */
private fun ecg(index: Int, beats: Set<Int>): Int {
    val beat = (index - 4..index + 4).firstOrNull { it in beats }
    val spike = if (beat == null) 0.0 else 1200 * exp(-((index - beat) * (index - beat)) / 3.0)
    return (spike + 40 * sin(2 * PI * index / 130.0)).toInt()
}

private val regularBeats = (50..20_000 step 110).toSet()

/** The [number]th packet of a steady stream starting at phone time [startMs]. */
private fun packet(
    number: Int,
    startMs: Long = 1_000,
    sensorOffsetNs: Long = 5_000_000_000,
    streamStart: Boolean = false,
    value: (Int) -> Int = { ecg(it, regularBeats) },
) = EcgBatch(
    sensorNs = LongArray(PACKET) { sensorOffsetNs + (number * PACKET + it) * PERIOD_NS },
    microvolts = IntArray(PACKET) { value(number * PACKET + it) },
    receivedAtMs = startMs + (number + 1) * PACKET_MS,
    streamStart = streamStart,
)

private fun meterFor(value: (Int) -> Int) =
    QualityMeter().apply { add(IntArray(15 * SAMPLE_RATE_HZ) { value(it) }) }.rate(1.0)

class CoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun continuousPacketsHaveNoGap() {
        val timeline = Timeline()
        repeat(5) { assertEquals(0L, timeline.place(packet(it)).gapBeforeNs) }
    }

    @Test
    fun lostPacketBecomesAGapInsteadOfStretchedSamples() {
        val timeline = Timeline()
        val first = timeline.place(packet(0))
        // Packet 1 is lost, so the SDK spreads packet 2 over the time of both.
        val next = packet(2)
        val previousEnd = packet(0).sensorNs.last()
        val step = (next.sensorNs.last() - previousEnd) / PACKET
        val stretched = EcgBatch(
            LongArray(PACKET) { previousEnd + step * (it + 1) }, next.microvolts, next.receivedAtMs,
        )
        val placed = timeline.place(stretched)
        assertEquals((PACKET * PERIOD_NS).toDouble(), placed.gapBeforeNs.toDouble(), 2.0 * PERIOD_NS)
        assertEquals(PERIOD_NS, placed.timesNs[1] - placed.timesNs[0])
        assertTrue(placed.timesNs.first() > first.timesNs.last())
    }

    @Test
    fun sensorClockResetAcrossReconnectUsesPhoneClock() {
        val timeline = Timeline()
        timeline.place(packet(0))
        val after = timeline.place(packet(0, startMs = 11_000, sensorOffsetNs = 1, streamStart = true))
        assertEquals(10.0, after.gapBeforeNs / 1e9, 0.6)
    }

    @Test
    fun damagedTailIsIgnored() {
        val file = folder.newFile()
        SessionFile.Writer(file).use { writer -> repeat(3) { writer.write(packet(it)) } }
        file.writeBytes(file.readBytes().dropLast(10).toByteArray())
        val batches = SessionFile.read(file)
        assertEquals(2, batches.size)
        assertArrayEquals(packet(1).microvolts, batches[1].microvolts)
        assertArrayEquals(packet(1).sensorNs, batches[1].sensorNs)
    }

    @Test
    fun disconnectDuringRecordingIsDisclosed() {
        val store = SessionStore(folder.root)
        val recorder = Recorder(store)
        recorder.start("Polar H10 TEST", wallMs = 0, nowMs = 1_000)
        repeat(20) { recorder.add(packet(it)) }
        repeat(20) { recorder.add(packet(it, startMs = 22_000, sensorOffsetNs = 1, streamStart = it == 0)) }
        val meta = recorder.stop(nowMs = 22_000 + 20 * PACKET_MS)!!

        assertEquals(1, meta.gapCount)
        assertEquals(10.0, meta.gapMs / 1000.0, 0.7)
        assertEquals(Quality.INCOMPLETE, meta.quality)
        assertEquals(SessionStatus.COMPLETE, meta.status)
        val data = store.data(meta.id)!!
        assertEquals(2, data.segments.size)
        assertEquals(1, data.gaps.size)

        val csv = StringWriter()
        CsvExport.write(meta, SessionFile.read(store.rawFile(meta.id)), csv, ZoneOffset.UTC)
        val rows = csv.toString().trim().lines().drop(1).map { it.split(",") }
        assertEquals(40 * PACKET, rows.size)
        assertEquals(data.segments.flatMap { it.microvolts.toList() }, rows.map { it[2].toInt() })
        assertEquals("2", rows.last()[3])
        assertEquals("1970-01-01T00:00:00.000+00:00", rows.first()[0])
    }

    @Test
    fun missingStartAndEndCountAsGaps() {
        val recorder = Recorder(SessionStore(folder.root))
        recorder.start("Polar H10 TEST", wallMs = 0, nowMs = 1_000)
        repeat(20) { recorder.add(packet(it, startMs = 6_000)) }
        val meta = recorder.stop(nowMs = 6_000 + 20 * PACKET_MS + 4_000)!!
        assertEquals(2, meta.gapCount)
        assertEquals(9.0, meta.gapMs / 1000.0, 0.1)
    }

    @Test
    fun timedRecordingCapturesAtLeastTheChosenLength() {
        val target = RecordingLength.QUICK.durationMs!!
        for (delayMs in 0L..PACKET_MS step 40) {
            val recorder = Recorder(SessionStore(folder.newFolder()))
            recorder.start("Polar H10 TEST", wallMs = 0, nowMs = 1_000)
            val stopAt = 1_000 + target + RecordingLength.STOP_MARGIN_MS
            generateSequence(0) { it + 1 }.map { packet(it, startMs = 1_000 + delayMs - PACKET_MS) }
                .takeWhile { it.receivedAtMs <= stopAt }.forEach(recorder::add)
            val meta = recorder.stop(stopAt)!!
            assertTrue("${meta.durationMs}", meta.durationMs in target..target + 2_000)
        }
    }

    @Test
    fun interruptedSessionIsRecoveredAsPartial() {
        val store = SessionStore(folder.root)
        val recorder = Recorder(store)
        recorder.start("Polar H10 TEST", wallMs = 100, nowMs = 1_000)
        repeat(10) { recorder.add(packet(it)) }
        assertTrue(store.list().isEmpty())

        val recovered = SessionStore(folder.root).recoverInterrupted(startedBeforeMs = 200).single()
        assertEquals(SessionStatus.PARTIAL, recovered.status)
        assertEquals(Quality.INCOMPLETE, recovered.quality)
        assertEquals(10 * PACKET * PERIOD_NS / 1_000_000, recovered.durationMs)
        assertEquals(listOf(recovered), store.list())
    }

    @Test
    fun noteSurvivesReload() {
        val store = SessionStore(folder.root)
        val id = store.create("Polar H10", 1).id
        store.setNote(id, "  after exercise: ran = 5 km\nfelt fine  ")
        assertEquals("after exercise: ran = 5 km\nfelt fine", SessionStore(folder.root).load(id)!!.note)
    }

    @Test
    fun qualityReflectsUsabilityNotRhythm() {
        val irregular = generateSequence(40) { it + Random(it).nextInt(60, 190) }.take(40).toSet()
        assertEquals(Quality.GOOD, meterFor { ecg(it, regularBeats) })
        assertEquals(Quality.GOOD, meterFor { ecg(it, irregular) })
        assertEquals(Quality.NO_SIGNAL, meterFor { 3 })
        val random = Random(1)
        assertEquals(Quality.POOR, meterFor { random.nextInt(-600, 600) })
    }

    @Test
    fun signalCheckNeverReportsReadyWithoutData() {
        val empty = SignalCheck(0).finish(15_000, skinContact = null)
        assertEquals(Quality.NO_SIGNAL, empty.quality)

        val stopped = SignalCheck(1_000)
        repeat(20) { stopped.add(packet(it)) }
        assertEquals(Quality.POOR, stopped.finish(16_000, skinContact = null).quality)

        val steady = SignalCheck(1_000)
        repeat(26) { steady.add(packet(it)) }
        assertEquals(Quality.GOOD, steady.finish(16_000, skinContact = null).quality)
        assertEquals(Quality.POOR, steady.finish(16_000, skinContact = false).quality)
    }

    /** Forty seconds of steady signal, except for noise while [noisy] is true for the sample's second. */
    private fun recorded(noisy: (Int) -> Boolean): SessionData {
        val random = Random(2)
        val value = { i: Int -> if (noisy(i / SAMPLE_RATE_HZ)) random.nextInt(-600, 600) else ecg(i, regularBeats) }
        val store = SessionStore(folder.newFolder())
        val recorder = Recorder(store)
        recorder.start("Polar H10 12345678", wallMs = 0, nowMs = 1_000)
        repeat(72) { recorder.add(packet(it, value = value)) }
        return store.data(recorder.stop(1_000 + 72 * PACKET_MS)!!.id)!!
    }

    @Test
    fun clearestPartAvoidsNoise() {
        val spanNs = 10_000_000_000L
        assertEquals(0L, recorded { false }.clearestStartNs(spanNs))
        val start = recorded { it < 12 }.clearestStartNs(spanNs) / 1_000_000_000
        assertTrue("$start", start in 12..14)
        // Nothing is clean, or the recording is shorter than the span: still a valid start.
        assertEquals(0L, recorded { true }.clearestStartNs(120_000_000_000L))
    }

    @Test
    fun measuredRateIgnoresGaps() {
        val timeline = Timeline()
        val early = (0 until 5).map { timeline.place(packet(it)) }
        val late = (0 until 5).map { timeline.place(packet(it, startMs = 60_000, sensorOffsetNs = 1, streamStart = it == 0)) }
        val details = detailsOf(joinSegments(early + late))
        assertEquals(130.0, details.measuredRateHz!!, 0.1)
        assertEquals(10 * PACKET, details.sampleCount)
    }

    @Test
    fun sharedTextContainsOnlyWhatWasChosen() {
        val meta = recorded { false }.meta.copy(note = "private note", averageHeartRate = 78)
        // The saved note is never shared by itself; only what the user puts in the share is.
        val everything = shareText(meta, ShareChoices(rawData = true, note = "after a walk", question = "Why?"), 0)
        for (part in listOf("Why?", "78 bpm", "after a walk", "CSV", "Image")) assertTrue(part, part in everything)
        assertTrue("serial number leaked", "12345678" !in everything)

        val standard = shareText(meta, ShareChoices(), 0)
        assertTrue("private note" !in standard && "CSV" !in standard)
        val imageOnly = shareText(meta, ShareChoices(details = false, question = " "), 0)
        assertTrue(imageOnly, "78 bpm" !in imageOnly && imageOnly.startsWith("Attached"))
        assertEquals("", shareText(meta, ShareChoices(image = false, details = false, question = ""), 0))
    }
}
