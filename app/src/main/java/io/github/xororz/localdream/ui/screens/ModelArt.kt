package io.github.xororz.localdream.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Cover art for a model card, its colours derived from the name so every model looks different. */
@Composable
internal fun ModelArt(name: String) {
    val hue = ((name.hashCode() % 360) + 360) % 360f
    val first = Color.hsv(hue, 0.55f, 0.55f)
    val second = Color.hsv((hue + 70f) % 360f, 0.65f, 0.28f)
    val glow = Color.hsv((hue + 320f) % 360f, 0.45f, 0.95f)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .height(132.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(first, second)))
            .drawBehind {
                val center = Offset(size.width * 0.8f, size.height * 0.2f)
                drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = 0.6f), Color.Transparent), center, size.height), size.height, center)
            },
        contentAlignment = Alignment.BottomStart,
    ) {
        Text(
            name.filter { it.isLetterOrDigit() }.take(2).uppercase(),
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 56.sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}
