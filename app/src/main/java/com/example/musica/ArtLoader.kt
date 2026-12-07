package com.example.musica

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.Dimension
import java.io.IOException

/**
 * Saca la portada de una canción. Primero la que Android tiene guardada,
 * y si no hay, la imagen que viene dentro del archivo (MP3, M4A, FLAC…).
 */
object ArtLoader {

    fun load(context: Context, songUri: Uri, sizePx: Int): Bitmap? {
        // 1) Imagen que tú elegiste
        songId(songUri)?.let { CoverStore.file(CoverStore.songKey(it)) }?.let { f ->
            runCatching { decodeSampled(f.readBytes(), sizePx) }.getOrNull()?.let { return it }
        }
        // 2) Portada que trae el archivo
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                return context.contentResolver.loadThumbnail(songUri, Size(sizePx, sizePx), null)
            }
        }
        return runCatching { fromEmbedded(context, songUri, sizePx) }.getOrNull()
    }

    private fun fromEmbedded(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val bytes = retriever.embeddedPicture ?: return null
            return decodeSampled(bytes, sizePx)
        } finally {
            retriever.release()
        }
    }

    fun songId(uri: Uri): Long? = runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf { it >= 0 }

    private fun decodeSampled(bytes: ByteArray, sizePx: Int): Bitmap? {
        run {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= sizePx && bounds.outHeight / (sample * 2) >= sizePx) {
                sample *= 2
            }
            return BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }
    }
}

/** Lo que se le pide a Coil: "la portada de esta canción". */
data class SongArt(val songUri: Uri)

class SongArtFetcher(private val data: SongArt, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val px = (options.size.width as? Dimension.Pixels)?.px ?: 512
        val bitmap = ArtLoader.load(options.context, data.songUri, px.coerceIn(96, 1024))
            ?: throw IOException("Sin portada")
        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<SongArt> {
        override fun create(data: SongArt, options: Options, imageLoader: ImageLoader) =
            SongArtFetcher(data, options)
    }
}

class SongArtKeyer : Keyer<SongArt> {
    override fun key(data: SongArt, options: Options): String {
        val v = ArtLoader.songId(data.songUri)?.let { CoverStore.version(CoverStore.songKey(it)) } ?: 0
        return "songart:${data.songUri}:$v"
    }
}
