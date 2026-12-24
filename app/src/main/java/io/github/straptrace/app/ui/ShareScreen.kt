package io.github.straptrace.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.Hub
import io.github.straptrace.app.R
import io.github.straptrace.app.core.DEFAULT_QUESTION
import io.github.straptrace.app.core.SHARE_EXCERPT_NS
import io.github.straptrace.app.core.SessionData
import io.github.straptrace.app.core.SessionMeta
import io.github.straptrace.app.core.ShareChoices
import io.github.straptrace.app.core.clearestStartNs
import io.github.straptrace.app.core.formatDuration
import io.github.straptrace.app.core.shareText
import kotlinx.coroutines.launch

private const val NOTE_LIMIT = 200

/**
 * Shows exactly what will be sent, then hands over to the Android Sharesheet. StrapTrace itself has no internet access.
 * [requestedStartNs] is the part picked in the advanced view; null means the clearest part.
 */
@Composable
fun ShareScreen(hub: Hub, meta: SessionMeta, data: SessionData?, requestedStartNs: Long?) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var image by rememberSaveable { mutableStateOf(true) }
    var details by rememberSaveable { mutableStateOf(true) }
    var rawData by rememberSaveable { mutableStateOf(false) }
    var addNote by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf(meta.note) }
    var question by rememberSaveable { mutableStateOf(DEFAULT_QUESTION) }
    var showText by rememberSaveable { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }

    val startNs = remember(data, requestedStartNs) {
        val latest = ((data?.durationNs ?: 0L) - SHARE_EXCERPT_NS).coerceAtLeast(0)
        (requestedStartNs ?: data?.clearestStartNs(SHARE_EXCERPT_NS) ?: 0L).coerceIn(0, latest)
    }
    val picture by produceState<Bitmap?>(null, data, startNs) {
        value = data?.let { hub.shareImage(it, startNs) }
    }
    val choices = ShareChoices(image, details, rawData, if (addNote) note else "", question)
    val message = shareText(meta, choices, startNs)

    ActionPage(
        actions = {
            BigButton(
                "Choose an app",
                enabled = !choices.isEmpty && !preparing && (picture != null || !image),
                icon = R.drawable.ic_share,
            ) {
                preparing = true
                scope.launch {
                    try {
                        hub.shareIntent(meta, choices, picture, startNs)?.let(context::startActivity)
                    } catch (_: ActivityNotFoundException) {
                        // A phone without a share sheet still has "Copy the text".
                    } finally {
                        preparing = false
                    }
                }
            }
        },
    ) {
        Banner(
            "Your choice, every time", Tone.NEUTRAL, "Nothing leaves this phone until you pick an app.",
            icon = R.drawable.ic_lock,
        )
        Section("Select what to share") {
            Group {
                val seconds = minOf(SHARE_EXCERPT_NS, data?.durationNs ?: 0L) / 1_000_000_000
                val part = if (requestedStartNs == null) "the clearest part" else "the part you chose"
                Choice(
                    R.drawable.ic_image, "Waveform image",
                    "$seconds seconds from ${formatDuration(startNs / 1_000_000)}, $part", image,
                ) { image = it }
                if (image) {
                    val loaded = picture
                    if (loaded == null) {
                        Loading(Modifier.padding(24.dp))
                    } else {
                        Image(
                            loaded.asImageBitmap(),
                            contentDescription = "The waveform image that will be sent",
                            Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
                HorizontalDivider()
                Choice(
                    R.drawable.ic_file, "Recording details",
                    "Date, duration, quality, sensor model and estimated heart rate", details,
                ) { details = it }
                HorizontalDivider()
                Choice(
                    R.drawable.ic_table, "All raw samples (CSV)",
                    "Only some apps accept this. If yours isn't offered, turn it off.", rawData,
                ) { rawData = it }
                HorizontalDivider()
                Choice(R.drawable.ic_note, "My note", "Optional", addNote) { addNote = it }
                if (addNote) {
                    OutlinedTextField(
                        note, { note = it.take(NOTE_LIMIT) },
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        placeholder = { Text("For example: at rest, after exercise") },
                        shape = MaterialTheme.shapes.small,
                    )
                }
            }
        }
        Section("Your question") {
            OutlinedTextField(
                question, { question = it }, Modifier.fillMaxWidth(), minLines = 3, shape = MaterialTheme.shapes.small,
            )
            Hint("Change it, or clear it to send none.")
            if (question != DEFAULT_QUESTION) {
                TextButton(onClick = { question = DEFAULT_QUESTION }) { Text("Use the suggested question") }
            }
        }
        Group {
            ExpandRow(R.drawable.ic_chat, "See the exact text", showText) { showText = !showText }
            if (showText) Hint(message, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
            HorizontalDivider()
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                Hint("Some apps keep only the image. If yours does, paste the text into the chat.")
                TextButton(
                    onClick = {
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("ECG recording", message))) }
                    },
                    enabled = message.isNotEmpty(),
                    contentPadding = PaddingValues(0.dp),
                ) { Text("Copy the text") }
            }
        }
        Banner(
            "The app you pick receives this data", Tone.NEUTRAL,
            "Its own privacy policy applies from then on. AI answers can be wrong and don't replace a doctor.",
            icon = R.drawable.ic_info,
        )
    }
}

@Composable
private fun Choice(icon: Int, title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Hint(detail)
        }
        IconBadge(icon)
    }
}
