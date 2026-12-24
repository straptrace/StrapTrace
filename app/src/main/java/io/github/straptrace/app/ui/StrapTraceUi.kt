package io.github.straptrace.app.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.straptrace.app.Hub
import io.github.straptrace.app.R
import io.github.straptrace.app.core.ConnectionState
import io.github.straptrace.app.core.SessionData

private enum class Screen(val title: String) {
    HOME("StrapTrace"),
    HISTORY("History"),
    SETTINGS("Settings"),
    CONNECT("Connect your strap"),
    PREPARE("Signal check"),
    RECORD("Recording"),
    COMPLETE("Recording saved"),
    SUMMARY("Recording"),
    ADVANCED("Advanced details"),
    SHARE("Share with AI"),
    GUIDE("How to record"),
    ABOUT("About StrapTrace"),
    LICENCE("Licence"),
}

private class Tab(val screen: Screen, val label: String, val icon: Int)

private val TABS = listOf(
    Tab(Screen.HOME, "Home", R.drawable.ic_home),
    Tab(Screen.HISTORY, "History", R.drawable.ic_history),
    Tab(Screen.SETTINGS, "Settings", R.drawable.ic_settings),
)

private val NEEDS_SESSION = setOf(Screen.COMPLETE, Screen.SUMMARY, Screen.ADVANCED, Screen.SHARE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrapTraceUi(hub: Hub) {
    val state by hub.state.collectAsStateWithLifecycle()
    val sensor by hub.source.status.collectAsStateWithLifecycle()
    val settings by hub.preferences.settings.collectAsStateWithLifecycle()
    var stack by rememberSaveable { mutableStateOf(listOf(Screen.HOME)) }
    var sessionId by rememberSaveable { mutableStateOf("") }
    /** Whether connecting leads on to a recording or back to where it was opened. */
    var recordNext by rememberSaveable { mutableStateOf(false) }
    var shareStartNs by rememberSaveable { mutableStateOf<Long?>(null) }
    var licence by rememberSaveable { mutableStateOf(Licence.APACHE) }
    val snackbar = remember { SnackbarHostState() }
    val view = LocalView.current
    // Only for screens people return to. Others, such as Connect, must start fresh every time.
    val kept = rememberSaveableStateHolder()

    val session = state.sessions.find { it.id == sessionId }
    val top = stack.last()
    // A recording in progress is always the screen shown, however the app was reopened.
    val screen = when {
        state.recording -> Screen.RECORD
        session == null && top in NEEDS_SESSION -> Screen.HOME
        else -> top
    }
    val needsData = session != null && screen in NEEDS_SESSION
    val loaded by produceState<SessionData?>(null, sessionId, needsData) {
        value = null
        if (needsData) value = hub.load(sessionId)
    }
    val data = loaded?.takeIf { it.meta.id == sessionId }

    LaunchedEffect(state.finishedId) {
        state.finishedId?.let {
            sessionId = it
            stack = listOf(Screen.HOME, Screen.COMPLETE)
            hub.consumeFinished()
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            hub.consumeMessage()
        }
    }
    // Started here rather than on the screen, so the screen cannot restart it while animating away.
    LaunchedEffect(screen, state.receiving) {
        if (screen != Screen.PREPARE || state.checkProgress != null) return@LaunchedEffect
        if (!state.receiving) hub.cancelCheck() else if (state.checkResult == null) hub.startCheck()
    }
    KeepScreenOn(screen == Screen.PREPARE || screen == Screen.RECORD)

    fun open(next: Screen) {
        stack = stack + next
    }

    fun back() {
        if (screen == Screen.PREPARE) hub.cancelCheck()
        if (screen == Screen.CONNECT && sensor.connection == ConnectionState.CONNECTING) hub.disconnect()
        stack = if (stack.size > 1 && screen == top) stack.dropLast(1) else listOf(Screen.HOME)
    }

    fun connect(thenRecord: Boolean) {
        hub.cancelCheck()
        recordNext = thenRecord
        val from = if (thenRecord || screen != Screen.SETTINGS) Screen.HOME else Screen.SETTINGS
        val connected = sensor.connection == ConnectionState.CONNECTED
        stack = listOf(from) + if (connected && thenRecord) Screen.PREPARE else Screen.CONNECT
    }

    fun openSession(id: String) {
        sessionId = id
        stack = if (settings.advanced) stack + Screen.SUMMARY + Screen.ADVANCED else stack + Screen.SUMMARY
    }

    fun share(startNs: Long?) {
        shareStartNs = startNs
        open(Screen.SHARE)
    }

    StrapTraceTheme(settings.theme) {
        val isTab = TABS.any { it.screen == screen }
        BackHandler(enabled = !state.recording && screen != Screen.HOME) { back() }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (screen == Screen.HOME) Logo(34.dp)
                            Text(
                                screen.title, style = MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        if (screen == Screen.COMPLETE) {
                            IconButton({ stack = listOf(Screen.HOME) }) {
                                Icon(painterResource(R.drawable.ic_home), contentDescription = "Go to Home")
                            }
                        } else if (!isTab && screen != Screen.RECORD) {
                            IconButton({ back() }) {
                                Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
                            }
                        }
                    },
                )
            },
            bottomBar = {
                if (isTab) {
                    val colors = MaterialTheme.colorScheme
                    NavigationBar(containerColor = colors.surfaceContainerLowest) {
                        for (tab in TABS) {
                            NavigationBarItem(
                                selected = tab.screen == screen,
                                onClick = { stack = listOf(tab.screen) },
                                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colors.primary,
                                    selectedTextColor = colors.primary,
                                    indicatorColor = colors.primaryContainer,
                                ),
                            )
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(),
                transitionSpec = { fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(90)) },
                label = "screen",
            ) { shown ->
                when (shown) {
                    Screen.HOME -> HomeScreen(
                        hub = hub,
                        state = state,
                        sensor = sensor,
                        onStrap = {
                            if (sensor.connection == ConnectionState.CONNECTED) {
                                stack = listOf(Screen.SETTINGS)
                            } else {
                                connect(thenRecord = false)
                            }
                        },
                        onStart = { connect(thenRecord = true) },
                        onHistory = { stack = listOf(Screen.HISTORY) },
                        onSession = ::openSession,
                        onGuide = { open(Screen.GUIDE) },
                        onAbout = { open(Screen.ABOUT) },
                    )
                    Screen.HISTORY -> kept.SaveableStateProvider("history") {
                        HistoryScreen(hub, state.sessions, ::openSession) { connect(thenRecord = true) }
                    }
                    Screen.SETTINGS -> SettingsScreen(
                        hub = hub,
                        settings = settings,
                        sensor = sensor,
                        recordings = state.sessions.size,
                        onConnect = { connect(thenRecord = false) },
                        onGuide = { open(Screen.GUIDE) },
                        onAbout = { open(Screen.ABOUT) },
                    )
                    Screen.CONNECT -> ConnectScreen(
                        sensor = sensor,
                        connectedBefore = settings.hasConnected,
                        onConnect = hub::connect,
                        onGuide = { open(Screen.GUIDE) },
                        onConnected = {
                            // Ignored if the user has already left.
                            if (stack.last() == Screen.CONNECT) {
                                hub.preferences.save(settings.copy(hasConnected = true))
                                stack = if (recordNext) listOf(Screen.HOME, Screen.PREPARE) else stack.dropLast(1)
                            }
                        },
                        onCancel = { back() },
                    )
                    Screen.PREPARE -> PrepareScreen(
                        state = state,
                        sensor = sensor,
                        length = settings.length,
                        onLength = { hub.preferences.save(settings.copy(length = it)) },
                        onCheck = hub::startCheck,
                        onConnect = { connect(thenRecord = true) },
                        onStart = {
                            stack = listOf(Screen.HOME)
                            hub.startRecording(settings.length)
                            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                        },
                    )
                    Screen.RECORD -> RecordScreen(state, sensor, settings.advanced, hub::connect, hub::stopRecording)
                    Screen.COMPLETE -> if (session != null) {
                        CompleteScreen(
                            meta = session,
                            data = data,
                            onView = {
                                stack = listOf(Screen.HOME)
                                openSession(session.id)
                            },
                            onAdvanced = { stack = listOf(Screen.HOME, Screen.SUMMARY, Screen.ADVANCED) },
                            onShare = { share(null) },
                            onAgain = { connect(thenRecord = true) },
                        )
                    }
                    Screen.SUMMARY -> if (session != null) {
                        SummaryScreen(
                            hub = hub,
                            meta = session,
                            data = data,
                            onShare = { share(null) },
                            onAdvanced = { open(Screen.ADVANCED) },
                            onDeleted = { back() },
                        )
                    }
                    Screen.ADVANCED -> if (session != null) {
                        kept.SaveableStateProvider("advanced-${session.id}") {
                            AdvancedScreen(hub, session, data, ::share)
                        }
                    }
                    Screen.SHARE -> if (session != null) ShareScreen(hub, session, data, shareStartNs)
                    Screen.GUIDE -> GuideScreen()
                    Screen.ABOUT -> AboutScreen {
                        licence = it
                        open(Screen.LICENCE)
                    }
                    Screen.LICENCE -> LicenceScreen(licence)
                }
            }
        }
    }
}
