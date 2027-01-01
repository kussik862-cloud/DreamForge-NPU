package io.github.xororz.localdream.ui.screens

import android.content.Context
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedCard
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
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
import androidx.compose.runtime.LaunchedEffect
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

/** Runs llama.cpp's multimodal CLI locally. Nothing leaves the device. */
private class LocalVision(private val context: Context) {
    private val binary = File(context.applicationInfo.nativeLibraryDir, "libmtmdcli.so")
    private val dir = File(context.filesDir, "vision").apply { mkdirs() }
    val model = File(dir, "model.gguf")
    val projector = File(dir, "mmproj.gguf")

    @Volatile private var process: Process? = null
    @Volatile private var cancelled = false

    /** Live state for the UI: what the model is doing and what it has written so far. */
    @Volatile var stage = ""
    @Volatile var partial = ""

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

    val ready: Boolean get() = engineAvailable && model.exists() && projector.exists()

    /** Turns a free-form idea into prompt tags. The blank picture is only there for the CLI. */
    fun idea(text: String): String {
        cancelled = false
        val blank = File(context.cacheDir, "blank-${System.nanoTime()}.jpg")
        val bitmap = android.graphics.Bitmap.createBitmap(56, 56, android.graphics.Bitmap.Config.ARGB_8888)
        blank.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) }
        return ask(blank, text)
    }

    fun describe(image: Uri, instruction: String, note: String): String {
        cancelled = false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(image)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 896) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(image)!!.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("Не удалось прочитать фото")
        val input = File(context.cacheDir, "vision-${System.nanoTime()}.jpg")
        // Large pictures take many minutes on a phone CPU, so shrink to 448 px.
        val ratio = minOf(1f, 448f / maxOf(bitmap.width, bitmap.height))
        val small = android.graphics.Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(56), (bitmap.height * ratio).toInt().coerceAtLeast(56), true,
        )
        input.outputStream().use { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        val extra = if (note.isBlank()) "" else " User wish: $note."
        return ask(input, "$instruction$extra Answer only with short English tags, at most 30.")
    }

    private fun ask(input: File, prompt: String): String {
        val log = File(context.cacheDir, "vision-${System.nanoTime()}.log")
        partial = ""
        stage = "Загружаю нейросеть…"
        try {
            val started = ProcessBuilder(
                binary.absolutePath, "-m", model.absolutePath, "--mmproj", projector.absolutePath,
                "--image", input.absolutePath, "-p", prompt, "-n", "600", "-c", "4096",
                "--temp", "0.2", "-t", "6", "--no-warmup",
            ).redirectError(log).start()
            process = started
            // No input is ever sent; closing it stops the CLI from waiting in chat mode.
            started.outputStream.close()
            if (cancelled) started.destroyForcibly()
            var timedOut = false
            val watchdog = Thread {
                try {
                    if (!started.waitFor(10, java.util.concurrent.TimeUnit.MINUTES)) {
                        timedOut = true
                        started.destroyForcibly()
                    }
                } catch (ignored: InterruptedException) {
                }
            }.apply { start() }
            val monitor = Thread {
                try {
                    while (started.isAlive) {
                        val text = if (log.exists()) log.readText() else ""
                        stage = when {
                            partial.isNotEmpty() -> "Пишу описание…"
                            text.contains("decod") -> "Читаю фото…"
                            text.contains("encod") -> "Кодирую фото…"
                            else -> "Загружаю нейросеть…"
                        }
                        Thread.sleep(1000)
                    }
                } catch (ignored: Exception) {
                }
            }.apply { start() }
            val output = StringBuilder()
            started.inputStream.reader().use { reader ->
                val buffer = CharArray(64)
                while (true) {
                    val count = reader.read(buffer)
                    if (count < 0) break
                    output.append(buffer, 0, count)
                    partial = output.toString().trim()
                }
            }
            val code = started.waitFor()
            watchdog.interrupt()
            monitor.interrupt()
            val answer = output.toString().trim()
            check(!cancelled) { "Отменено" }
            check(!timedOut) { "Нейросеть не успела за 10 минут. Возьмите модель поменьше (SmolVLM 500M)." }
            check(code == 0 && answer.isNotEmpty()) {
                "Нейросеть не ответила (код $code). " + log.readText().takeLast(400)
            }
            return answer.replace('\n', ' ')
        } finally {
            process?.destroy()
            process = null
            input.delete()
            log.delete()
        }
    }

    fun stop() {
        cancelled = true
        process?.destroyForcibly()
    }
}

@Composable
private fun VisionProgress(vision: LocalVision) {
    var seconds by remember { mutableStateOf(0) }
    var stage by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            stage = vision.stage
            partial = vision.partial
            kotlinx.coroutines.delay(500)
            seconds = seconds + 1
        }
    }
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Text("$stage ${seconds / 2} с")
    if (partial.isNotEmpty()) Text(partial, style = MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick = { vision.stop() }, modifier = Modifier.fillMaxWidth()) { Text("Отменить") }
}


private val FILLER = setOf("please", "i want", "make", "draw", "нарисуй", "сделай", "хочу", "пожалуйста", "чтобы", "мне")

/** Translates, splits into tags and drops filler words and duplicates. Instant. */
private fun cleanTags(text: String): String {
    var value = text.lowercase()
    FILLER.forEach { value = value.replace(Regex("(?<![\\p{L}])" + Regex.escape(it) + "(?![\\p{L}])"), " ") }
    return RuTranslator.translate(value)
        .split(',', '.', ';', '\n')
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(", ")
}

/** Splits a reply or a typed idea into wanted and unwanted tags. */
private fun splitIdea(text: String): Pair<String, String> {
    val marker = Regex("negative( prompt)?\\s*:", RegexOption.IGNORE_CASE)
    val found = marker.find(text)
    val first = if (found == null) text else text.substring(0, found.range.first)
    val second = if (found == null) "" else text.substring(found.range.last + 1)
    val unwanted = Regex("^(no|not|without)\\s+(a |an |the )?", RegexOption.IGNORE_CASE)
    fun tags(value: String) = value
        .replace(Regex("positive( prompt)?\\s*:", RegexOption.IGNORE_CASE), "")
        .split(',', ';', '\n', '.')
        .map { it.trim().trim('"', '*', '-', ' ') }
        .filter { it.isNotEmpty() && it.length <= 60 }
    val all = tags(first)
    val positive = all.filter { !unwanted.containsMatchIn(it) }.distinct().take(45)
    val negative = (tags(second) + all.filter { unwanted.containsMatchIn(it) })
        .map { it.replace(unwanted, "") }
        .filter { it.isNotEmpty() && it !in positive }
        .distinct()
        .take(12)
    return positive.joinToString(", ") to negative.joinToString(", ")
}

private val IDEAS = listOf(
    "a lighthouse on a cliff during a storm, dramatic sky, cinematic lighting",
    "cozy cafe on a rainy evening, warm light, detailed background",
    "floating islands with waterfalls, fantasy landscape, golden hour",
    "astronaut in a field of glowing flowers, night sky, soft light",
    "old japanese street in autumn, falling leaves, anime style",
    "crystal cave with a calm lake, blue glow, highly detailed",
)

@Composable
internal fun PromptAssistantButton(
    prompt: String,
    onReplace: (String) -> Unit,
    onNegative: (String) -> Unit = {},
    onApply: (String) -> Unit,
) {
    if (!LocalContext.current.getSharedPreferences("assistant", Context.MODE_PRIVATE).getBoolean("enabled", true)) {
        if (RuTranslator.CYRILLIC.containsMatchIn(prompt)) {
            Button(onClick = { onReplace(RuTranslator.translate(prompt)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Быстрый перевод (словарь)")
            }
        }
        return
    }
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vision = remember { LocalVision(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { vision.stop() } }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Помощник промпта: стиль, поза, персонаж, фон")
        }
        if (RuTranslator.CYRILLIC.containsMatchIn(prompt)) {
            Button(onClick = { onReplace(RuTranslator.translate(prompt)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Быстрый перевод (словарь)")
            }
            OutlinedButton(
                enabled = !busy && vision.ready,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    error = ""
                    val source = prompt
                    scope.launch {
                        try {
                            val reply = withContext(Dispatchers.IO) {
                                vision.idea(
                                    "Translate this image prompt from Russian to English. Keep the meaning and order, " +
                                        "add nothing. Reply with the translation only: $source",
                                )
                            }
                            onReplace(reply)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: "Ошибка перевода"
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(if (vision.ready) "Точный перевод (ИИ, дольше)" else "Для точного перевода загрузите ИИ в помощнике") }
        }
        if (busy) VisionProgress(vision)
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    }
    if (open) {
        PromptAssistantDialog(
            current = prompt, onReplace = onReplace, onNegative = onNegative,
            onApply = onApply, onClose = { open = false },
        )
    }
}

@Composable
private fun PromptAssistantDialog(
    current: String,
    onReplace: (String) -> Unit,
    onNegative: (String) -> Unit,
    onApply: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vision = remember { LocalVision(context.applicationContext) }
    val tagger = remember { Tagger(context.applicationContext) }
    val prefs = remember { context.getSharedPreferences("prompt_assistant", Context.MODE_PRIVATE) }
    var texts by remember { mutableStateOf(SLOTS.associate { it.first to (prefs.getString(it.first, "") ?: "") }) }
    var notes by remember { mutableStateOf(emptyMap<String, String>()) }
    var photos by remember { mutableStateOf(emptyMap<String, Uri>()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(0) }
    var picking by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(0) }
    var saved by remember {
        mutableStateOf((prefs.getString("saved", "") ?: "").split('\n').filter { it.isNotBlank() })
    }

    fun store(list: List<String>) {
        saved = list
        prefs.edit().putString("saved", list.joinToString("\n")).apply()
    }

    fun combined(): String = SLOTS.map { texts[it.first].orEmpty().replace('\n', ' ').trim().trimEnd(',', '.') }
        .filter { it.isNotEmpty() }
        .joinToString(", ")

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
                withContext(Dispatchers.IO) {
                    when (picking) {
                        "onnx" -> tagger.import(uri, tagger.model)
                        "csv" -> tagger.import(uri, tagger.labels)
                        "mmproj" -> vision.import(uri, vision.projector)
                        else -> vision.import(uri, vision.model)
                    }
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { vision.stop() } }

    val ready = version >= 0 && vision.engineAvailable && vision.model.exists() && vision.projector.exists()
    val tagOk = version >= 0 && tagger.ready
    var engine by remember { mutableStateOf(prefs.getString("engine", "tagger") ?: "tagger") }
    // With only one of the two installed, that one is used.
    val useTagger = if (tagOk && ready) engine == "tagger" else tagOk
    var idea by remember { mutableStateOf(prefs.getString("idea", "") ?: "") }
    var ideaTags by remember { mutableStateOf(prefs.getString("ideaTags", "") ?: "") }
    var ideaNegative by remember { mutableStateOf(prefs.getString("ideaNegative", "") ?: "") }
    var asText by remember { mutableStateOf(prefs.getBoolean("asText", false)) }
    // The answer survives closing the dialog and restarting the app.
    LaunchedEffect(ideaTags, ideaNegative, asText) {
        prefs.edit().putString("ideaTags", ideaTags).putString("ideaNegative", ideaNegative)
            .putBoolean("asText", asText).apply()
    }
    LaunchedEffect(version) { withContext(Dispatchers.IO) { IdeaEngine.learn(tagger.labels) } }
    var editCurrent by remember { mutableStateOf(false) }

    fun show(result: Pair<String, String>) {
        ideaTags = result.first
        ideaNegative = result.second
    }

    Dialog(
        onDismissRequest = { if (busy == null) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Помощник", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vision.stop(); onClose() }) { Text("Закрыть") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Идея", "По фото", "Нейросети").forEachIndexed { index, label ->
                        if (tab == index) Button(onClick = { tab = index }, modifier = Modifier.weight(1f)) { Text(label, maxLines = 1) }
                        else TextButton(onClick = { tab = index }, modifier = Modifier.weight(1f)) { Text(label, maxLines = 1) }
                    }
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                busy?.let {
                    Text(it)
                    if (it.startsWith("Определяю")) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else VisionProgress(vision)
                }
                if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)

                    if (tab == 0) {
                Text("Идея", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = idea,
                    onValueChange = { idea = it; prefs.edit().putString("idea", it).apply() },
                    label = { Text("Идея или просьба: «добавь дождь», «без шляпы»") },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (current.isNotBlank()) {
                    val flip = { editCurrent = !editCurrent }
                    if (editCurrent) Button(onClick = flip) { Text("✓ Менять мой промпт") }
                    else OutlinedButton(onClick = flip) { Text("Менять мой промпт") }
                }
                Text("Слова в кавычках — это просьба к помощнику.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "Тегами", true to "Текстом").forEach { (value, label) ->
                        if (asText == value) Button(onClick = { asText = value }) { Text(label) }
                        else OutlinedButton(onClick = { asText = value }) { Text(label) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = busy == null && idea.isNotBlank(),
                        onClick = { editCurrent = false; show(IdeaEngine.quick(idea) to "") },
                    ) { Text("Быстро (только теги)") }
                    TextButton(
                        enabled = busy == null && idea.isNotBlank() && ready,
                        onClick = {
                            val source = idea
                            val text = asText
                            val request = IdeaEngine.request(source, text, if (editCurrent) current else "")
                            run("Придумываю…") {
                                val reply = withContext(Dispatchers.IO) { vision.idea(request) }
                                if (text) {
                                    val positive = reply
                                        .replace(Regex("^\\s*(positive|prompt)\\s*:", RegexOption.IGNORE_CASE), "")
                                        .split(Regex("negative( prompt)?\\s*:", RegexOption.IGNORE_CASE))[0]
                                        .trim()
                                    val frame = IdeaEngine.framing(source).joinToString(", ")
                                    show(listOf(frame, positive).filter { it.isNotEmpty() }.joinToString(", ") to "")
                                } else {
                                    val (positive, negative) = splitIdea(reply)
                                    show(IdeaEngine.clean(positive, source) to negative)
                                }
                            }
                        },
                    ) { Text("Через ИИ") }
                }
                if (ideaTags.isNotEmpty() || ideaNegative.isNotEmpty()) {
                    OutlinedTextField(
                        value = ideaTags, onValueChange = { ideaTags = it },
                        label = { Text("Промпт") }, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = ideaNegative, onValueChange = { ideaNegative = it },
                        label = { Text("Негативный промпт") }, modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = busy == null,
                        onClick = {
                            if (ideaTags.isNotBlank()) {
                                if (editCurrent) onReplace(ideaTags) else onApply(ideaTags)
                            }
                            if (ideaNegative.isNotBlank()) onNegative(ideaNegative)
                            onClose()
                        },
                    ) { Text("Применить") }
                }

                OutlinedButton(onClick = { setText("background", IDEAS.random()) }) { Text("Случайная идея") }
                OutlinedButton(
                    enabled = combined().isNotEmpty(),
                    onClick = { store((listOf(combined()) + saved).distinct().take(20)) },
                ) { Text("Сохранить набор") }
                saved.forEach { item ->
                    Row {
                        TextButton(enabled = busy == null, onClick = { onApply(item); onClose() }) {
                            Text(item.take(28))
                        }
                        TextButton(onClick = { store(saved - item) }) { Text("✕") }
                    }
                }

                    }
                    if (tab == 1) {
                Text("Кто описывает фото", style = MaterialTheme.typography.titleSmall)
                if (tagOk && ready) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("tagger" to "Теггер", "ai" to "ИИ").forEach { (value, label) ->
                            val pick = {
                                engine = value
                                prefs.edit().putString("engine", value).apply()
                            }
                            if (engine == value) Button(onClick = pick) { Text(label) }
                            else OutlinedButton(onClick = pick) { Text(label) }
                        }
                    }
                } else {
                    Text(if (tagOk) "Теггер" else if (ready) "ИИ" else "Ничего не загружено")
                }

                SLOTS.forEach { (key, title, instruction) ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            enabled = busy == null && photos.containsKey(key) && version >= 0 && (tagOk || ready),
                            onClick = {
                                val photo = photos.getValue(key)
                                val note = notes[key].orEmpty()
                                if (useTagger) {
                                    busy = "Определяю теги…"
                                    message = ""
                                    scope.launch {
                                        val started = System.currentTimeMillis()
                                        try {
                                            setText(key, withContext(Dispatchers.IO) { tagger.tags(photo, key) })
                                            message = "Готово за ${(System.currentTimeMillis() - started) / 100 / 10.0} с"
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            message = e.message ?: "Ошибка теггера"
                                        } finally {
                                            busy = null
                                        }
                                    }
                                } else {
                                    run("Описываю фото…") {
                                        setText(key, withContext(Dispatchers.IO) { vision.describe(photo, instruction, note) })
                                    }
                                }
                            },
                        ) { Text("Описать") }
                        TextButton(onClick = { setText(key, "") }) { Text("Очистить") }
                    }
                    }
                    }
                }

                    }
                    if (tab == 2) {
                Text("Быстрые теги по фото (WD14)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = busy == null, onClick = { picking = "onnx"; modelPicker.launch(arrayOf("*/*")) }) {
                        Text(if (version >= 0 && tagger.model.exists()) "model.onnx ✓" else "model.onnx")
                    }
                    TextButton(enabled = busy == null, onClick = { picking = "csv"; modelPicker.launch(arrayOf("*/*")) }) {
                        Text(if (version >= 0 && tagger.labels.exists()) "tags.csv ✓" else "tags.csv")
                    }
                }
                if (version >= 0 && (tagger.model.exists() || tagger.labels.exists())) {
                    TextButton(enabled = busy == null, onClick = { tagger.delete(); version++ }) {
                        Text("Удалить теггер", color = MaterialTheme.colorScheme.error)
                    }
                }
                Text("Медленная нейросеть (необязательно)", style = MaterialTheme.typography.titleSmall)
                if (!vision.engineAvailable) Text("Движок нейросети не вошёл в эту сборку.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = busy == null, onClick = { picking = "model"; modelPicker.launch(arrayOf("*/*")) }) {
                        Text(if (version >= 0 && vision.model.exists()) "Модель ✓" else "Модель")
                    }
                    TextButton(enabled = busy == null, onClick = { picking = "mmproj"; modelPicker.launch(arrayOf("*/*")) }) {
                        Text(if (version >= 0 && vision.projector.exists()) "mmproj ✓" else "mmproj")
                    }
                }
                if (version >= 0 && (vision.model.exists() || vision.projector.exists())) {
                    TextButton(
                        enabled = busy == null,
                        onClick = { vision.model.delete(); vision.projector.delete(); version++ },
                    ) { Text("Удалить нейросеть ИИ", color = MaterialTheme.colorScheme.error) }
                }
                    }
                }
                if (tab == 1) {
                    Button(
                        enabled = busy == null && combined().isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        onClick = {
                            val result = combined()
                            if (result.isNotEmpty()) onApply(RuTranslator.translate(result))
                            onClose()
                        },
                    ) { Text("Добавить в промпт") }
                }
            }
        }
    }
}
