package com.example.musica

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Imágenes que tú eliges de la galería para tus canciones y listas. */
object CoverStore {

    private lateinit var dir: File
    private val versions = ConcurrentHashMap<String, Long>()

    /** Cambia cada vez que se pone o se quita una imagen, para redibujar. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    fun songKey(songId: Long) = "song_$songId"
    fun playlistKey(playlistId: Long) = "playlist_$playlistId"

    fun init(context: Context) {
        dir = File(context.filesDir, "covers").apply { mkdirs() }
        dir.listFiles()?.forEach { versions[it.nameWithoutExtension] = it.lastModified() }
    }

    fun file(key: String): File? = if (versions.containsKey(key)) File(dir, "$key.jpg") else null
    fun version(key: String): Long = versions[key] ?: 0L
    fun has(key: String) = versions.containsKey(key)

    /** Copia la imagen elegida (reducida a 1024 px) dentro de la app. */
    suspend fun set(context: Context, key: String, source: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = decode(context, source, 1024) ?: return@runCatching false
            val tmp = File(dir, "$key.tmp")
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            val target = File(dir, "$key.jpg")
            target.delete()
            tmp.renameTo(target)
            versions[key] = System.currentTimeMillis()
            _changes.value++
            true
        }.getOrDefault(false)
    }

    fun remove(key: String) {
        if (versions.remove(key) != null) {
            File(dir, "$key.jpg").delete()
            _changes.value++
        }
    }

    private fun decode(context: Context, uri: Uri, max: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = minOf(1f, max.toFloat() / maxOf(w, h))
                decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }
}
