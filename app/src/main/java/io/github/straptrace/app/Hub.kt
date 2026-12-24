package io.github.straptrace.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import io.github.straptrace.app.core.CheckResult
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.CsvExport
import io.github.straptrace.app.core.EcgBatch
import io.github.straptrace.app.core.EcgSource
import io.github.straptrace.app.core.LiveTrace
import io.github.straptrace.app.core.Quality
import io.github.straptrace.app.core.Recorder
import io.github.straptrace.app.core.RecordingLength
import io.github.straptrace.app.core.Segment
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.SessionFile
import io.github.straptrace.app.core.SessionMeta
import io.github.straptrace.app.core.SessionStore
import io.github.straptrace.app.core.ShareChoices
import io.github.straptrace.app.core.SignalCheck
import io.github.straptrace.app.core.rateRecent
import io.github.straptrace.app.core.shareText
import io.github.straptrace.app.export.PdfExport
import io.github.straptrace.app.export.ShareFiles
import io.github.straptrace.app.export.ShareImage
import io.github.straptrace.app.recording.RecordingService
import java.io.IOException
import java.io.Writer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppState(
    val trace: List<Segment> = emptyList(),
    /** True only while ECG samples are actually arriving. */
    val receiving: Boolean = false,
    val liveQuality: Quality? = null,
    val recording: Boolean = false,
    val elapsedMs: Long = 0,
    /** When the recording stops by itself; null when it runs until the user stops it. */
    val targetMs: Long? = null,
    val checkProgress: Float? = null,
    val checkResult: CheckResult? = null,
    val sessions: List<SessionMeta> = emptyList(),
    /** A recording that has just been saved and should be shown. */
    val finishedId: String? = null,
    val message: String? = null,
)

/** A file name for exports and shares, such as straptrace-2026-12-24-1546. */
fun fileName(meta: SessionMeta): String = "straptrace-" + DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    .format(Instant.ofEpochMilli(meta.startedAtMs).atZone(ZoneId.systemDefault()))

/** Lives as long as the app process, so recording carries on without a screen. */
class Hub(
    private val context: Context,
    val source: EcgSource,
    private val store: SessionStore,
    val preferences: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val recorder = Recorder(store)
    private val trace = LiveTrace()
    private var check: SignalCheck? = null
    private var lastBatchMs = 0L
    private var stopping = false
    private val visible = MutableStateFlow(false)

    private val _state = MutableStateFlow(AppState())
    val state = _state.asStateFlow()

    val isRecording: Boolean get() = recorder.isRecording

    fun connect() = source.connect()

    fun disconnect() = source.disconnect()

    init {
        val launchedAt = System.currentTimeMillis()
        scope.launch {
            val recovered = withContext(Dispatchers.IO) { store.recoverInterrupted(launchedAt) }
            if (recovered.isNotEmpty()) {
                show("An earlier recording was interrupted. What was captured is saved as incomplete.")
            }
            refreshSessions()
        }
        scope.launch(Dispatchers.IO) { ShareFiles.clear(context) }
        scope.launch(Dispatchers.IO) { source.ecg.collect(::onBatch) }
        scope.launch {
            while (true) {
                tick()
                delay(TICK_MS)
            }
        }
        scope.launch {
            source.status.map { it.connection }.distinctUntilChanged().collect(::onConnection)
        }
        // Don't keep the strap streaming for an app nobody is looking at.
        scope.launch {
            combine(visible, state.map { it.recording }.distinctUntilChanged()) { shown, recording ->
                !shown && !recording
            }.collectLatest { idle ->
                if (idle) {
                    delay(IDLE_DISCONNECT_MS)
                    source.disconnect()
                }
            }
        }
    }

    fun setVisible(shown: Boolean) {
        visible.value = shown
    }

    @Synchronized
    private fun onBatch(batch: EcgBatch) {
        lastBatchMs = batch.receivedAtMs
        val segments = trace.add(batch)
        check?.add(batch)
        try {
            recorder.add(batch)
        } catch (e: IOException) {
            Log.e(TAG, "Saving failed", e)
            show("Recording stopped because data could not be saved. Check free storage.")
            stopRecording()
        }
        _state.update { it.copy(trace = segments, receiving = true, liveQuality = rateRecent(segments)) }
    }

    @Synchronized
    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val sensor = source.status.value
        val receiving = sensor.connection == ConnectionState.CONNECTED && now - lastBatchMs < SILENCE_MS
        var finished: CheckResult? = null
        check?.let {
            if (it.progress(now) >= 1f) {
                finished = it.finish(now, sensor.skinContact)
                check = null
            }
        }
        val startedMs = recorder.startedMs()
        val quality = state.value.liveQuality
        if (startedMs != null && receiving && sensor.skinContact != false &&
            (quality == Quality.GOOD || quality == Quality.FAIR)
        ) {
            sensor.heartRate?.let(recorder::addHeartRate)
        }
        // After stopping, the final time stays on screen while the recording is being saved.
        val elapsedMs = if (startedMs != null) now - startedMs else state.value.elapsedMs
        val targetMs = state.value.targetMs
        _state.update {
            it.copy(
                receiving = receiving,
                liveQuality = if (receiving) it.liveQuality else null,
                checkProgress = check?.progress(now),
                checkResult = finished ?: it.checkResult,
                elapsedMs = if (targetMs != null) minOf(elapsedMs, targetMs) else elapsedMs,
            )
        }
        if (startedMs != null && !stopping &&
            elapsedMs >= (targetMs ?: RecordingLength.MAX_MS) + RecordingLength.STOP_MARGIN_MS
        ) {
            if (targetMs == null) show("The recording reached the 24-hour limit and was saved.")
            stopRecording()
        }
    }

    @Synchronized
    private fun onConnection(connection: ConnectionState) {
        if (connection == ConnectionState.NOT_CONNECTED && !recorder.isRecording) {
            trace.clear()
            _state.update { it.copy(trace = emptyList(), receiving = false, liveQuality = null) }
        }
    }

    @Synchronized
    fun startCheck() {
        check = SignalCheck(SystemClock.elapsedRealtime())
        _state.update { it.copy(checkProgress = 0f, checkResult = null) }
    }

    @Synchronized
    fun cancelCheck() {
        check = null
        _state.update { it.copy(checkProgress = null, checkResult = null) }
    }

    fun startRecording(length: RecordingLength) {
        if (recorder.isRecording) return
        cancelCheck()
        try {
            recorder.start(
                source.status.value.deviceName ?: "Polar H10",
                System.currentTimeMillis(),
                SystemClock.elapsedRealtime(),
            )
        } catch (e: IOException) {
            Log.e(TAG, "Could not start recording", e)
            show("Could not start recording. Check free storage.")
            return
        }
        _state.update { it.copy(recording = true, elapsedMs = 0, targetMs = length.durationMs) }
        context.startForegroundService(Intent(context, RecordingService::class.java))
    }

    fun stopRecording() {
        scope.launch {
            if (stopping) return@launch
            stopping = true
            val meta = try {
                withContext(Dispatchers.IO) { recorder.stop(SystemClock.elapsedRealtime()) }
            } catch (e: Exception) {
                Log.e(TAG, "Could not finish recording", e)
                show("The recording could not be finished. Restart the app to recover it.")
                null
            }
            stopping = false
            if (!recorder.isRecording) context.stopService(Intent(context, RecordingService::class.java))
            refreshSessions()
            _state.update { it.copy(recording = recorder.isRecording, finishedId = meta?.id ?: it.finishedId) }
        }
    }

    private suspend fun refreshSessions() {
        val sessions = withContext(Dispatchers.IO) { store.list() }
        _state.update { it.copy(sessions = sessions) }
    }

    /** Works out the technical details here too, so screens never do it while drawing. */
    suspend fun load(id: String): SessionData? = withContext(Dispatchers.IO) { store.data(id)?.also { it.details } }

    suspend fun preview(id: String): IntArray? =
        withContext(Dispatchers.IO) { runCatching { store.preview(id) }.getOrNull() }

    suspend fun shareImage(data: SessionData, startNs: Long): Bitmap =
        withContext(Dispatchers.Default) { ShareImage.draw(data, startNs) }

    /** Prepares the Android Sharesheet. Null when the files could not be written. */
    suspend fun shareIntent(meta: SessionMeta, choices: ShareChoices, image: Bitmap?, startNs: Long): Intent? =
        withContext(Dispatchers.IO) {
            val csv: (Writer) -> Unit = { CsvExport.write(meta, SessionFile.read(store.rawFile(meta.id)), it) }
            try {
                ShareFiles.intent(
                    context = context,
                    name = fileName(meta),
                    text = shareText(meta, choices, startNs),
                    image = image.takeIf { choices.image },
                    csv = csv.takeIf { choices.rawData },
                )
            } catch (e: IOException) {
                Log.e(TAG, "Could not prepare the share", e)
                show("Could not prepare the files. Check free storage.")
                null
            }
        }

    fun setNote(id: String, note: String) {
        scope.launch {
            withContext(Dispatchers.IO) { store.setNote(id, note) }
            refreshSessions()
        }
    }

    fun delete(id: String) {
        scope.launch {
            withContext(Dispatchers.IO) { store.delete(id) }
            refreshSessions()
            show("Recording deleted.")
        }
    }

    fun deleteAll() {
        scope.launch {
            withContext(Dispatchers.IO) { store.list().forEach { store.delete(it.id) } }
            refreshSessions()
            show("All recordings deleted.")
        }
    }

    fun export(id: String, target: Uri, asPdf: Boolean) {
        scope.launch {
            show("Creating the file…")
            val outcome = withContext(Dispatchers.IO) { runCatching { write(id, target, asPdf) } }
            show(
                outcome.fold(
                    onSuccess = { "Saved $it to the folder you chose." },
                    onFailure = { "Export failed: ${it.message}" },
                )
            )
        }
    }

    private fun write(id: String, target: Uri, asPdf: Boolean): String {
        val data = checkNotNull(store.data(id)) { "Session not found" }
        val stream = checkNotNull(context.contentResolver.openOutputStream(target, "wt")) { "Cannot write there" }
        stream.use { out ->
            if (asPdf) {
                PdfExport.write(data, out)
            } else {
                val writer = out.bufferedWriter()
                CsvExport.write(data.meta, SessionFile.read(store.rawFile(id)), writer)
                writer.flush()
            }
        }
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        return context.contentResolver.query(target, columns, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "the file"
    }

    private fun show(message: String) {
        _state.update { it.copy(message = message) }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun consumeFinished() {
        _state.update { it.copy(finishedId = null) }
    }

    private companion object {
        const val TAG = "Hub"
        const val TICK_MS = 500L
        const val SILENCE_MS = 2_500L
        const val IDLE_DISCONNECT_MS = 30_000L
    }
}
