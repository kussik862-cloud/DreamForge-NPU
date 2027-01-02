package io.github.xororz.localdream.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Small cover for a model card, its colours derived from the name. */
@Composable
internal fun ModelArt(name: String) {
    val hue = ((name.hashCode() % 360) + 360) % 360f
    Box(
        Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.6f), Color.hsv((hue + 70f) % 360f, 0.65f, 0.3f)))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.filter { it.isLetterOrDigit() }.take(2).uppercase(),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
