package io.github.xororz.localdream.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xororz.localdream.data.Model
import io.github.xororz.localdream.ui.theme.frost
import io.github.xororz.localdream.ui.theme.snowCap

/** Gallery tile for the two-column model grid. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ModelTile(
    model: Model,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPinned: Boolean = false,
) {
    val hue = ((model.name.hashCode() % 360) + 360) % 360f
    val shape = MaterialTheme.shapes.large
    Surface(
        shape = shape,
        color = Color.Transparent,
        modifier = modifier.fillMaxWidth().snowCap().frost(shape),
    ) {
        Box(
            Modifier
                .height(196.dp)
                .background(Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.55f), Color.hsv((hue + 60f) % 360f, 0.6f, 0.2f))))
                .combinedClickable(
                    onClick = { if (!isSelectionMode || model.isDownloaded) onClick() },
                    onLongClick = { if (model.isDownloaded && !isSelectionMode) onLongClick() },
                ),
        ) {
            Text(
                model.name.filter { it.isLetterOrDigit() }.take(2).uppercase(),
                color = Color.White.copy(alpha = 0.35f),
                fontSize = 54.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
            )
            if (isSelected) {
                Text("✓", color = Color.White, fontSize = 28.sp, modifier = Modifier.align(Alignment.TopEnd).padding(14.dp))
            }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(12.dp),
            ) {
                Text(
                    (if (isPinned) "📌 " else "") + model.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    (if (model.isDownloaded) "✓ Готова · " else "↓ Скачать · ") + model.approximateSize,
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
    }
}
