package io.github.straptrace.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.Hub
import io.github.straptrace.app.R
import io.github.straptrace.app.core.Quality
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.SessionMeta
import io.github.straptrace.app.core.clearestStartNs
import io.github.straptrace.app.core.describe
import io.github.straptrace.app.core.formatDate
import io.github.straptrace.app.core.formatDateTime
import io.github.straptrace.app.core.formatDuration
import io.github.straptrace.app.core.formatLength
import io.github.straptrace.app.core.formatTime
import io.github.straptrace.app.core.gapSummary
import io.github.straptrace.app.fileName
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val NOTE_LIMIT = 200
private const val PREVIEW_NS = 6_000_000_000L

private fun month(session: SessionMeta): String = DateTimeFormatter.ofPattern("LLLL yyyy")
    .format(Instant.ofEpochMilli(session.startedAtMs).atZone(ZoneId.systemDefault()))

@Composable
fun HistoryScreen(hub: Hub, sessions: List<SessionMeta>, onOpen: (String) -> Unit, onStart: () -> Unit) {
    if (sessions.isEmpty()) {
        Page {
            SensorIllustration(Search.IDLE)
            Text("No recordings yet", style = MaterialTheme.typography.titleLarge)
            Hint("Recordings you save appear here. They stay on this phone.")
            BigButton("Start recording", icon = R.drawable.ic_play, onClick = onStart)
        }
        return
    }
    val months = remember(sessions) { sessions.groupBy(::month) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for ((title, group) in months) {
            item(key = title) {
                Text(
                    title,
                    Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth().padding(top = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            items(group, key = { it.id }) { session ->
                Box(Modifier.widthIn(max = PAGE_WIDTH)) { SessionCard(hub, session) { onOpen(session.id) } }
            }
        }
    }
}

@Composable
fun SessionCard(hub: Hub, session: SessionMeta, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Group {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(84.dp, 48.dp).background(colors.primaryContainer, MaterialTheme.shapes.small)
                    .padding(horizontal = 6.dp, vertical = 7.dp),
            ) { TraceThumbnail(hub, session.id, Modifier.fillMaxSize()) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(formatDate(session.startedAtMs), style = MaterialTheme.typography.titleMedium)
                Hint("${formatTime(session.startedAtMs)}, ${formatLength(session.durationMs)}")
                StatusLabel(session.quality.label, toneOf(session.quality))
                if (session.note.isNotEmpty()) {
                    Text(
                        session.note, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

/** Shown once, right after stopping. Says whether it worked and what to do next. */
@Composable
fun CompleteScreen(
    meta: SessionMeta,
    data: SessionData?,
    onView: () -> Unit,
    onAdvanced: () -> Unit,
    onShare: () -> Unit,
    onAgain: () -> Unit,
) {
    val usable = meta.quality == Quality.GOOD || meta.quality == Quality.FAIR
    ActionPage(
        actions = {
            if (usable) {
                BigButton("View summary", onClick = onView)
            } else {
                BigButton("Record again", icon = R.drawable.ic_play, onClick = onAgain)
            }
        },
    ) {
        if (usable) {
            Banner("Recording saved", Tone.GOOD, formatDateTime(meta.startedAtMs), announce = true, hero = true)
        } else {
            Banner("Recording saved", Tone.CAUTION, describe(meta), announce = true, hero = true)
        }
        Facts(
            formatLength(meta.durationMs), "Signal", meta.quality.label.removeSuffix(" signal"),
            toneColor(toneOf(meta.quality)),
        )
        TracePreview(data)
        if (!usable) {
            Section("For a clearer recording") {
                TextGroup {
                    Steps(
                        listOf(
                            "Wet the pads and tighten the strap a little.",
                            "Sit or lie still with your arms relaxed.",
                            "Keep your phone within reach.",
                        ),
                        ticked = true,
                    )
                }
            }
        }
        Group {
            if (!usable) {
                GroupRow(R.drawable.ic_file, "View summary", onClick = onView)
                HorizontalDivider()
            }
            GroupRow(R.drawable.ic_layers, "Advanced details", "Full waveform and technical data", onClick = onAdvanced)
            HorizontalDivider()
            GroupRow(R.drawable.ic_share, "Share with AI", "Optional. You choose what to send", onClick = onShare)
        }
    }
}

/** A clean stretch of the trace, or a placeholder of the same size while it loads. */
@Composable
private fun TracePreview(data: SessionData?, onClick: (() -> Unit)? = null) {
    val card = Modifier.fillMaxWidth().height(150.dp).chartCard()
    if (data == null) {
        Box(card, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val start = remember(data) { data.clearestStartNs(PREVIEW_NS) }
    val tappable = if (onClick == null) card else card.clickable(onClickLabel = "Explore the waveform", onClick = onClick)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EcgChart(data.segments, data.gaps, PREVIEW_NS, "Preview of the ECG waveform", tappable) { start }
        Hint("6 seconds from ${formatDuration(start / 1_000_000)}")
    }
}

/** The simple view: was it captured, and where next. Everything technical is one tap further. */
@Composable
fun SummaryScreen(
    hub: Hub,
    meta: SessionMeta,
    data: SessionData?,
    onShare: () -> Unit,
    onAdvanced: () -> Unit,
    onDeleted: () -> Unit,
) {
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    ActionPage(actions = { BigButton("Share with AI", icon = R.drawable.ic_share, onClick = onShare) }) {
        Text(formatDateTime(meta.startedAtMs), style = MaterialTheme.typography.titleLarge)
        Facts(
            formatLength(meta.durationMs), "Captured", meta.continuityPercent?.let { "$it%" } ?: "Not available",
        )
        TracePreview(data, onAdvanced)
        Banner(meta.quality.label, toneOf(meta.quality), "${describe(meta)} ${gapSummary(meta)}")
        Hint("This describes how clear the recording is, not your health.")
        Group {
            GroupRow(
                R.drawable.ic_layers, "Advanced details", "Full waveform, signal quality and technical data",
                onClick = onAdvanced,
            )
            HorizontalDivider()
            NoteRow(meta) { hub.setNote(meta.id, it) }
        }
        SaveCopies(meta) { uri, pdf -> hub.export(meta.id, uri, pdf) }
        Group {
            GroupRow(R.drawable.ic_delete, "Delete recording", danger = true) { confirmingDelete = true }
        }
    }
    if (confirmingDelete) {
        ConfirmDelete(
            title = "Delete this recording?",
            text = "It is removed from this phone and can't be brought back. Copies you saved or shared are not affected.",
            onDismiss = { confirmingDelete = false },
        ) {
            hub.delete(meta.id)
            onDeleted()
        }
    }
}

@Composable
fun ConfirmDelete(title: String, text: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDelete()
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NoteRow(meta: SessionMeta, onSave: (String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val title = if (meta.note.isEmpty()) "Add a note" else "Your note"
    GroupRow(R.drawable.ic_note, title, meta.note.ifEmpty { null }) { editing = true }
    if (editing) {
        var text by rememberSaveable { mutableStateOf(meta.note) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Note") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(NOTE_LIMIT) },
                    placeholder = { Text("For example: after a walk") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSave(text)
                    editing = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

/** Saves a file where the user chooses, through the system file picker. */
@Composable
fun SaveCopies(meta: SessionMeta, onExport: (Uri, Boolean) -> Unit) {
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { onExport(it, false) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let { onExport(it, true) }
    }
    val name = fileName(meta)
    Section("Save a copy") {
        Group {
            GroupRow(R.drawable.ic_file, "PDF report", "Summary and ECG strips") { pdf.launch("$name.pdf") }
            HorizontalDivider()
            GroupRow(R.drawable.ic_table, "Raw data (CSV)", "Every sample, for other tools") { csv.launch("$name.csv") }
        }
    }
}
