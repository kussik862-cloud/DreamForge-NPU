package io.github.xororz.localdream.ui.screens

import android.content.Context
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Column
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

private fun downloaded(context: Context): List<String> =
    java.io.File(context.filesDir, "models").listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith("upscaler") && !it.list().isNullOrEmpty() }
        .map { it.name }
        .sorted()

/** The chosen default, otherwise the last used model, otherwise any downloaded one. */
private fun startModel(context: Context): String? {
    val ready = downloaded(context)
    val prefs = navPrefs(context)
    return listOf("default_model", "last_model").map { prefs.getString(it, "").orEmpty() }
        .firstOrNull { it in ready } ?: ready.firstOrNull()
}

/** Settings row: which model "Создать" opens. */
@Composable
internal fun DefaultModelRow() {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(navPrefs(context).getString("default_model", "").orEmpty()) }
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Модель по умолчанию: " + chosen.ifEmpty { "последняя" }, maxLines = 1)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Модель по умолчанию") },
            text = {
                Column {
                    (listOf("") + downloaded(context)).forEach { id ->
                        TextButton(onClick = {
                            chosen = id
                            navPrefs(context).edit().putString("default_model", id).apply()
                            open = false
                        }) { Text((if (id == chosen) "✓ " else "") + id.ifEmpty { "Последняя использованная" }) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Закрыть") } },
        )
    }
}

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
                    val model = startModel(context)
                    if (model == null) {
                        Toast.makeText(context, "Сначала скачайте модель", Toast.LENGTH_SHORT).show()
                    } else {
                        onCreate(model)
                    }
                },
                "Поиск" to { search = true },
                "Модели" to {},
                "Настройки" to onSettings,
            )
            items.forEach { (label, action) ->
                val modifier = Modifier.weight(1f).height(54.dp)
                val padding = PaddingValues(0.dp)
                val icon = when (label) { "Создать" -> "✦"; "Поиск" -> "⌕"; "Модели" -> "▦"; else -> "⚙" }
                val content: @Composable () -> Unit = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(icon, fontSize = 17.sp, lineHeight = 20.sp)
                        Text(label, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false)
                    }
                }
                if (label == "Модели") {
                    Button(onClick = action, modifier = modifier, contentPadding = padding) { content() }
                } else {
                    TextButton(onClick = action, modifier = modifier, contentPadding = padding) { content() }
                }
            }
        }
    }
}
