package io.github.straptrace.app.core

import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.CRC32

/**
 * Append-only raw ECG file holding samples exactly as received.
 * Every block is checksummed, so a crash can only cost the block being written.
 *
 * Header: magic, version. Block: payload length, payload, CRC32.
 * Payload: stream-start flag, phone time, then (sensor time, microvolts) per sample.
 */
object SessionFile {
    private const val MAGIC = 0x53545243
    private const val VERSION = 1
    private const val FIXED_BYTES = 9
    private const val SAMPLE_BYTES = 12
    private const val MAX_BLOCK_BYTES = 1_000_000

    class Writer(file: File) : Closeable {
        private val out = FileOutputStream(file)

        init {
            out.write(ByteBuffer.allocate(8).putInt(MAGIC).putInt(VERSION).array())
        }

        fun write(batch: EcgBatch) {
            val length = FIXED_BYTES + batch.sensorNs.size * SAMPLE_BYTES
            val block = ByteBuffer.allocate(length + 8)
            block.putInt(length)
            block.put(if (batch.streamStart) 1 else 0)
            block.putLong(batch.receivedAtMs)
            for (i in batch.sensorNs.indices) {
                block.putLong(batch.sensorNs[i])
                block.putInt(batch.microvolts[i])
            }
            block.putInt(checksum(block.array(), 4, length))
            out.write(block.array())
        }

        fun sync() = out.fd.sync()

        override fun close() {
            out.use { sync() }
        }
    }

    /** Returns every intact block, up to [limit], and ignores a truncated or damaged tail. */
    fun read(file: File, limit: Int = Int.MAX_VALUE): List<EcgBatch> {
        val batches = mutableListOf<EcgBatch>()
        if (!file.exists()) return batches
        try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                if (input.readInt() != MAGIC || input.readInt() != VERSION) return batches
                while (batches.size < limit) {
                    val length = input.readInt()
                    val sampleBytes = length - FIXED_BYTES
                    if (length > MAX_BLOCK_BYTES || sampleBytes <= 0 || sampleBytes % SAMPLE_BYTES != 0) break
                    val payload = ByteArray(length)
                    input.readFully(payload)
                    if (input.readInt() != checksum(payload, 0, length)) break
                    batches += parse(payload)
                }
            }
        } catch (_: EOFException) {
            // Normal end of file, or a block cut short by a crash.
        } catch (e: IOException) {
            if (batches.isEmpty()) throw e
        }
        return batches
    }

    private fun parse(payload: ByteArray): EcgBatch {
        val buffer = ByteBuffer.wrap(payload)
        val streamStart = buffer.get() == 1.toByte()
        val receivedAtMs = buffer.long
        val count = (payload.size - FIXED_BYTES) / SAMPLE_BYTES
        val sensorNs = LongArray(count)
        val microvolts = IntArray(count)
        for (i in 0 until count) {
            sensorNs[i] = buffer.long
            microvolts[i] = buffer.int
        }
        return EcgBatch(sensorNs, microvolts, receivedAtMs, streamStart)
    }

    private fun checksum(bytes: ByteArray, offset: Int, length: Int): Int =
        CRC32().apply { update(bytes, offset, length) }.value.toInt()
}
