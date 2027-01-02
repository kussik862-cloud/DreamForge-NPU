package io.github.xororz.localdream.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.xororz.localdream.ui.theme.frost
import io.github.xororz.localdream.ui.theme.snowCap

private fun navPrefs(context: Context) = context.getSharedPreferences("nav", Context.MODE_PRIVATE)

/** Remembers the model in use, so "Создать" can reopen it. */
@Composable
internal fun DfRememberModel(modelId: String) {
    val context = LocalContext.current
    LaunchedEffect(modelId) { navPrefs(context).edit().putString("last_model", modelId).apply() }
}

@Composable
internal fun DfBottomBar(onCreate: (String) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    var search by remember { mutableStateOf(false) }
    if (search) ModelSearchDialog { search = false }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .snowCap()
            .frost(CircleShape),
    ) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val items = listOf<Pair<String, () -> Unit>>(
                "Создать" to {
                    val last = navPrefs(context).getString("last_model", "").orEmpty()
                    if (last.isEmpty()) {
                        Toast.makeText(context, "Сначала выберите модель из списка", Toast.LENGTH_SHORT).show()
                    } else {
                        onCreate(last)
                    }
                },
                "Поиск" to { search = true },
                "Модели" to {},
                "⚙ Настройки" to onSettings,
            )
            items.forEach { (label, action) ->
                val modifier = Modifier.weight(1f).height(48.dp)
                val padding = PaddingValues(0.dp)
                if (label == "Модели") {
                    Button(onClick = action, modifier = modifier, contentPadding = padding) { Text(label, maxLines = 1) }
                } else {
                    TextButton(onClick = action, modifier = modifier, contentPadding = padding) {
                        Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
