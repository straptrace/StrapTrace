package io.github.straptrace.app.core

import java.io.Writer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object CsvExport {
    fun write(meta: SessionMeta, batches: List<EcgBatch>, out: Writer, zone: ZoneId = ZoneId.systemDefault()) {
        val clock = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx").withZone(zone)
        val timeline = Timeline()
        var segment = 1
        out.write("timestamp,elapsed_s,microvolts,segment,sensor_time_ns\n")
        for (batch in batches) {
            val placed = timeline.place(batch)
            if (placed.gapBeforeNs > 0) segment++
            for (i in placed.timesNs.indices) {
                val elapsedNs = meta.leadingGapMs * 1_000_000 + placed.timesNs[i]
                val micros = (elapsedNs % 1_000_000_000 / 1_000).toString().padStart(6, '0')
                out.write(clock.format(Instant.ofEpochMilli(meta.startedAtMs + elapsedNs / 1_000_000)))
                out.write(",${elapsedNs / 1_000_000_000}.$micros,${batch.microvolts[i]},$segment,${batch.sensorNs[i]}\n")
            }
        }
    }
}
