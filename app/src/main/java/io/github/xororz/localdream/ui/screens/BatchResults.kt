package io.github.xororz.localdream.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

internal class BatchResult(val bitmap: Bitmap, val seed: Long?)

@Composable
internal fun BatchControls(count: Int, results: Int, onCount: (Int) -> Unit, onShow: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (results > 1) {
            OutlinedButton(onClick = onShow, modifier = Modifier.fillMaxWidth()) { Text("Все варианты ($results)") }
        }
    }
}

@Composable
internal fun BatchGridDialog(results: List<BatchResult>, onUseSeed: (Long) -> Unit, onClose: () -> Unit) {
    var opened by remember { mutableStateOf<BatchResult?>(null) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val big = opened
                if (big == null) {
                    Text("Варианты: нажмите, чтобы открыть", style = MaterialTheme.typography.titleSmall)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.heightIn(max = 480.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(results) { index, item ->
                            Image(
                                item.bitmap.asImageBitmap(), "${index + 1}",
                                modifier = Modifier.aspectRatio(1f).clickable { opened = item },
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                    TextButton(onClick = onClose) { Text("Закрыть") }
                } else {
                    Image(
                        big.bitmap.asImageBitmap(), null,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Text("Seed: ${big.seed ?: "неизвестен"}")
                    big.seed?.let { seed ->
                        Button(onClick = { onUseSeed(seed); onClose() }, modifier = Modifier.fillMaxWidth()) {
                            Text("Зафиксировать этот seed")
                        }
                    }
                    TextButton(onClick = { opened = null }) { Text("Назад к сетке") }
                }
            }
        }
    }
}

/** One button next to "Создать" that cycles how many pictures are made. */
@Composable
internal fun DfCountButton(count: Int, onCount: (Int) -> Unit) {
    val steps = listOf(1, 2, 4, 6, 10)
    androidx.compose.material3.FilledTonalButton(
        onClick = { onCount(steps.firstOrNull { it > count } ?: 1) },
        modifier = Modifier.height(56.dp).width(76.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
    ) { Text("×$count") }
}

@Composable
internal fun DfResultPreview(bitmap: Bitmap?, onOpen: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().height(if (bitmap == null) 120.dp else 300.dp),
    ) {
        androidx.compose.foundation.layout.Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
            if (bitmap == null) {
                Text("Здесь появится результат", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Image(
                    bitmap.asImageBitmap(), "Открыть результат",
                    modifier = Modifier.fillMaxWidth().height(300.dp).clickable(onClick = onOpen),
                    contentScale = ContentScale.Fit,
                )
            }
        }
    }
}

/** The negative prompt stays folded away until it is needed. */
@Composable
internal fun DfNegative(hasText: Boolean, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = { open = !open }) {
            Text("Негативный промпт" + (if (hasText) " •" else "") + if (open) " ▴" else " ▾")
        }
        if (open) content()
    }
}
