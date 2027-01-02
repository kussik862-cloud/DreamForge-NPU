package io.github.xororz.localdream.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Calm near-black palette. Everything is opaque so screens and menus never show through each other. */
internal fun ColorScheme.glass(): ColorScheme {
    val base = lerp(Color(0xFF09090D), primary, 0.03f)
    fun pane(white: Float) = lerp(base, Color.White, white)
    return copy(
        background = base,
        surface = base,
        surfaceContainerLowest = pane(0.02f),
        surfaceContainerLow = pane(0.04f),
        surfaceContainer = pane(0.06f),
        surfaceContainerHigh = pane(0.09f),
        surfaceContainerHighest = pane(0.12f),
        outline = pane(0.28f),
        outlineVariant = pane(0.13f),
    )
}

@Composable
internal fun GlassBackground(enabled: Boolean, content: @Composable () -> Unit) {
    content()
}
