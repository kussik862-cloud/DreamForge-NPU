package io.github.xororz.localdream.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

internal data class PromptEntry(val positive: String, val negative: String, val favorite: Boolean = false)

internal object PromptHistory {
    private fun prefs(context: Context) = context.getSharedPreferences("prompt_history", Context.MODE_PRIVATE)

    fun load(context: Context): List<PromptEntry> = runCatching {
        val json = JSONArray(prefs(context).getString("list", "[]"))
        (0 until json.length()).map {
            val o = json.getJSONObject(it)
            PromptEntry(o.getString("p"), o.getString("n"), o.optBoolean("f"))
        }
    }.getOrDefault(emptyList())

    fun save(context: Context, list: List<PromptEntry>) {
        val json = JSONArray()
        list.forEach { json.put(JSONObject().put("p", it.positive).put("n", it.negative).put("f", it.favorite)) }
        prefs(context).edit().putString("list", json.toString()).apply()
    }

    /** Favorites are never pushed out by new entries. */
    fun add(context: Context, positive: String, negative: String) {
        if (positive.isBlank()) return
        val old = load(context)
        val same = old.firstOrNull { it.positive == positive && it.negative == negative }
        val list = listOf(same ?: PromptEntry(positive, negative)) + old.filter { it != same }
        save(context, list.filterIndexed { index, item -> item.favorite || index < 200 })
    }
}

@Composable
internal fun PromptHistoryDialog(onPick: (String, String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var list by remember { mutableStateOf(PromptHistory.load(context)) }
    var query by remember { mutableStateOf("") }
    var onlyFavorites by remember { mutableStateOf(false) }

    fun update(value: List<PromptEntry>) {
        list = value
        PromptHistory.save(context, value)
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("История промптов") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("Поиск") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { onlyFavorites = !onlyFavorites }) {
                    Text(if (onlyFavorites) "★ Только избранное" else "☆ Все")
                }
                val shown = list.filter {
                    (!onlyFavorites || it.favorite) && it.positive.contains(query, ignoreCase = true)
                }
                if (shown.isEmpty()) Text("Пусто. Промпты появляются после генерации.")
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown) { item ->
                        Column {
                            Text(item.positive, maxLines = 3)
                            Row {
                                TextButton(onClick = { onPick(item.positive, item.negative); onClose() }) { Text("Взять") }
                                TextButton(onClick = {
                                    update(list.map { if (it == item) it.copy(favorite = !it.favorite) else it })
                                }) { Text(if (item.favorite) "★" else "☆") }
                                TextButton(onClick = { update(list - item) }) { Text("Удалить") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
    )
}
