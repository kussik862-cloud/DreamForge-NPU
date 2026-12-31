@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.xororz.localdream.ui.screens

import android.content.Context
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.animateContentSize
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

private data class Preset(
    val name: String,
    val positive: String,
    val negative: String = "",
    val group: String = "Мои",
)

private val BUILT_IN = listOf(
    Preset("Лучшее качество", "masterpiece, best quality, very aesthetic, absurdres", "worst quality, low quality, jpeg artifacts", "Качество"),
    Preset("Чёткость", "sharp focus, highly detailed, intricate details", "blurry, soft, out of focus", "Качество"),
    Preset("Анатомия", "perfect anatomy, detailed hands", "bad anatomy, bad hands, extra fingers, missing fingers, extra limbs", "Качество"),
    Preset("Лицо и глаза", "beautiful detailed eyes, detailed face", "asymmetrical eyes, deformed face", "Качество"),
    Preset("Без текста", "", "text, watermark, signature, logo, username", "Качество"),
    Preset("Как в оригинале", "official art, official style, source accurate, canon colors", "off-model", "Стиль"),
    Preset("Кадр из аниме", "anime screencap, anime coloring, flat color", "3d, realistic", "Стиль"),
    Preset("Ретро аниме 90-х", "1990s (style), retro artstyle, film grain", "", "Стиль"),
    Preset("Реализм", "photorealistic, realistic skin texture, 85mm photo", "cartoon, drawing", "Стиль"),
    Preset("3D рендер", "3d render, octane render, subsurface scattering", "flat color", "Стиль"),
    Preset("Акварель", "watercolor (medium), soft colors, traditional media", "", "Стиль"),
    Preset("Манга", "monochrome, manga style, screentones, lineart", "", "Стиль"),
    Preset("Пиксель-арт", "pixel art, limited palette", "", "Стиль"),
    Preset("Один человек", "solo", "multiple people, extra person", "Люди"),
    Preset("Двое без путаницы", "2people, side by side, distinct characters, different outfits", "fused bodies, merged characters, clone, same face, extra arms", "Люди"),
    Preset("Трое без путаницы", "3people, standing apart, distinct characters, different outfits", "fused bodies, merged characters, clone, same face, extra limbs", "Люди"),
    Preset("Группа", "group picture, multiple people, distinct faces", "fused bodies, clone, same face", "Люди"),
    Preset("Портрет", "portrait, close-up, looking at viewer", "", "Кадр"),
    Preset("По пояс", "upper body", "", "Кадр"),
    Preset("В полный рост", "full body, standing", "cropped, out of frame", "Кадр"),
    Preset("Динамика", "dynamic pose, dynamic angle, motion lines", "stiff pose", "Кадр"),
    Preset("Снизу", "from below, low angle", "", "Кадр"),
    Preset("Сверху", "from above, high angle", "", "Кадр"),
    Preset("Пейзаж", "scenery, wide shot, detailed background", "simple background", "Кадр"),
    Preset("Кино", "cinematic lighting, depth of field, dramatic shadows", "", "Свет"),
    Preset("Мягкий свет", "soft lighting, warm colors", "", "Свет"),
    Preset("Закат", "golden hour, sunset, backlighting", "", "Свет"),
    Preset("Ночь и неон", "night, neon lights, cyberpunk, glowing", "", "Свет"),
    Preset("Студия", "studio lighting, simple background, rim light", "", "Свет"),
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
    val prefs = remember { context.getSharedPreferences("presets", Context.MODE_PRIVATE) }
    var group by remember { mutableStateOf(prefs.getString("group", "Качество") ?: "Качество") }

    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var backup by remember { mutableStateOf<Pair<String, String>?>(null) }
    var history by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(prefs.getBoolean("open", false)) }
    var tools by remember { mutableStateOf(false) }
    if (history) PromptHistoryDialog(onPick = onChange, onClose = { history = false })
    val total = all.count { selected(it, prompt, negative) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).animateContentSize()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = { open = !open; prefs.edit().putBoolean("open", open).apply() }) {
                    Text("Пресеты" + (if (total > 0) " · $total" else "") + if (open) " ▴" else " ▾")
                }
                TextButton(onClick = { history = true }) { Text("История") }
                TextButton(onClick = { tools = !tools }) { Text(if (tools) "Ещё ▴" else "Ещё ▾") }
            }
            if (tools) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(prompt)) }) { Text("Копировать") }
                    TextButton(onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) onChange(if (prompt.isBlank()) pasted else "$prompt, $pasted", negative)
                    }) { Text("Вставить") }
                    TextButton(onClick = { onChange(tags(prompt).distinct().joinToString(", "), tags(negative).distinct().joinToString(", ")) }) {
                        Text("Убрать дубли")
                    }
                    TextButton(onClick = { onChange("$prompt BREAK ", negative) }) { Text("BREAK") }
                    TextButton(onClick = { backup = prompt to negative; onChange("", negative) }) { Text("Очистить") }
                    backup?.let { old ->
                        TextButton(onClick = { onChange(old.first, old.second); backup = null }) { Text("Вернуть") }
                    }
                }
            }
            if (open) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf("Мои") + BUILT_IN.map { it.group }.distinct()).forEach { name ->
                        FilterChip(
                            selected = name == group,
                            onClick = { group = name; prefs.edit().putString("group", name).apply() },
                            label = { Text(name) },
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (group == "Мои") OutlinedButton(onClick = { editing = true }) { Text("+ Свой") }
                    all.filter { it.group == group }.forEach { preset ->
                        val active = selected(preset, prompt, negative)
                        FilterChip(
                            selected = active,
                            onClick = {
                                val (p, n) = toggle(preset, all, prompt, negative)
                                onChange(p, n)
                            },
                            label = { Text(if (active) "✓ " + preset.name else preset.name) },
                        )
                    }
                }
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
