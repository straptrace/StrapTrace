package io.github.straptrace.app.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.straptrace.app.R
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.SensorStatus
import kotlinx.coroutines.delay

private val REQUIRED = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

// Notifications are optional: refusing them only hides the recording notice in the shade.
private val REQUESTED = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    REQUIRED + Manifest.permission.POST_NOTIFICATIONS
} else {
    REQUIRED
}

private fun mayUseBluetooth(context: Context): Boolean =
    REQUIRED.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** [connect] asks for whatever is still missing, permission or Bluetooth itself, before it connects. */
class SensorAccess(val granted: Boolean, val denied: Boolean, val connect: () -> Unit)

@Composable
fun rememberSensorAccess(onConnect: () -> Unit): SensorAccess {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(mayUseBluetooth(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    // The user may come back from system settings having changed it there.
    LifecycleResumeEffect(Unit) {
        granted = mayUseBluetooth(context)
        if (granted) denied = false
        onPauseOrDispose {}
    }
    // If Bluetooth stays off, connecting reports that as the problem.
    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onConnect() }
    fun connect() {
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        if (adapter?.isEnabled == false) {
            enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        } else {
            onConnect()
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = mayUseBluetooth(context)
        denied = !granted
        if (granted) connect()
    }
    return SensorAccess(granted, denied) { if (granted) connect() else permissions.launch(REQUESTED) }
}

/** What to check when wearing the strap. Shown before the first connection and in the guide. */
val WEARING = listOf(
    "Wet the two pads on the back of the strap.",
    "Wear it just below your chest, against your skin.",
    "Keep it snug, but not too tight.",
    "Centre the sensor on your chest.",
)

private class ConnectPage(
    val title: String,
    val detail: String?,
    val search: Search,
    val stepsTitle: String? = null,
    val steps: List<String> = emptyList(),
    val ticked: Boolean = false,
)

private fun connectPage(sensor: SensorStatus, access: SensorAccess, started: Boolean): ConnectPage {
    val problem = sensor.problem
    return when {
        access.denied -> ConnectPage(
            "StrapTrace needs your permission", "Without it, your phone won't let StrapTrace look for the strap.",
            Search.FAILED, steps = listOf("Open settings.", "Tap Permissions.", "Allow Nearby devices, then come back."),
        )
        !access.granted -> ConnectPage(
            "Allow StrapTrace to find it",
            "Your phone will ask about nearby devices. This is used only for your strap, never for your location.",
            Search.IDLE,
        )
        sensor.connection == ConnectionState.CONNECTED ->
            ConnectPage("Strap connected", sensor.deviceName, Search.FOUND)
        sensor.connection == ConnectionState.CONNECTION_LOST -> ConnectPage(
            "Strap out of reach", "It reconnects by itself when it is close enough.", Search.FAILED,
            steps = listOf("Check that you are still wearing the strap.", "Hold your phone close to your chest."),
        )
        problem != null -> ConnectPage(
            problem.title, "Check these, then try again.".takeIf { problem.steps.size > 1 }, Search.FAILED,
            steps = problem.steps,
        )
        sensor.connection == ConnectionState.CONNECTING && sensor.deviceName != null ->
            ConnectPage("Found your strap", "Connecting to ${sensor.deviceName}", Search.SEARCHING)
        sensor.connection == ConnectionState.NOT_CONNECTED && started ->
            ConnectPage("Ready to look for your strap", "Tap Find my strap to start.", Search.IDLE)
        else -> ConnectPage(
            "Looking for your strap", "This can take a few seconds.", Search.SEARCHING,
            stepsTitle = "While you wait, check that",
            steps = listOf(
                "The strap is on. It only switches on against your skin.",
                "The pads on the back are wet.",
                "Your phone is close to you.",
            ),
            ticked = true,
        )
    }
}

/**
 * Three steps: wear it, connect, ready. The first is skipped for people who have [connectedBefore].
 * Finds the strap, or says in plain words what to check, and moves on by itself once connected.
 */
@Composable
fun ConnectScreen(
    sensor: SensorStatus,
    connectedBefore: Boolean,
    onConnect: () -> Unit,
    onConnected: () -> Unit,
    onGuide: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val access = rememberSensorAccess(onConnect)
    var worn by rememberSaveable { mutableStateOf(connectedBefore) }
    var started by rememberSaveable { mutableStateOf(false) }
    val connection = sensor.connection

    LaunchedEffect(access.granted, worn) {
        if (worn && access.granted && !started && connection == ConnectionState.NOT_CONNECTED) {
            started = true
            access.connect()
        }
    }
    LaunchedEffect(connection) {
        if (connection == ConnectionState.CONNECTED) {
            // Long enough to see that it worked.
            delay(700)
            onConnected()
        }
    }

    if (!worn && connection == ConnectionState.NOT_CONNECTED) {
        ActionPage(
            actions = {
                BigButton("Next") { worn = true }
                TextButton(onGuide) { Text("Need help?") }
            },
        ) {
            Stepper(1)
            WearIllustration()
            Text("Position the strap", style = MaterialTheme.typography.titleLarge)
            Steps(WEARING, ticked = true)
        }
        return
    }

    val page = connectPage(sensor, access, started)
    ActionPage(
        actions = {
            when {
                access.denied -> {
                    BigButton("Open settings") {
                        // Search as soon as the user comes back with the permission allowed.
                        started = false
                        val details = Uri.fromParts("package", context.packageName, null)
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, details))
                    }
                    TextButton(access.connect) { Text("Ask me again") }
                }
                !access.granted -> BigButton("Continue") {
                    started = true
                    access.connect()
                }
                connection == ConnectionState.CONNECTION_LOST -> BigButton("Search again", onClick = access.connect)
                connection == ConnectionState.NOT_CONNECTED -> BigButton(
                    if (sensor.problem == null) "Find my strap" else "Try again", onClick = access.connect,
                )
                connection == ConnectionState.CONNECTING -> TextButton(onCancel) { Text("Cancel") }
                else -> Unit
            }
        },
    ) {
        Stepper(if (connection == ConnectionState.CONNECTED) 3 else 2)
        SensorIllustration(page.search)
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                page.title,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (page.detail != null) {
                Text(page.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        if (page.stepsTitle != null) {
            Section(page.stepsTitle) { TextGroup { Steps(page.steps, page.ticked) } }
        } else if (page.steps.isNotEmpty()) {
            TextGroup { Steps(page.steps, page.ticked) }
        }
    }
}

private val STAGES = listOf("Wear", "Connect", "Ready")

@Composable
private fun Stepper(current: Int) {
    val colors = MaterialTheme.colorScheme
    val description = "Step $current of ${STAGES.size}: ${STAGES[current - 1]}"
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        STAGES.forEachIndexed { index, stage ->
            val reached = index < current
            val done = index < current - 1 || current == STAGES.size
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepLine(visible = index > 0, reached = reached, Modifier.weight(1f))
                    Box(
                        Modifier.size(30.dp)
                            .background(if (reached) colors.primary else colors.surface, CircleShape)
                            .border(2.dp, if (reached) colors.primary else colors.outlineVariant, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), colors.onPrimary)
                        } else {
                            Text(
                                "${index + 1}", style = MaterialTheme.typography.labelLarge,
                                color = if (reached) colors.onPrimary else colors.onSurfaceVariant,
                            )
                        }
                    }
                    StepLine(visible = index < STAGES.lastIndex, reached = index + 1 < current, Modifier.weight(1f))
                }
                Text(
                    stage, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    color = if (reached) colors.onSurface else colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StepLine(visible: Boolean, reached: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val color = if (!visible) Color.Transparent else if (reached) colors.primary else colors.outlineVariant
    Box(modifier.padding(horizontal = 4.dp).height(2.dp).background(color))
}
