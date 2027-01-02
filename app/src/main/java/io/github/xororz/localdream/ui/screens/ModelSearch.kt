package io.github.xororz.localdream.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private data class Found(val source: String, val id: String, val title: String, val info: String, val files: List<RemoteFile>?)

private data class RemoteFile(val name: String, val size: Long, val url: String, val sha256: String)

private data class Loading(val id: Long, val title: String, val status: Int, val done: Long, val total: Long)

private fun get(address: String): String {
    val connection = URL(address).openConnection() as HttpURLConnection
    connection.connectTimeout = 15000
    connection.readTimeout = 30000
    return try {
        check(connection.responseCode == 200) { "Сайт ответил ${connection.responseCode}" }
        connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

private fun searchHuggingFace(query: String): List<Found> {
    val list = JSONArray(get("https://huggingface.co/api/models?search=" + URLEncoder.encode(query, "UTF-8") + "&limit=15&sort=downloads&full=true"))
    return (0 until list.length()).map { index ->
        val item = list.getJSONObject(index)
        val id = item.getString("id")
        val tags = item.optJSONArray("tags") ?: JSONArray()
        val license = (0 until tags.length()).map { tags.getString(it) }
            .firstOrNull { it.startsWith("license:") }?.removePrefix("license:") ?: "не указана"
        val mature = (0 until tags.length()).any { tags.getString(it) == "not-for-all-audiences" }
        Found("Hugging Face", id, id, (if (mature) "18+ · " else "") + "загрузок ${item.optInt("downloads")} · лицензия $license", null)
    }
}

private fun huggingFaceFiles(id: String): List<RemoteFile> {
    val list = JSONArray(get("https://huggingface.co/api/models/$id/tree/main"))
    return (0 until list.length()).mapNotNull { index ->
        val item = list.getJSONObject(index)
        val path = item.getString("path")
        if (item.getString("type") != "file" || !supported(path)) return@mapNotNull null
        val hash = item.optJSONObject("lfs")?.optString("oid").orEmpty()
        RemoteFile(path, item.optLong("size"), "https://huggingface.co/$id/resolve/main/${Uri.encode(path, "/")}", hash)
    }
}

private fun searchModelScope(query: String): List<Found> {
    val root = JSONObject(get("https://www.modelscope.cn/openapi/v1/models?page_size=15&sort=downloads&search=" + URLEncoder.encode(query, "UTF-8")))
    val data = root.optJSONObject("data") ?: root.optJSONObject("Data") ?: root
    val list = data.optJSONArray("models") ?: data.optJSONArray("Models") ?: JSONArray()
    return (0 until list.length()).mapNotNull { index ->
        val item = list.getJSONObject(index)
        var id = item.optString("id")
        if ('/' !in id) id = item.optString("Path") + "/" + item.optString("Name")
        if (id.length < 3 || id.startsWith("/")) return@mapNotNull null
        val license = item.optString("license", item.optString("License")).ifEmpty { "не указана" }
        Found("ModelScope", id, id, "загрузок ${item.optInt("downloads", item.optInt("Downloads"))} · лицензия $license", null)
    }
}

private fun modelScopeFiles(id: String): List<RemoteFile> {
    val root = JSONObject(get("https://www.modelscope.cn/api/v1/models/$id/repo/files?Revision=master&Recursive=true"))
    val list = root.optJSONObject("Data")?.optJSONArray("Files") ?: JSONArray()
    return (0 until list.length()).mapNotNull { index ->
        val item = list.getJSONObject(index)
        val path = item.optString("Path")
        if (item.optString("Type") == "tree" || !supported(path)) return@mapNotNull null
        RemoteFile(path, item.optLong("Size"), "https://www.modelscope.cn/models/$id/resolve/master/${Uri.encode(path, "/")}", item.optString("Sha256"))
    }
}

private fun explicit(text: String) = listOf("nsfw", "not-for-all-audiences", "hentai", "porn").any { it in text.lowercase() }

private fun searchCivitai(query: String, adult: Boolean): List<Found> {
    // Since 2026 civitai.com is the safe-for-work site and civitai.red holds everything.
    val host = if (adult) "civitai.red" else "civitai.com"
    val root = JSONObject(get("https://$host/api/v1/models?limit=15&nsfw=$adult&query=" + URLEncoder.encode(query, "UTF-8")))
    val items = root.getJSONArray("items")
    return (0 until items.length()).map { index ->
        val item = items.getJSONObject(index)
        val version = item.optJSONArray("modelVersions")?.optJSONObject(0)
        val files = version?.optJSONArray("files") ?: JSONArray()
        val author = item.optJSONObject("creator")?.optString("username") ?: "?"
        Found(
            "Civitai", item.optString("id"), item.optString("name"),
            "${item.optString("type")} · ${version?.optString("baseModel").orEmpty()} · автор $author",
            (0 until files.length()).map { files.getJSONObject(it) }.map { file ->
                RemoteFile(
                    file.optString("name"), (file.optDouble("sizeKB", 0.0) * 1024).toLong(),
                    file.optString("downloadUrl"), file.optJSONObject("hashes")?.optString("SHA256").orEmpty(),
                )
            }.filter { supported(it.name) },
        )
    }
}

private fun supported(name: String) =
    listOf(".safetensors", ".gguf", ".zip", ".onnx", ".csv").any { name.lowercase().endsWith(it) }

private fun size(bytes: Long) =
    if (bytes >= 1L shl 30) String.format(java.util.Locale.US, "%.2f ГБ", bytes / 1073741824.0) else "${bytes shr 20} МБ"

private fun downloads(manager: DownloadManager): List<Loading> =
    manager.query(DownloadManager.Query())?.use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    Loading(
                        cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                        cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)).orEmpty(),
                        cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    ),
                )
            }
        }
    } ?: emptyList()

@Composable
internal fun ModelSearchRow() {
    var open by remember { mutableStateOf(false) }
    androidx.compose.material3.OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Поиск и загрузка моделей")
    }
    if (open) ModelSearchDialog { open = false }
}

@Composable
internal fun ModelSearchDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = remember { context.getSystemService(DownloadManager::class.java) }
    val hashes = remember { context.getSharedPreferences("model_hashes", Context.MODE_PRIVATE) }
    var query by remember { mutableStateOf("") }
    var adult by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Found>>(emptyList()) }
    var files by remember { mutableStateOf<Map<String, List<RemoteFile>>>(emptyMap()) }
    var message by remember { mutableStateOf("") }
    var npu by remember { mutableStateOf(true) }
    val soc = remember { if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else "" }
    val ram = remember {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
        info.totalMem / 1073741824.0
    }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf<List<Loading>>(emptyList()) }

    LaunchedEffect(Unit) {
        while (true) {
            loading = withContext(Dispatchers.IO) { downloads(manager) }
            delay(1000)
        }
    }

    fun work(block: suspend () -> Unit) {
        busy = true
        message = ""
        scope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Ошибка сети"
            } finally {
                busy = false
            }
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onClose) { Text("← Назад") }
                OutlinedTextField(query, { query = it }, label = { Text("Название модели") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && query.isNotBlank(),
                        onClick = {
                            work {
                                val answers = withContext(Dispatchers.IO) {
                                    listOf(
                                        "Hugging Face" to runCatching { searchHuggingFace(query) },
                                        "Civitai" to runCatching { searchCivitai(query, adult) },
                                        "ModelScope" to runCatching { searchModelScope(query) },
                                    )
                                }
                                results = answers.flatMap { it.second.getOrDefault(emptyList()) }
                                    .filter { adult || (!explicit(it.title) && !it.info.startsWith("18+")) }
                                message = answers.mapNotNull { (site, result) ->
                                    result.exceptionOrNull()?.let { "$site: ${it.message}" }
                                }.joinToString("\n").ifEmpty { if (results.isEmpty()) "Ничего не найдено" else "" }
                            }
                        },
                    ) { Text("Искать") }
                    val flip = { adult = !adult }
                    if (adult) Button(onClick = flip) { Text("✓ Без цензуры") }
                    else OutlinedButton(onClick = flip) { Text("Без цензуры") }
                }
                Text("Запрос уходит на Hugging Face, Civitai и ModelScope. Промпты и фото не отправляются.", style = MaterialTheme.typography.bodySmall)
                val npuFlip = { npu = !npu }
                if (npu) Button(onClick = npuFlip) { Text("✓ Только файлы для NPU (zip)") }
                else OutlinedButton(onClick = npuFlip) { Text("Только файлы для NPU (zip)") }

                Text("Рекомендации для вашего телефона", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${soc.ifEmpty { "процессор не определён" }} · ${ram.toInt() + 1} ГБ. Оценка по характеристикам, не замерено.",
                    style = MaterialTheme.typography.bodySmall,
                )
                val strong = soc.startsWith("SM8650") || soc.startsWith("SM8750") || soc.startsWith("SM8850")
                Text(
                    if (adult) "Режим без цензуры: модели, умеющие 18+."
                    else "Режим с цензурой: обычные модели, явное в поиске скрыто. Полной гарантии нет.",
                    style = MaterialTheme.typography.bodySmall,
                )
                val ideas = buildList {
                    if (strong) {
                        if (adult) {
                            add("WAI Illustrious, аниме · SDXL NPU" to "illustrious sdxl qnn")
                            add("CyberRealistic, реализм · SDXL NPU" to "cyberrealistic sdxl qnn")
                            add("Pony, персонажи и стили · SDXL" to "pony sdxl qnn")
                        } else {
                            add("SDXL Base, универсальная · NPU" to "sdxl base qnn")
                            add("Animagine XL, аниме · SDXL" to "animagine xl qnn")
                        }
                    }
                    if (soc.startsWith("SM")) {
                        if (adult) add("ChilloutMix, реализм · SD 1.5 NPU, быстрая" to "chilloutmix qnn")
                        else add("QteaMix, милый чиби-стиль · SD 1.5 NPU, быстрая" to "qteamix qnn")
                    } else {
                        add("SD 1.5 на CPU (без NPU Qualcomm)" to "stable diffusion 1.5 safetensors")
                    }
                }
                ideas.forEach { (label, search) ->
                    TextButton(onClick = {
                        query = search
                        npu = search.contains("qnn")
                        message = "Нажмите «Искать»"
                    }) { Text(label) }
                }
                val browser = androidx.compose.ui.platform.LocalUriHandler.current
                Text("Сайты без открытого поиска, откроются в браузере:", style = MaterialTheme.typography.bodySmall)
                Row {
                    listOf("Tensor.Art" to "https://tensor.art", "SeaArt" to "https://www.seaart.ai", "LibLib" to "https://www.liblib.art").forEach { (name, url) ->
                        TextButton(onClick = { browser.openUri(url) }) { Text(name) }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)

                if (loading.isNotEmpty()) Text("Загрузки (Download/DreamForge)", style = MaterialTheme.typography.titleMedium)
                loading.forEach { item ->
                    val state = when (item.status) {
                        DownloadManager.STATUS_SUCCESSFUL -> "готово"
                        DownloadManager.STATUS_FAILED -> "ошибка (возможно, сайт требует вход)"
                        DownloadManager.STATUS_PAUSED -> "ждёт сеть"
                        else -> "качается"
                    }
                    Text("${item.title}: $state ${size(item.done)}" + if (item.total > 0) " из ${size(item.total)}" else "")
                    if (item.total > 0 && item.status != DownloadManager.STATUS_SUCCESSFUL) {
                        LinearProgressIndicator(progress = { item.done.toFloat() / item.total }, modifier = Modifier.fillMaxWidth())
                    }
                    Row {
                        val expected = hashes.getString(item.id.toString(), "").orEmpty()
                        if (item.status == DownloadManager.STATUS_SUCCESSFUL && expected.isNotEmpty()) {
                            TextButton(enabled = !busy, onClick = {
                                work {
                                    val actual = withContext(Dispatchers.IO) {
                                        val digest = MessageDigest.getInstance("SHA-256")
                                        android.os.ParcelFileDescriptor.AutoCloseInputStream(manager.openDownloadedFile(item.id)).use { input ->
                                            val buffer = ByteArray(1 shl 20)
                                            while (true) {
                                                val count = input.read(buffer)
                                                if (count < 0) break
                                                digest.update(buffer, 0, count)
                                            }
                                        }
                                        digest.digest().joinToString("") { "%02x".format(it) }
                                    }
                                    message = if (actual.equals(expected, ignoreCase = true)) "SHA-256 совпал: ${item.title}" else "SHA-256 НЕ совпал, удалите файл: ${item.title}"
                                }
                            }) { Text("Проверить SHA-256") }
                        }
                        if (item.status == DownloadManager.STATUS_SUCCESSFUL) {
                            Text("Импортируйте файл обычной кнопкой добавления модели.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            TextButton(onClick = { manager.remove(item.id) }) { Text("Отменить и удалить") }
                        }
                    }
                }

                results.forEach { found ->
                    Text(found.title, style = MaterialTheme.typography.titleMedium)
                    Text("${found.source} · ${found.info}", style = MaterialTheme.typography.bodySmall)
                    val key = found.source + found.id
                    val list = found.files ?: files[key]
                    if (list == null) {
                        TextButton(enabled = !busy, onClick = {
                            work {
                                files = files + (key to withContext(Dispatchers.IO) {
                                    if (found.source == "ModelScope") modelScopeFiles(found.id) else huggingFaceFiles(found.id)
                                })
                            }
                        }) { Text("Показать файлы") }
                    } else {
                        val shown = if (npu) list.filter { it.name.lowercase().endsWith(".zip") } else list
                        if (shown.isEmpty()) Text("Подходящих файлов нет")
                        shown.forEach { file ->
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    try {
                                        val name = file.name.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_")
                                        val request = DownloadManager.Request(Uri.parse(file.url))
                                            .setTitle(name)
                                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "DreamForge/$name")
                                        val id = manager.enqueue(request)
                                        hashes.edit().putString(id.toString(), file.sha256).apply()
                                        message = "Загрузка добавлена, список вверху"
                                    } catch (e: Exception) {
                                        message = e.message ?: "Не удалось начать загрузку"
                                    }
                                },
                            ) { Text("Скачать ${file.name} · ${size(file.size)}") }
                        }
                    }
                }
            }
        }
    }
}
