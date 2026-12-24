package io.github.straptrace.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.AppState
import io.github.straptrace.app.R
import io.github.straptrace.app.core.Quality
import io.github.straptrace.app.core.RecordingLength
import io.github.straptrace.app.core.SensorStatus
import kotlinx.coroutines.delay

val PAGE_WIDTH = 600.dp

/** A scrolling page whose content stays a readable width on tablets. */
@Composable
fun Page(modifier: Modifier = Modifier.fillMaxSize(), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/** A page with its actions pinned below the scrolling content, so they stay reachable at any text size. */
@Composable
fun ActionPage(actions: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Page(Modifier.weight(1f).fillMaxWidth(), content)
        Column(
            Modifier.widthIn(max = PAGE_WIDTH).fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = actions,
        )
    }
}

/** A titled part of a page, with room for a small action beside the title. */
@Composable
fun Section(title: String, action: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            action()
        }
        content()
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
    )
}

/** A bordered surface for things that belong together. Rows inside are split with [HorizontalDivider]. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(content = content) }
}

/** A [Group] holding text rather than rows. */
@Composable
fun TextGroup(content: @Composable ColumnScope.() -> Unit) {
    Group {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

@Composable
fun IconBadge(icon: Int, danger: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val signal = LocalSignalColors.current
    Box(
        Modifier.size(40.dp)
            .background(if (danger) signal.problemContainer else colors.primaryContainer, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (danger) signal.problem else colors.primary)
    }
}

/** A row inside a [Group]. [trailing] defaults to an arrow when the row can be tapped. */
@Composable
fun GroupRow(
    icon: Int,
    title: String,
    detail: String? = null,
    danger: Boolean = false,
    trailing: Int? = R.drawable.ic_next,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val tap = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Row(
        Modifier.fillMaxWidth().then(tap).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, danger)
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.titleMedium,
                color = if (danger) LocalSignalColors.current.problem else colors.onSurface,
            )
            if (detail != null) Hint(detail)
        }
        if (onClick != null && trailing != null) {
            Icon(painterResource(trailing), contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

/** A row that shows or hides what follows it. */
@Composable
fun ExpandRow(icon: Int, title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle)
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Icon(
            painterResource(R.drawable.ic_next), contentDescription = null,
            Modifier.rotate(if (open) -90f else 90f), MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun BigButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    /** A quieter second button, for when another one matters more. */
    soft: Boolean = false,
    icon: Int? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger) StopRed else if (soft) colors.primaryContainer else colors.primary,
            contentColor = if (danger) Color.White else if (soft) colors.primary else colors.onPrimary,
            disabledContainerColor = colors.surfaceContainerHighest,
            disabledContentColor = colors.onSurfaceVariant,
        ),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, Modifier.padding(end = 10.dp).size(22.dp))
        }
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

/** Numbered when the order matters, ticked when it does not. */
@Composable
fun Steps(steps: List<String>, ticked: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(28.dp).background(colors.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (ticked) {
                        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(17.dp), colors.primary)
                    } else {
                        Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    }
                }
                Text(step, Modifier.weight(1f).padding(top = 2.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** A few short choices side by side, or two per row when large text needs the space. */
@Composable
fun <T> Choices(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val perRow = if (LocalDensity.current.fontScale > 1.25f) 2 else options.size
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in options.chunked(perRow)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in row) {
                    val chosen = option == selected
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                            .background(if (chosen) colors.primary else colors.surfaceContainerLowest)
                            .border(
                                1.dp, if (chosen) colors.primary else colors.outlineVariant, MaterialTheme.shapes.small,
                            )
                            .selectable(chosen, role = Role.RadioButton) { onSelect(option) }
                            .padding(horizontal = 2.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                            color = if (chosen) colors.onPrimary else colors.onSurface,
                        )
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun LengthChoices(selected: RecordingLength, onSelect: (RecordingLength) -> Unit) =
    Choices(RecordingLength.entries, selected, { it.label }, onSelect)

enum class Tone { GOOD, CAUTION, PROBLEM, NEUTRAL }

@Composable
fun toneColor(tone: Tone): Color = when (tone) {
    Tone.GOOD -> LocalSignalColors.current.good
    Tone.CAUTION -> LocalSignalColors.current.caution
    Tone.PROBLEM -> LocalSignalColors.current.problem
    Tone.NEUTRAL -> MaterialTheme.colorScheme.primary
}

@Composable
private fun toneContainer(tone: Tone): Color = when (tone) {
    Tone.GOOD -> LocalSignalColors.current.goodContainer
    Tone.CAUTION -> LocalSignalColors.current.cautionContainer
    Tone.PROBLEM -> LocalSignalColors.current.problemContainer
    Tone.NEUTRAL -> MaterialTheme.colorScheme.primaryContainer
}

private fun toneIcon(tone: Tone): Int = when (tone) {
    Tone.GOOD -> R.drawable.ic_check_circle
    Tone.CAUTION, Tone.PROBLEM -> R.drawable.ic_warning
    Tone.NEUTRAL -> R.drawable.ic_signal
}

fun toneOf(quality: Quality): Tone = when (quality) {
    Quality.GOOD, Quality.FAIR -> Tone.GOOD
    Quality.INCOMPLETE -> Tone.CAUTION
    Quality.POOR, Quality.NO_SIGNAL -> Tone.PROBLEM
}

/** A short status in a list, with a shape as well as a colour so it never depends on colour vision. */
@Composable
fun StatusLabel(text: String, tone: Tone) {
    val color = toneColor(tone)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(toneIcon(tone)), contentDescription = null, Modifier.size(20.dp), color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/**
 * The one thing to know right now. [announce] reads the title aloud when it changes; [detail] is left out of that,
 * because a countdown would talk over everything else.
 */
@Composable
fun Banner(
    title: String,
    tone: Tone,
    detail: String? = null,
    icon: Int = toneIcon(tone),
    announce: Boolean = false,
    hero: Boolean = false,
    extra: @Composable () -> Unit = {},
) {
    val color = toneColor(tone)
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(toneContainer(tone))
            .padding(horizontal = 16.dp, vertical = if (hero) 18.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (hero) Alignment.CenterVertically else Alignment.Top,
        ) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(if (hero) 44.dp else 26.dp), color)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                    style = if (hero) type.titleLarge else type.titleMedium,
                    color = if (hero) MaterialTheme.colorScheme.onSurface else color,
                )
                if (detail != null) Text(detail, style = type.bodyMedium)
            }
            if (tone == Tone.GOOD && !hero) {
                Icon(painterResource(R.drawable.ic_signal), contentDescription = null, tint = color)
            }
        }
        extra()
    }
}

/** Two key values side by side. */
@Composable
fun Facts(duration: String, label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Fact(R.drawable.ic_timer, "Duration", duration, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        VerticalDivider(Modifier.padding(horizontal = 16.dp))
        Fact(R.drawable.ic_signal, label, value, valueColor, Modifier.weight(1f))
    }
}

@Composable
private fun Fact(icon: Int, label: String, value: String, color: Color, modifier: Modifier) {
    Row(
        modifier.padding(vertical = 4.dp).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
        Column {
            Hint(label)
            Text(value, style = MaterialTheme.typography.titleMedium, color = color)
        }
    }
}

/** A name and its value, or "Not available" when the sensor or recording does not provide one. */
@Composable
fun DetailRow(name: String, value: String?) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Hint(name, Modifier.weight(1f))
        Text(
            value ?: "Not available",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (value == null) FontWeight.Normal else FontWeight.SemiBold,
        )
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

/** The strap's heart rate, or null whenever the signal is too unreliable to show one. */
fun reliableHeartRate(state: AppState, sensor: SensorStatus): Int? = sensor.heartRate.takeIf {
    state.receiving && sensor.skinContact != false &&
        (state.liveQuality == Quality.GOOD || state.liveQuality == Quality.FAIR)
}

/** Follows [value] only once it has held for a moment, so a status does not flicker. */
@Composable
fun <T> settled(value: T, holdMs: Long = 1_500): T {
    var shown by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (shown != value) {
            delay(holdMs)
            shown = value
        }
    }
    return shown
}

@Composable
fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}
