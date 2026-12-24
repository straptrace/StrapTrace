package io.github.straptrace.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.AppState
import io.github.straptrace.app.R
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.Quality
import io.github.straptrace.app.core.RecordingLength
import io.github.straptrace.app.core.SAMPLE_RATE_HZ
import io.github.straptrace.app.core.SensorProblem
import io.github.straptrace.app.core.SensorStatus
import io.github.straptrace.app.core.SignalCheck
import io.github.straptrace.app.core.formatDuration
import io.github.straptrace.app.core.formatLength
import kotlin.math.ceil

/** The live signal in everyday words. Connection trouble and signal trouble always read differently. */
private data class LiveSignal(val title: String, val tone: Tone, val advice: String? = null)

private fun liveSignal(state: AppState, sensor: SensorStatus): LiveSignal = when {
    sensor.problem == SensorProblem.BLUETOOTH_OFF ->
        LiveSignal("Bluetooth is off", Tone.PROBLEM, "Turn it on so the strap can reconnect.")
    sensor.connection == ConnectionState.CONNECTING -> LiveSignal("Looking for your strap", Tone.CAUTION)
    // Unlike a lost connection, nothing is retrying here, so the user has to act.
    sensor.connection == ConnectionState.NOT_CONNECTED ->
        LiveSignal("Strap disconnected", Tone.PROBLEM, "Move closer to your phone, then search for it again.")
    sensor.connection == ConnectionState.CONNECTION_LOST ->
        LiveSignal("Strap disconnected", Tone.PROBLEM, "Move closer to your phone. It reconnects by itself.")
    !state.receiving ->
        LiveSignal("No signal arriving", Tone.PROBLEM, "Check that the strap is snug and the pads are wet.")
    sensor.skinContact == false ->
        LiveSignal("Signal needs attention", Tone.CAUTION, "The strap isn't touching your skin well. Tighten it a little.")
    state.liveQuality == null -> LiveSignal("Checking signal", Tone.NEUTRAL)
    state.liveQuality == Quality.GOOD -> LiveSignal("Good signal", Tone.GOOD)
    state.liveQuality == Quality.FAIR -> LiveSignal("Usable signal", Tone.GOOD)
    else -> LiveSignal("Signal needs attention", Tone.CAUTION, "Sit still, relax your arms and check the strap is snug.")
}

/** One short screen: see the signal, choose a duration, start. The signal check runs by itself. */
@Composable
fun PrepareScreen(
    state: AppState,
    sensor: SensorStatus,
    length: RecordingLength,
    onLength: (RecordingLength) -> Unit,
    onCheck: () -> Unit,
    onConnect: () -> Unit,
    onStart: () -> Unit,
) {
    val result = state.checkResult
    val ready = result != null && (result.quality == Quality.GOOD || result.quality == Quality.FAIR)
    val disconnected = sensor.connection == ConnectionState.NOT_CONNECTED ||
        sensor.connection == ConnectionState.CONNECTION_LOST
    val live = settled(liveSignal(state, sensor))

    ActionPage(
        actions = {
            // Pinned with the button, so nobody starts a recording without having it in view.
            Text(
                buildAnnotatedString {
                    append("StrapTrace can't diagnose any condition. ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Chest pain, trouble breathing or feeling faint? Call your local emergency number now.")
                    }
                },
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
            when {
                disconnected -> BigButton("Find my strap", onClick = onConnect)
                ready -> BigButton(
                    "Start recording", enabled = state.receiving, icon = R.drawable.ic_play, onClick = onStart,
                )
                result != null -> {
                    BigButton("Check again", enabled = state.receiving, onClick = onCheck)
                    TextButton(onStart, enabled = state.receiving) { Text("Record anyway") }
                }
                else -> BigButton("Start recording", enabled = false, icon = R.drawable.ic_play, onClick = onStart)
            }
        },
    ) {
        LiveChart(state.trace, state.receiving, 210.dp)
        when {
            !state.receiving -> Banner(live.title, live.tone, live.advice, announce = true)
            result != null -> if (ready) {
                val detail = if (result.quality == Quality.GOOD) "You're ready to record." else result.explanation
                Banner(result.quality.label, Tone.GOOD, detail, announce = true)
            } else {
                Banner("Not quite ready", Tone.CAUTION, result.explanation, announce = true)
            }
            else -> {
                val progress = state.checkProgress ?: 0f
                val left = ceil((1 - progress) * SignalCheck.DURATION_MS / 1000).toInt()
                Banner(
                    "Checking your signal", Tone.NEUTRAL,
                    "Sit still and breathe normally. About $left seconds left.", announce = true,
                ) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        Section("Recording duration") {
            LengthChoices(length, onLength)
            Hint(length.detail)
        }
    }
}

@Composable
fun RecordScreen(
    state: AppState,
    sensor: SensorStatus,
    advanced: Boolean,
    onReconnect: () -> Unit,
    onStop: () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(advanced) }
    val access = rememberSensorAccess(onReconnect)
    val live = settled(liveSignal(state, sensor))
    val target = state.targetMs

    ActionPage(
        actions = { BigButton("Stop recording", danger = true, icon = R.drawable.ic_stop) { confirming = true } },
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            RecordingPill()
            Text(formatDuration(state.elapsedMs), style = MaterialTheme.typography.displayLarge)
            Hint(if (target != null) "Stops by itself after ${formatLength(target)}" else "Tap Stop when you are done")
        }
        if (target != null) {
            LinearProgressIndicator(
                progress = { state.elapsedMs.toFloat() / target }, modifier = Modifier.fillMaxWidth(),
            )
        }
        LiveChart(state.trace, state.receiving, 220.dp)
        val missing = "Still recording: the missing part will be marked.".takeIf { !state.receiving }
        val advice = listOfNotNull(live.advice, missing).joinToString(" ").ifEmpty { null }
        Banner(live.title, live.tone, advice, announce = true)
        if (sensor.connection == ConnectionState.CONNECTION_LOST || sensor.connection == ConnectionState.NOT_CONNECTED) {
            BigButton("Search again", soft = true, onClick = access.connect)
        }
        Group {
            ExpandRow(R.drawable.ic_layers, "Live details", details) { details = !details }
            AnimatedVisibility(details) { LiveDetails(state, sensor) }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Stop recording?") },
            text = { Text("The ${formatDuration(state.elapsedMs)} recorded so far will be saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onStop()
                }) { Text("Stop and save") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Keep recording") } },
        )
    }
}

/** Shown for as long as the recording runs, even while the strap is out of reach. */
@Composable
private fun RecordingPill() {
    val signal = LocalSignalColors.current
    val pulse = rememberInfiniteTransition(label = "recording").animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 800), RepeatMode.Reverse),
        label = "dot",
    )
    Row(
        Modifier.background(signal.problemContainer, CircleShape).padding(horizontal = 14.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).graphicsLayer { alpha = pulse.value }.background(signal.problem, CircleShape))
        Text("Recording", style = MaterialTheme.typography.labelLarge, color = signal.problem)
    }
}

@Composable
private fun LiveDetails(state: AppState, sensor: SensorStatus) {
    val low = state.trace.minOfOrNull { it.microvolts.min() }
    val high = state.trace.maxOfOrNull { it.microvolts.max() }
    val contact = when (sensor.skinContact) {
        true -> "Good"
        false -> "Poor"
        null -> null
    }
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider()
        DetailRow("Heart rate (estimate)", reliableHeartRate(state, sensor)?.let { "$it bpm" })
        DetailRow("Signal, last 4 seconds", state.liveQuality?.label)
        DetailRow("Skin contact", contact)
        DetailRow("Range, last 8 seconds", if (low != null && high != null) "$low to $high µV" else null)
        DetailRow("Sampling rate (nominal)", "$SAMPLE_RATE_HZ Hz")
        DetailRow("Strap battery", sensor.batteryPercent?.let { "$it%" })
    }
}
