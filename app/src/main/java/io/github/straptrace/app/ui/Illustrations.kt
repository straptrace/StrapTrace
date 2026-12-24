package io.github.straptrace.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.straptrace.app.R

private enum class Ink { BODY, CREASE, STRAP, POD, EDGE, LINE }

/** [width] is the stroke width, or 0 for a filled shape. */
private class Shape(val ink: Ink, val width: Float, pathData: String) {
    val path = PathParser().parsePathString(pathData).toPath()
}

private class Art(val width: Float, val height: Float, val shapes: List<Shape>)

private val Torso = Art(320f, 180f, listOf(
    Shape(
        Ink.BODY, 0.0f,
        "M136,-2 V20 C136,35 127,42 110,47 L80,55 C56,62 45,76 42,98 L32,182 H288 L278,98 C275,76 264,62 " +
            "240,55 L210,47 C193,42 184,35 184,20 V-2 Z",
    ),
    Shape(
        Ink.CREASE, 1.8f,
        "M82,182 L86,112 C86,103 84,97 81,92 M238,182 L234,112 C234,103 236,97 239,92 M127,58 C138,65 " +
            "149,66 156,62 M193,58 C182,65 171,66 164,62 M98,104 C112,117 142,117 157,106 M222,104 C208,117 " +
            "178,117 163,106 M160,152 V172",
    ),
    Shape(
        Ink.STRAP, 0.0f,
        "M83,121 C118,131 202,131 237,121 L238,137 C203,147 117,147 82,137 Z",
    ),
    Shape(
        Ink.POD, 0.0f,
        "M146,119.5 H174 a11,11 0 0 1 11,11 V137.5 a11,11 0 0 1 -11,11 H146 a11,11 0 0 1 -11,-11 V130.5 " +
            "a11,11 0 0 1 11,-11 Z",
    ),
    Shape(
        Ink.EDGE, 1.2f,
        "M146.5,122.5 H173.5 a8.5,8.5 0 0 1 8.5,8.5 V137.0 a8.5,8.5 0 0 1 -8.5,8.5 H146.5 a8.5,8.5 0 0 1 " +
            "-8.5,-8.5 V131.0 a8.5,8.5 0 0 1 8.5,-8.5 Z",
    ),
    Shape(
        Ink.LINE, 2.0f,
        "M146,134 H153 L156,128.5 L160.5,140.5 L164,131.5 L166,134 H174",
    ),
))

private val Pod = Art(120f, 88f, listOf(
    Shape(
        Ink.STRAP, 0.0f,
        "M2,30 C18,26 26,26 40,27 V61 C26,62 18,62 2,58 Z M118,30 C102,26 94,26 80,27 V61 C94,62 102,62 " +
            "118,58 Z",
    ),
    Shape(
        Ink.EDGE, 1.6f,
        "M9,35 V53 M15,34 V54 M111,35 V53 M105,34 V54",
    ),
    Shape(
        Ink.POD, 0.0f,
        "M43,16 H77 a18,18 0 0 1 18,18 V54 a18,18 0 0 1 -18,18 H43 a18,18 0 0 1 -18,-18 V34 a18,18 0 0 1 " +
            "18,-18 Z",
    ),
    Shape(
        Ink.EDGE, 1.4f,
        "M43.5,20.5 H76.5 a14,14 0 0 1 14,14 V53.5 a14,14 0 0 1 -14,14 H43.5 a14,14 0 0 1 -14,-14 V34.5 " +
            "a14,14 0 0 1 14,-14 Z",
    ),
    Shape(
        Ink.LINE, 2.6f,
        "M40,45 H50 L54.5,35 L62,56 L67.5,41 L70.5,45 H80",
    ),
))

/** Drawn rather than bundled as images, so both follow the theme. The sensor carries no maker's logo. */
@Composable
private fun Drawing(art: Art, modifier: Modifier) {
    val colors = LocalSignalColors.current.art
    fun color(ink: Ink): Color = when (ink) {
        Ink.BODY -> colors.body
        Ink.CREASE -> colors.crease
        Ink.STRAP -> colors.strap
        Ink.POD -> colors.pod
        Ink.EDGE -> colors.edge
        Ink.LINE -> colors.line
    }
    Canvas(modifier.aspectRatio(art.width / art.height).clearAndSetSemantics {}) {
        scale(size.width / art.width, pivot = Offset.Zero) {
            for (shape in art.shapes) {
                val style = if (shape.width == 0f) {
                    Fill
                } else {
                    Stroke(shape.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                }
                drawPath(shape.path, color(shape.ink), style = style)
            }
        }
    }
}

@Composable
private fun Stage(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(178.dp).clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Where the strap goes. The steps next to it say the same in words. */
@Composable
fun WearIllustration() = Stage { Drawing(Torso, Modifier.fillMaxHeight()) }

@Composable
fun SensorPicture(active: Boolean, width: Dp = 90.dp) =
    Drawing(Pod, Modifier.width(width).alpha(if (active) 1f else 0.45f))

enum class Search { IDLE, SEARCHING, FOUND, FAILED }

@Composable
fun SensorIllustration(search: Search) = Stage {
    val color = MaterialTheme.colorScheme.primary
    if (search == Search.SEARCHING) {
        val phase = rememberInfiniteTransition(label = "search").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 2_400, easing = LinearEasing)),
            label = "rings",
        )
        Canvas(Modifier.fillMaxSize()) {
            repeat(3) {
                val progress = (phase.value + it / 3f) % 1f
                val radius = (60 + 90 * progress).dp.toPx()
                drawCircle(color, radius, alpha = (1 - progress) * 0.7f, style = Stroke(2.dp.toPx()))
            }
        }
    } else if (search == Search.FOUND) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(color, 82.dp.toPx(), alpha = 0.5f, style = Stroke(2.dp.toPx()))
            drawCircle(color, 108.dp.toPx(), alpha = 0.25f, style = Stroke(2.dp.toPx()))
        }
    }
    SensorPicture(active = search != Search.FAILED, width = 136.dp)
}

@Composable
fun Logo(size: Dp) {
    Box(contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_heart), null, Modifier.size(size), MaterialTheme.colorScheme.primary)
        Icon(painterResource(R.drawable.ic_pulse), null, Modifier.size(size), MaterialTheme.colorScheme.onPrimary)
    }
}
