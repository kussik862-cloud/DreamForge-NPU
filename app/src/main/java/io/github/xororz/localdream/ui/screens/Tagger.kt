package io.github.xororz.localdream.ui.screens

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import java.io.File
import java.nio.FloatBuffer

/** WD14 image tagger (Danbooru tags), fully on device. Files: model.onnx and selected_tags.csv. */
internal class Tagger(private val context: Context) {
    private val dir = File(context.filesDir, "tagger").apply { mkdirs() }
    val model = File(dir, "model.onnx")
    val labels = File(dir, "selected_tags.csv")
    val ready: Boolean get() = model.exists() && labels.exists()

    fun delete() {
        synchronized(LOCK) {
            session?.close()
            session = null
        }
        model.delete()
        labels.delete()
    }

    fun import(uri: Uri, target: File) {
        synchronized(LOCK) {
            session?.close()
            session = null
        }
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

    /** [slot] is style, pose, character or background. */
    fun tags(image: Uri, slot: String): String = synchronized(LOCK) {
        val environment = OrtEnvironment.getEnvironment()
        val active = session ?: OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(4)
            environment.createSession(model.absolutePath, options)
        }.also { session = it }
        val pixels = load(image)
        val scores: FloatArray = OnnxTensor.createTensor(
            environment, FloatBuffer.wrap(pixels), longArrayOf(1, SIZE.toLong(), SIZE.toLong(), 3),
        ).use { tensor ->
            active.run(mapOf(active.inputNames.first() to tensor)).use { result ->
                (result[0].value as Array<*>)[0] as FloatArray
            }
        }
        val rows = labels.readLines().drop(1)
        check(rows.size == scores.size) { "Файл тегов не подходит к этой модели" }
        val found = rows.indices.mapNotNull { i ->
            val cells = rows[i].split(',')
            val category = cells[2].toInt()
            val score = scores[i]
            val keep = (category == 0 && score >= 0.3f) || (category == 4 && score >= 0.75f)
            if (keep && belongs(cells[1], category, slot)) cells[1] to score else null
        }.sortedByDescending { it.second }.take(30)
        check(found.isNotEmpty()) { "Подходящих тегов на этом фото не найдено" }
        found.joinToString(", ") { it.first.replace('_', ' ').replace("(", "\\(").replace(")", "\\)") }
    }

    private fun belongs(tag: String, category: Int, slot: String): Boolean {
        val pose = POSE.any { it in tag }
        val place = PLACE.any { it in tag }
        val style = STYLE.any { it in tag }
        return when (slot) {
            "pose" -> pose && !place
            "background" -> place
            "style" -> style
            else -> category == 4 || (!pose && !place && !style)
        }
    }

    private fun load(image: Uri): FloatArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(image)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > SIZE * 2) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val source = context.contentResolver.openInputStream(image)!!.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("Не удалось прочитать фото")
        val square = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val scale = SIZE.toFloat() / maxOf(source.width, source.height)
        val w = source.width * scale
        val h = source.height * scale
        Canvas(square).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, null, RectF((SIZE - w) / 2, (SIZE - h) / 2, (SIZE + w) / 2, (SIZE + h) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        }
        val argb = IntArray(SIZE * SIZE)
        square.getPixels(argb, 0, SIZE, 0, 0, SIZE, SIZE)
        val out = FloatArray(SIZE * SIZE * 3)
        for (i in argb.indices) {
            out[i * 3] = Color.blue(argb[i]).toFloat()
            out[i * 3 + 1] = Color.green(argb[i]).toFloat()
            out[i * 3 + 2] = Color.red(argb[i]).toFloat()
        }
        return out
    }

    private companion object {
        const val SIZE = 448
        val LOCK = Any()
        var session: OrtSession? = null
        val POSE = listOf("standing", "sitting", "lying", "kneeling", "squatting", "walking", "running", "jumping", "pose", "arm", "hand", "leg", "looking", "from ", "from_", "leaning", "holding", "head_tilt", "full_body", "upper_body", "cowboy_shot", "close-up", "portrait", "turned")
        val PLACE = listOf("background", "outdoors", "indoors", "sky", "cloud", "tree", "forest", "mountain", "water", "ocean", "beach", "city", "street", "building", "room", "window", "night", "day", "sunset", "scenery", "grass", "flower_field", "snow", "rain", "moon", "star_", "bed", "chair", "table", "architecture")
        val STYLE = listOf("style", "sketch", "monochrome", "greyscale", "lineart", "painting", "watercolor", "traditional_media", "realistic", "3d", "pixel_art", "comic", "flat_color", "lighting", "shadow", "colorful", "pastel", "retro", "screencap", "chibi", "depth_of_field", "blurry", "film_grain", "backlighting", "limited_palette", "gradient", "silhouette")
    }
}
