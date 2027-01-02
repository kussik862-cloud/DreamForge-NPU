package io.github.xororz.localdream.ui.theme

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.sin
import kotlin.random.Random

/** The three visual effects, switchable on their own. */
object DfEffects {
    var glass by mutableStateOf(true)
    var snow by mutableStateOf(true)
    var caps by mutableStateOf(true)

    private fun prefs(context: Context) = context.getSharedPreferences("effects", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        glass = p.getBoolean("glass", true)
        snow = p.getBoolean("snow", true)
        caps = p.getBoolean("caps", true)
    }

    fun save(context: Context) {
        prefs(context).edit().putBoolean("glass", glass).putBoolean("snow", snow).putBoolean("caps", caps).apply()
    }
}

/** Calm near-black palette. Opaque, so screens and menus never show through each other. */
internal fun ColorScheme.glass(): ColorScheme {
    val base = lerp(Color(0xFF0C0B14), primary, 0.035f)
    fun pane(white: Float) = lerp(base, Color.White, white)
    return copy(
        background = base,
        surface = base,
        surfaceContainerLowest = pane(0.03f),
        surfaceContainerLow = pane(0.05f),
        surfaceContainer = pane(0.075f),
        surfaceContainerHigh = pane(0.1f),
        surfaceContainerHighest = pane(0.14f),
        outline = pane(0.3f),
        outlineVariant = pane(0.15f),
    )
}

/** Light rim of a glass panel: bright on top, fading down, with a faint return at the bottom. */
fun Modifier.frost(shape: Shape): Modifier = composed {
    if (!DfEffects.glass) {
        border(1.dp, Color.White.copy(alpha = 0.08f), shape)
    } else {
        border(
            1.2.dp,
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.22f)),
            ),
            shape,
        )
    }
}

/** A snow drift that slowly grows on top of the element. */
fun Modifier.snowCap(): Modifier = composed {
    if (!DfEffects.caps) return@composed Modifier
    var grown by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (grown < 1f) {
            grown = ((withFrameNanos { it } - start) / 30e9f).coerceIn(0f, 1f)
        }
    }
    drawWithContent {
        drawContent()
        // One soft, smooth drift along the middle of the top edge.
        val height = (2.dp + 7.dp * grown).toPx()
        val start = size.width * 0.14f
        val width = size.width * 0.72f
        val drift = androidx.compose.ui.graphics.Path().apply {
            moveTo(start, 1.5f)
            quadraticTo(start + width * 0.10f, -height * 1.05f, start + width * 0.28f, -height * 0.75f)
            quadraticTo(start + width * 0.46f, -height * 1.45f, start + width * 0.66f, -height * 0.7f)
            quadraticTo(start + width * 0.86f, -height * 1.0f, start + width, 1.5f)
            quadraticTo(start + width * 0.5f, height * 0.45f, start, 1.5f)
            close()
        }
        drawPath(drift, Color(0xFFF4F8FF))
    }
}

private class Flake(val x: Float, val y: Float, val radius: Float, val speed: Float, val sway: Float)

@Composable
private fun Snowfall() {
    val flakes = remember {
        val random = Random(7)
        List(34) {
            Flake(random.nextFloat(), random.nextFloat(), 1.2f + random.nextFloat() * 1.8f, 0.035f + random.nextFloat() * 0.05f, random.nextFloat() * 6.28f)
        }
    }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1e9f }
    }
    // The time is read only while drawing, so nothing recomposes per frame.
    Canvas(Modifier.fillMaxSize()) {
        flakes.forEach { f ->
            val y = ((f.y + time * f.speed) % 1.05f) * size.height
            val x = f.x * size.width + sin(time * 0.8f + f.sway) * 12.dp.toPx()
            drawCircle(Color.White.copy(alpha = 0.55f), f.radius.dp.toPx(), Offset(x, y))
        }
    }
}

@Composable
internal fun GlassBackground(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { DfEffects.load(context) }
    val first = MaterialTheme.colorScheme.primary
    val second = MaterialTheme.colorScheme.tertiary
    // The effects are drawn over the app and take no touches.
    Box(Modifier.fillMaxSize()) {
        content()
        if (enabled && DfEffects.glass) {
            Canvas(Modifier.fillMaxSize()) {
                fun glow(color: Color, x: Float, y: Float) {
                    val center = Offset(size.width * x, size.height * y)
                    val radius = size.width * 0.85f
                    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.11f), Color.Transparent), center, radius), radius, center)
                }
                glow(first, 0.0f, 0.12f)
                glow(second, 1.0f, 0.5f)
                glow(first, 0.15f, 0.95f)
            }
        }
        if (DfEffects.snow) Snowfall()
    }
}
