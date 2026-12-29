package io.github.xororz.localdream.ui.screens

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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

private data class Preset(val name: String, val positive: String, val negative: String = "")

private val BUILT_IN = listOf(
    Preset("Лучшее качество", "masterpiece, best quality, very aesthetic, absurdres", "worst quality, low quality, jpeg artifacts"),
    Preset("Анатомия", "perfect anatomy, detailed hands", "bad anatomy, bad hands, extra fingers, missing fingers, extra limbs"),
    Preset("Кадр из аниме", "anime screencap, anime coloring, flat color"),
    Preset("Реализм", "photorealistic, realistic skin texture, 85mm photo", "cartoon, drawing"),
    Preset("Кино", "cinematic lighting, film grain, depth of field, dramatic shadows"),
    Preset("Детальные глаза", "beautiful detailed eyes, detailed face"),
    Preset("Детальный фон", "detailed background, scenery", "simple background, blurry background"),
    Preset("Динамика", "dynamic pose, dynamic angle, motion lines"),
    Preset("Акварель", "watercolor (medium), soft colors, traditional media"),
    Preset("Манга", "monochrome, manga style, screentones, lineart"),
    Preset("Неон", "neon lights, cyberpunk, night city, glowing"),
    Preset("Мягкий свет", "soft lighting, warm colors, golden hour"),
    Preset("Портрет", "portrait, close-up, looking at viewer"),
    Preset("Без текста", "", "text, watermark, signature, logo, username"),
)

private fun tags(text: String): List<String> = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }

private fun selected(preset: Preset, prompt: String, negative: String): Boolean {
    val p = tags(prompt)
    val n = tags(negative)
    return p.containsAll(tags(preset.positive)) && n.containsAll(tags(preset.negative))
}

/** Adds or removes a preset; tags shared with another active preset stay. */
private fun toggle(
    preset: Preset, all: List<Preset>, prompt: String, negative: String,
): Pair<String, String> {
    val remove = selected(preset, prompt, negative)
    val others = all.filter { it != preset && selected(it, prompt, negative) }
    fun edit(text: String, part: (Preset) -> String): String {
        val current = tags(text)
        val mine = tags(part(preset))
        val result = if (remove) {
            val keep = others.flatMap { tags(part(it)) }.toSet()
            current.filter { it !in mine || it in keep }
        } else {
            current + mine.filter { it !in current }
        }
        return if (result == current) text else result.joinToString(", ")
    }
    return edit(prompt) { it.positive } to edit(negative) { it.negative }
}

private fun load(context: Context): List<Preset> = runCatching {
    val json = JSONArray(context.getSharedPreferences("presets", Context.MODE_PRIVATE).getString("custom", "[]"))
    (0 until json.length()).map {
        val o = json.getJSONObject(it)
        Preset(o.getString("name"), o.getString("positive"), o.getString("negative"))
    }
}.getOrDefault(emptyList())

private fun save(context: Context, list: List<Preset>) {
    val json = JSONArray()
    list.forEach {
        json.put(JSONObject().put("name", it.name).put("positive", it.positive).put("negative", it.negative))
    }
    context.getSharedPreferences("presets", Context.MODE_PRIVATE).edit().putString("custom", json.toString()).apply()
}

@Composable
internal fun PromptPresetBar(prompt: String, negative: String, onChange: (String, String) -> Unit) {
    val context = LocalContext.current
    var custom by remember { mutableStateOf(load(context)) }
    var editing by remember { mutableStateOf(false) }
    val all = custom + BUILT_IN

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(onClick = { editing = true }) { Text("+ Свой") }
        all.forEach { preset ->
            val click = {
                val (p, n) = toggle(preset, all, prompt, negative)
                onChange(p, n)
            }
            if (selected(preset, prompt, negative)) {
                Button(onClick = click) { Text("✓ " + preset.name) }
            } else {
                OutlinedButton(onClick = click) { Text(preset.name) }
            }
        }
    }

    if (editing) {
        var name by remember { mutableStateOf("") }
        var positive by remember { mutableStateOf(prompt) }
        var bad by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Свой пресет") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Название") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(positive, { positive = it }, label = { Text("Теги в промпт") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(bad, { bad = it }, label = { Text("Теги в негативный") }, modifier = Modifier.fillMaxWidth())
                    if (custom.isNotEmpty()) Text("Мои пресеты", style = MaterialTheme.typography.titleSmall)
                    custom.forEach { item ->
                        Row {
                            TextButton(onClick = { name = item.name; positive = item.positive; bad = item.negative }) {
                                Text(item.name)
                            }
                            TextButton(onClick = { custom = custom - item; save(context, custom) }) { Text("Удалить") }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank() && (positive.isNotBlank() || bad.isNotBlank()),
                    onClick = {
                        val item = Preset(name.trim(), tags(positive).joinToString(", "), tags(bad).joinToString(", "))
                        custom = listOf(item) + custom.filter { it.name != item.name }
                        save(context, custom)
                        editing = false
                    },
                ) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Отмена") } },
        )
    }
}
