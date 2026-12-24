package io.github.straptrace.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.Hub
import io.github.straptrace.app.R
import io.github.straptrace.app.Settings
import io.github.straptrace.app.ThemeChoice
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.SensorStatus

@Composable
fun SettingsScreen(
    hub: Hub,
    settings: Settings,
    sensor: SensorStatus,
    recordings: Int,
    onConnect: () -> Unit,
    onGuide: () -> Unit,
    onAbout: () -> Unit,
) {
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    val save = hub.preferences::save
    Page {
        Section("Your strap") {
            Group {
                if (sensor.connection == ConnectionState.CONNECTED) {
                    val battery = sensor.batteryPercent?.let { ", battery $it%" }.orEmpty()
                    GroupRow(R.drawable.ic_strap, sensor.deviceName ?: "Polar H10", "Connected$battery")
                    HorizontalDivider()
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                        Hint("Disconnect before taking the strap off, to save its battery.")
                        TextButton(hub::disconnect, contentPadding = PaddingValues(0.dp)) { Text("Disconnect") }
                    }
                } else {
                    GroupRow(R.drawable.ic_strap, "Connect a Polar H10", "Not connected", onClick = onConnect)
                }
            }
        }
        Section("Recording") {
            Group {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Usual duration", style = MaterialTheme.typography.titleMedium)
                    LengthChoices(settings.length) { save(settings.copy(length = it)) }
                }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(settings.advanced, role = Role.Switch) { save(settings.copy(advanced = it)) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(R.drawable.ic_layers)
                    Column(Modifier.weight(1f)) {
                        Text("Advanced view", style = MaterialTheme.typography.titleMedium)
                        Hint("Open recordings at their technical details, and show live details while recording.")
                    }
                    Switch(settings.advanced, onCheckedChange = null)
                }
            }
        }
        Section("Appearance") {
            Choices(ThemeChoice.entries, settings.theme, { it.label }) { save(settings.copy(theme = it)) }
        }
        Section("Your data") {
            Banner(
                "Stored only on this phone", Tone.NEUTRAL,
                "StrapTrace has no account and no internet access. A recording leaves only when you save a copy or share it.",
                icon = R.drawable.ic_lock,
            )
            Group {
                GroupRow(
                    R.drawable.ic_delete, "Delete all recordings",
                    if (recordings == 0) "There are none" else "$recordings on this phone",
                    danger = true,
                ) { if (recordings > 0) confirmingDelete = true }
            }
        }
        Section("Help") {
            Group {
                GroupRow(
                    R.drawable.ic_help, "How to record", "Wearing the strap and getting a clear signal", onClick = onGuide,
                )
                HorizontalDivider()
                GroupRow(
                    R.drawable.ic_info, "About StrapTrace", "Not a medical device, licences and version", onClick = onAbout,
                )
            }
        }
    }
    if (confirmingDelete) {
        ConfirmDelete(
            title = "Delete all $recordings recordings?",
            text = "They are removed from this phone and can't be brought back. Copies you saved or shared are not affected.",
            onDismiss = { confirmingDelete = false },
            onDelete = hub::deleteAll,
        )
    }
}
