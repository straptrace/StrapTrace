package io.github.straptrace.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.AppState
import io.github.straptrace.app.Hub
import io.github.straptrace.app.R
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.SensorStatus

private class StrapStatus(val title: String, val detail: String, val tone: Tone?)

private fun strapStatus(state: AppState, sensor: SensorStatus): StrapStatus = when (sensor.connection) {
    ConnectionState.CONNECTED -> if (state.receiving) {
        StrapStatus("Strap connected", "Polar H10", Tone.GOOD)
    } else {
        StrapStatus("No signal yet", "Check it is snug and the pads are wet.", Tone.CAUTION)
    }
    ConnectionState.CONNECTING -> StrapStatus("Looking for your strap", "Polar H10", null)
    ConnectionState.CONNECTION_LOST -> StrapStatus("Strap out of reach", "It reconnects when you move closer.", Tone.PROBLEM)
    ConnectionState.NOT_CONNECTED -> if (sensor.problem != null) {
        StrapStatus(sensor.problem.title, "Polar H10", Tone.PROBLEM)
    } else {
        StrapStatus("Strap not connected", "Polar H10", null)
    }
}

@Composable
fun HomeScreen(
    hub: Hub,
    state: AppState,
    sensor: SensorStatus,
    onStrap: () -> Unit,
    onStart: () -> Unit,
    onHistory: () -> Unit,
    onSession: (String) -> Unit,
    onGuide: () -> Unit,
    onAbout: () -> Unit,
) {
    Page {
        StrapCard(strapStatus(state, sensor), sensor, onStrap)
        BigButton("Start recording", icon = R.drawable.ic_play, onClick = onStart)
        val latest = state.sessions.firstOrNull()
        if (latest != null) {
            Section("Latest recording", action = { TextButton(onHistory) { Text("See all") } }) {
                SessionCard(hub, latest) { onSession(latest.id) }
            }
            Group { GroupRow(R.drawable.ic_help, "How to wear the strap", "For a clear signal", onClick = onGuide) }
        } else {
            Section("How it works") {
                Group {
                    GroupRow(R.drawable.ic_strap, "Wear the strap", "Snug, just below your chest")
                    HorizontalDivider()
                    GroupRow(R.drawable.ic_signal, "Check the signal", "Takes about 15 seconds")
                    HorizontalDivider()
                    GroupRow(R.drawable.ic_timer, "Record", "It saves by itself when done")
                }
            }
            TextButton(onGuide, Modifier.align(Alignment.CenterHorizontally)) { Text("How to get a clear signal") }
        }
        TextButton(onAbout, Modifier.align(Alignment.CenterHorizontally)) { Text("Not a medical device. Learn more") }
    }
}

/** Opens the strap's settings when connected, and connects it otherwise. */
@Composable
private fun StrapCard(status: StrapStatus, sensor: SensorStatus, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val connected = sensor.connection == ConnectionState.CONNECTED
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.primaryContainer)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SensorPicture(active = connected)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (status.tone != null) {
                    val icon = if (status.tone == Tone.GOOD) R.drawable.ic_check_circle else R.drawable.ic_warning
                    Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), toneColor(status.tone))
                }
                Text(status.title, style = MaterialTheme.typography.titleMedium)
            }
            Hint(status.detail)
            val battery = sensor.batteryPercent
            if (!connected) {
                Text("Tap to connect", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            } else if (battery != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_battery), contentDescription = "Battery",
                        Modifier.size(20.dp), colors.onSurfaceVariant,
                    )
                    Hint("$battery%")
                }
            }
        }
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = colors.onSurfaceVariant)
    }
}
