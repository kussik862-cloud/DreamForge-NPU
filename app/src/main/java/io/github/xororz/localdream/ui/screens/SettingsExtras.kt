package io.github.xororz.localdream.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Item(val file: File, val title: String, val size: Long)

private fun weigh(file: File): Long = file.walkTopDown().filter { it.isFile }.sumOf { it.length() }

private fun pretty(bytes: Long) =
    if (bytes >= 1L shl 30) String.format(java.util.Locale.US, "%.2f ГБ", bytes / 1073741824.0) else "${bytes shr 20} МБ"

private fun title(name: String) = when (name) {
    "models" -> "Модели картинок"
    "vision" -> "Нейросеть помощника"
    "tagger" -> "Теггер"
    "history" -> "Картинки из истории"
    "embeddings" -> "Эмбеддинги"
    else -> name
}

private fun scan(context: Context): List<Item> {
    val roots = listOfNotNull(
        context.filesDir to "",
        context.cacheDir to "Временные: ",
        context.getExternalFilesDir(null)?.let { it to "Внешняя память: " },
        context.externalCacheDir?.let { it to "Временные: " },
    )
    return roots.flatMap { (root, prefix) ->
        root.listFiles().orEmpty().map { Item(it, prefix + title(it.name), weigh(it)) }
    }.filter { it.size > 1L shl 20 }.sortedByDescending { it.size }
}

@Composable
internal fun SettingsExtrasRow() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("assistant", Context.MODE_PRIVATE) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("enabled", true)) }
    var storage by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Помощник промпта и перевод", modifier = Modifier.weight(1f))
            Switch(checked = enabled, onCheckedChange = {
                enabled = it
                prefs.edit().putBoolean("enabled", it).apply()
            })
        }
        listOf("Жидкое стекло", "Падающий снег", "Сугробы на кнопках").forEachIndexed { index, title ->
            val fx = io.github.xororz.localdream.ui.theme.DfEffects
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f))
                Switch(checked = when (index) { 0 -> fx.glass; 1 -> fx.snow; else -> fx.caps }, onCheckedChange = {
                    when (index) { 0 -> fx.glass = it; 1 -> fx.snow = it; else -> fx.caps = it }
                    fx.save(context)
                })
            }
        }
        DefaultModelRow()
        androidx.compose.material3.OutlinedButton(onClick = { storage = true }, modifier = Modifier.fillMaxWidth()) { Text("Память и удаление файлов") }
    }
    if (storage) StorageDialog { storage = false }
}

@Composable
private fun StorageDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var app by remember { mutableStateOf(0L) }
    var confirm by remember { mutableStateOf<Item?>(null) }
    var version by remember { mutableStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(version) {
        withContext(Dispatchers.IO) {
            val info = context.applicationInfo
            app = File(info.sourceDir).length() + weigh(File(info.nativeLibraryDir))
            items = scan(context)
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Память приложения") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text("Само приложение: ${pretty(app)} (удалить нельзя)", style = MaterialTheme.typography.bodySmall)
                val list = items
                if (list == null) Text("Считаю…")
                else if (list.isEmpty()) Text("Крупных файлов нет")
                list?.forEach { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.title}\n${pretty(item.size)}", modifier = Modifier.weight(1f))
                        TextButton(onClick = { confirm = item }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
    )

    confirm?.let { item ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Удалить «${item.title}»?") },
            text = { Text("${pretty(item.size)}. Вернуть удалённое нельзя. Не удаляйте во время генерации или загрузки.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    items = null
                    scope.launch {
                        withContext(Dispatchers.IO) { item.file.deleteRecursively() }
                        version++
                    }
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Отмена") } },
        )
    }
}
