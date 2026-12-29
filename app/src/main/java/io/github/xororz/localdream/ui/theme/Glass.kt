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

/** Translucent panels, so the moving background shows through. */
internal fun ColorScheme.glass(): ColorScheme = copy(
    background = background.copy(alpha = 0.84f),
    surface = surface.copy(alpha = 0.84f),
    surfaceContainerLowest = surfaceContainerLowest.copy(alpha = 0.85f),
    surfaceContainerLow = surfaceContainerLow.copy(alpha = 0.82f),
    surfaceContainer = surfaceContainer.copy(alpha = 0.84f),
    surfaceContainerHigh = surfaceContainerHigh.copy(alpha = 0.97f),
    surfaceContainerHighest = surfaceContainerHighest.copy(alpha = 0.9f),
)

@Composable
internal fun GlassBackground(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val base = MaterialTheme.colorScheme.background.copy(alpha = 1f)
    val first = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val second = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
    val phase = 0.35f
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(base)
                fun blob(color: Color, x: Float, y: Float) {
                    val center = Offset(size.width * x, size.height * y)
                    val radius = size.width * 0.9f
                    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
                }
                blob(first, 0.1f + 0.8f * phase, 0.15f + 0.2f * phase)
                blob(second, 0.95f - 0.7f * phase, 0.85f - 0.3f * phase)
                blob(first, 0.5f, 1.05f - 0.6f * phase)
            },
    ) { content() }
}
