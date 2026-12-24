package io.github.straptrace.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.ThemeChoice

// Wallpaper-based colour is deliberately not used: signal colours must mean the same thing on every phone.
private val LightColors = lightColorScheme(
    primary = Color(0xFF03604F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F3EC),
    onPrimaryContainer = Color(0xFF03604F),
    secondary = Color(0xFF3F5D53),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6F3EC),
    onSecondaryContainer = Color(0xFF03604F),
    background = Color(0xFFFBFDFC),
    onBackground = Color(0xFF15241F),
    surface = Color(0xFFFBFDFC),
    onSurface = Color(0xFF15241F),
    surfaceVariant = Color(0xFFE9EFEC),
    onSurfaceVariant = Color(0xFF52635C),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF4F8F6),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE9EFEC),
    outline = Color(0xFF74867E),
    outlineVariant = Color(0xFFDCE6E1),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6FD8B5),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF16302A),
    onPrimaryContainer = Color(0xFF6FD8B5),
    secondary = Color(0xFFB2CCC1),
    onSecondary = Color(0xFF1E352D),
    secondaryContainer = Color(0xFF16302A),
    onSecondaryContainer = Color(0xFF6FD8B5),
    background = Color(0xFF0D1512),
    onBackground = Color(0xFFDFE8E4),
    surface = Color(0xFF0D1512),
    onSurface = Color(0xFFDFE8E4),
    surfaceVariant = Color(0xFF22302B),
    onSurfaceVariant = Color(0xFFA5B7AF),
    surfaceContainerLowest = Color(0xFF141F1B),
    surfaceContainerLow = Color(0xFF141F1B),
    surfaceContainer = Color(0xFF182420),
    surfaceContainerHigh = Color(0xFF1B2823),
    surfaceContainerHighest = Color(0xFF22302B),
    outline = Color(0xFF7F938A),
    outlineVariant = Color(0xFF2A3A34),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Immutable
class ArtColors(
    val body: Color,
    val crease: Color,
    val strap: Color,
    val pod: Color,
    val edge: Color,
    val line: Color,
)

/** Colours with a fixed meaning about the signal. Always shown together with words or an icon. */
@Immutable
class SignalColors(
    val trace: Color,
    val gridMinor: Color,
    val gridMajor: Color,
    val missing: Color,
    val good: Color,
    val goodContainer: Color,
    val caution: Color,
    val cautionContainer: Color,
    val problem: Color,
    val problemContainer: Color,
    val art: ArtColors,
)

/** The Stop button, the same red in both themes so it is always recognised. White text on it. */
val StopRed = Color(0xFFC62828)

private val LightSignal = SignalColors(
    trace = Color(0xFF0A5C4B),
    gridMinor = Color(0xFFF0F5F3),
    gridMajor = Color(0xFFDDE9E3),
    missing = Color(0x2EB26A00),
    good = Color(0xFF1A7431),
    goodContainer = Color(0xFFE8F6E6),
    caution = Color(0xFF7A5200),
    cautionContainer = Color(0xFFFFF3DC),
    problem = Color(0xFFB3261E),
    problemContainer = Color(0xFFFDECEA),
    art = ArtColors(
        body = Color(0xFFC7E2D4),
        crease = Color(0xFF8FBDA7),
        strap = Color(0xFF2C3A36),
        pod = Color(0xFF17211E),
        edge = Color(0xFF4A5B55),
        line = Color(0xFF8FE3C3),
    ),
)

private val DarkSignal = SignalColors(
    trace = Color(0xFF7FE3C0),
    gridMinor = Color(0xFF1A2622),
    gridMajor = Color(0xFF26352F),
    missing = Color(0x38F0BF6A),
    good = Color(0xFF84D995),
    goodContainer = Color(0xFF17321F),
    caution = Color(0xFFF0BF6A),
    cautionContainer = Color(0xFF35290F),
    problem = Color(0xFFFFB4AB),
    problemContainer = Color(0xFF3B1A17),
    art = ArtColors(
        body = Color(0xFF29463B),
        crease = Color(0xFF456B5B),
        strap = Color(0xFF0A100E),
        pod = Color(0xFF050908),
        edge = Color(0xFF50655D),
        line = Color(0xFF6FD8B5),
    ),
)

val LocalSignalColors = staticCompositionLocalOf { LightSignal }

private val Rounded = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
)

private val Type = Typography().let {
    it.copy(
        // Equal-width digits stop the timer from shifting as it counts.
        displayLarge = it.displayLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        headlineMedium = it.headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = it.headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = it.titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = it.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun StrapTraceTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = when (choice) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(activity, dark) {
        // Status bar icons follow the app's theme, which may differ from the phone's.
        val clear = Color.Transparent.toArgb()
        val bars = SystemBarStyle.auto(clear, clear) { dark }
        activity?.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        onDispose {}
    }
    CompositionLocalProvider(LocalSignalColors provides if (dark) DarkSignal else LightSignal) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            shapes = Rounded,
            typography = Type,
            content = content,
        )
    }
}
