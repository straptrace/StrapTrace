package io.github.straptrace.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.R
import io.github.straptrace.app.core.DISCLAIMER
import io.github.straptrace.app.core.Quality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SOURCE_URL = "https://github.com/straptrace/StrapTrace"

/** Licence texts bundled with the app, so they can be read offline. */
enum class Licence(val title: String, val covers: String, val file: String) {
    APACHE(
        "Apache License 2.0",
        "StrapTrace itself, plus Kotlin, AndroidX, Jetpack Compose, RxJava, OkHttp, Okio, Retrofit, Gson, " +
            "FlatBuffers and Apache Commons IO.",
        "apache-2.0.txt",
    ),
    POLAR("Polar SDK License", "Polar BLE SDK, © Polar Electro Oy. Not an open-source licence.", "polar-sdk.txt"),
    PROTOBUF("BSD 3-Clause License", "Protocol Buffers, © Google Inc.", "protobuf.txt"),
}

@Composable
fun GuideScreen() {
    Page {
        WearIllustration()
        Section("Before you record") {
            TextGroup { Steps(WEARING + "Close other fitness apps. One may be using the strap.", ticked = true) }
        }
        Section("While recording") {
            TextGroup {
                Steps(
                    listOf(
                        "Stay still and breathe normally.",
                        "Keep your phone near you. If the connection drops, that part is marked as missing.",
                        "You can lock the screen. Recording carries on.",
                    ),
                    ticked = true,
                )
            }
        }
        Section("What the labels mean") {
            TextGroup {
                Hint("They describe how clear the recording is, not your health.")
                LabelMeaning(Quality.GOOD, "Clear and steady.")
                LabelMeaning(Quality.FAIR, "Usable, with some noise.")
                LabelMeaning(Quality.POOR, "Too noisy. Check the strap.")
                LabelMeaning(Quality.INCOMPLETE, "Part of it is missing.")
            }
        }
        Banner(
            "When you finish", Tone.NEUTRAL,
            "Disconnect in Settings before taking the strap off. This saves its battery.",
            icon = R.drawable.ic_battery,
        )
    }
}

@Composable
private fun LabelMeaning(quality: Quality, meaning: String) {
    Column {
        StatusLabel(quality.label, toneOf(quality))
        Text(meaning)
    }
}

@Composable
fun AboutScreen(onLicence: (Licence) -> Unit) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    Page {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(48.dp)
            Column {
                Text("StrapTrace", style = MaterialTheme.typography.headlineSmall)
                Hint("Version $version")
            }
        }
        Text("A free, open-source app for recording and keeping ECG traces from a Polar H10 chest strap.")
        Banner("Not a medical device", Tone.CAUTION, DISCLAIMER, icon = R.drawable.ic_info)
        Section("Your privacy") {
            TextGroup {
                Text(
                    "Recordings stay on this phone. StrapTrace has no account, no ads and no tracking, " +
                        "and it has no internet access."
                )
                Text(
                    "A recording leaves the app only when you save a copy or share it. " +
                        "Deleting it, or uninstalling the app, removes it from the phone."
                )
            }
        }
        Section("Open source") {
            Group {
                // The browser opens the link; this fails only when none is installed.
                GroupRow(R.drawable.ic_file, "Source code", "Apache License 2.0. Comes without any warranty") {
                    runCatching { links.openUri(SOURCE_URL) }
                }
            }
        }
        Section("Licences") {
            Group {
                Licence.entries.forEachIndexed { index, licence ->
                    if (index > 0) HorizontalDivider()
                    GroupRow(R.drawable.ic_file, licence.title, licence.covers) { onLicence(licence) }
                }
            }
        }
        Hint(
            "Polar and H10 are names used by Polar Electro Oy. StrapTrace is independent and is not " +
                "affiliated with or endorsed by Polar."
        )
    }
}

@Composable
fun LicenceScreen(licence: Licence) {
    val assets = LocalContext.current.assets
    val text by produceState("", licence) {
        value = withContext(Dispatchers.IO) {
            assets.open("licenses/${licence.file}").bufferedReader().use { it.readText() }
        }
    }
    Page {
        Text(licence.title, style = MaterialTheme.typography.titleLarge)
        Hint(licence.covers)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
