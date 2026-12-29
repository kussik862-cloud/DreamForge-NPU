package io.github.xororz.localdream.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SLOTS = listOf(
    Triple("style", "Стиль", "Describe only the art style, colors, lighting and technique of this image as short comma separated English tags."),
    Triple("pose", "Поза", "Describe only the body pose, camera angle and composition of this image as short comma separated English tags."),
    Triple("character", "Персонаж", "Describe only the appearance and clothes of the character in this image as short comma separated English tags."),
    Triple("background", "Фон", "Describe only the background and environment of this image as short comma separated English tags."),
)

private val QUICK = listOf(
    "masterpiece, best quality", "anime style", "photorealistic", "cinematic lighting",
    "watercolor", "detailed background", "soft light", "dynamic angle",
)

/** Runs llama.cpp's multimodal CLI locally. Nothing leaves the device. */
private class LocalVision(private val context: Context) {
    private val binary = File(context.applicationInfo.nativeLibraryDir, "libmtmdcli.so")
    private val dir = File(context.filesDir, "vision").apply { mkdirs() }
    val model = File(dir, "model.gguf")
    val projector = File(dir, "mmproj.gguf")

    @Volatile private var process: Process? = null

    val engineAvailable: Boolean get() = binary.exists()

    fun import(uri: Uri, target: File) {
        val part = File(dir, target.name + ".part")
        try {
            context.contentResolver.openInputStream(uri)!!.use { input ->
                part.outputStream().use { input.copyTo(it, 1 shl 20) }
            }
            check(part.renameTo(target)) { "Не удалось сохранить файл" }
        } finally {
            part.delete()
        }
    }

    fun describe(image: Uri, instruction: String, note: String): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(image)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(image)!!.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("Не удалось прочитать фото")
        val input = File(context.cacheDir, "vision.jpg")
        input.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        val log = File(context.cacheDir, "vision.log")
        val prompt = if (note.isBlank()) instruction else "$instruction Pay attention to: $note"
        try {
            val started = ProcessBuilder(
                binary.absolutePath, "-m", model.absolutePath, "--mmproj", projector.absolutePath,
                "--image", input.absolutePath, "-p", prompt, "-n", "160", "--temp", "0.2", "-t", "6",
            ).redirectError(log).start()
            process = started
            val answer = started.inputStream.bufferedReader().readText().trim()
            val code = started.waitFor()
            check(code == 0 && answer.isNotEmpty()) {
                "Нейросеть не ответила (код $code). " + log.readText().takeLast(300)
            }
            return answer.replace('\n', ' ')
        } finally {
            process = null
            input.delete()
            log.delete()
        }
    }

    fun stop() {
        process?.destroyForcibly()
    }
}

@Composable
internal fun PromptAssistantButton(onApply: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Помощник промпта: стиль, поза, персонаж, фон")
    }
    if (open) PromptAssistantDialog(onApply = onApply, onClose = { open = false })
}

@Composable
private fun PromptAssistantDialog(onApply: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vision = remember { LocalVision(context.applicationContext) }
    val prefs = remember { context.getSharedPreferences("prompt_assistant", Context.MODE_PRIVATE) }
    var texts by remember { mutableStateOf(SLOTS.associate { it.first to (prefs.getString(it.first, "") ?: "") }) }
    var notes by remember { mutableStateOf(emptyMap<String, String>()) }
    var photos by remember { mutableStateOf(emptyMap<String, Uri>()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(0) }
    var picking by remember { mutableStateOf("") }

    fun setText(key: String, value: String) {
        texts = texts + (key to value)
        prefs.edit().putString(key, value).apply()
    }

    fun run(title: String, block: suspend () -> Unit) {
        busy = title
        message = ""
        scope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Ошибка"
            } finally {
                busy = null
                version++
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) photos = photos + (picking to uri)
    }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            run("Копирую файл нейросети…") {
                val target = if (picking == "mmproj") vision.projector else vision.model
                withContext(Dispatchers.IO) { vision.import(uri, target) }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { vision.stop() } }

    val ready = version >= 0 && vision.engineAvailable && vision.model.exists() && vision.projector.exists()

    AlertDialog(
        onDismissRequest = { if (busy == null) onClose() },
        title = { Text("Помощник промпта") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Нейросеть, видящая фото (GGUF)", style = MaterialTheme.typography.titleSmall)
                if (!vision.engineAvailable) Text("Движок нейросети не вошёл в эту сборку.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = busy == null, onClick = { picking = "model"; modelPicker.launch(arrayOf("*/*")) }) {
                        Text(if (version >= 0 && vision.model.exists()) "Модель ✓" else "Модель")
                    }
                    TextButton(enabled = busy == null, onClick = { picking = "mmproj"; modelPicker.launch(arrayOf("*/*")) }) {
                        Text(if (version >= 0 && vision.projector.exists()) "mmproj ✓" else "mmproj")
                    }
                }
                busy?.let {
                    Text(it)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)

                SLOTS.forEach { (key, title, instruction) ->
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = texts[key].orEmpty(),
                        onValueChange = { setText(key, it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = notes[key].orEmpty(),
                        onValueChange = { notes = notes + (key to it) },
                        label = { Text("Что взять из фото") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = busy == null, onClick = { picking = key; photoPicker.launch("image/*") }) {
                            Text(if (photos.containsKey(key)) "Фото ✓" else "Фото")
                        }
                        TextButton(
                            enabled = busy == null && ready && photos.containsKey(key),
                            onClick = {
                                val photo = photos.getValue(key)
                                val note = notes[key].orEmpty()
                                run("Описываю фото…") {
                                    setText(key, withContext(Dispatchers.IO) { vision.describe(photo, instruction, note) })
                                }
                            },
                        ) { Text("Описать") }
                        TextButton(onClick = { setText(key, "") }) { Text("Очистить") }
                    }
                }

                Text("Быстрые теги (в стиль)", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QUICK.forEach { tag ->
                        OutlinedButton(onClick = {
                            val current = texts["style"].orEmpty()
                            if (!current.contains(tag)) {
                                setText("style", if (current.isBlank()) tag else "$current, $tag")
                            }
                        }) { Text(tag) }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = busy == null,
                onClick = {
                    val result = SLOTS.map { texts[it.first].orEmpty().trim().trimEnd(',', '.') }
                        .filter { it.isNotEmpty() }
                        .joinToString(", ")
                    if (result.isNotEmpty()) onApply(result)
                    onClose()
                },
            ) { Text("Добавить в промпт") }
        },
        dismissButton = { TextButton(enabled = busy == null, onClick = onClose) { Text("Закрыть") } },
    )
}
