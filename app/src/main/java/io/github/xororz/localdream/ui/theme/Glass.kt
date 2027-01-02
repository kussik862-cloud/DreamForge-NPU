package io.github.xororz.localdream.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Near-black base with translucent, slightly lighter panels: calm, minimal glass. */
internal fun ColorScheme.glass(): ColorScheme {
    val base = lerp(Color(0xFF07070B), primary, 0.035f)
    fun pane(white: Float, alpha: Float) = lerp(base, Color.White, white).copy(alpha = alpha)
    return copy(
        background = base.copy(alpha = 0.82f),
        surface = base.copy(alpha = 0.82f),
        surfaceContainerLowest = pane(0.02f, 0.75f),
        surfaceContainerLow = pane(0.05f, 0.7f),
        surfaceContainer = pane(0.075f, 0.72f),
        surfaceContainerHigh = pane(0.1f, 0.97f),
        surfaceContainerHighest = pane(0.13f, 0.85f),
        outline = Color.White.copy(alpha = 0.22f),
        outlineVariant = Color.White.copy(alpha = 0.1f),
    )
}

@Composable
internal fun GlassBackground(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val base = MaterialTheme.colorScheme.background.copy(alpha = 1f)
    val first = MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
    val second = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f)
    // Deliberately static: a moving background made the app lag.
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(base)
                fun blob(color: Color, x: Float, y: Float) {
                    val center = Offset(size.width * x, size.height * y)
                    val radius = size.width * 1.1f
                    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
                }
                blob(first, 0.05f, 0.02f)
                blob(second, 1.0f, 0.55f)
                blob(first, 0.2f, 1.05f)
            },
    ) { content() }
}
