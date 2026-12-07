package com.example.musica

import android.content.Context
import android.provider.MediaStore

/** Busca todas las canciones guardadas en el teléfono usando MediaStore. */
object MusicScanner {

    fun loadSongs(context: Context): List<Song> {
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
        )
        // Solo música (excluye tonos, alarmas y notas de voz) de más de 10 segundos.
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
            "${MediaStore.Audio.Media.DURATION} >= ?"
        val args = arrayOf("10000")
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = mutableListOf<Song>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection, selection, args, sortOrder,
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

            while (c.moveToNext()) {
                val artist = c.getString(artistCol)
                songs += Song(
                    id = c.getLong(idCol),
                    title = c.getString(titleCol) ?: "?",
                    artist = artist?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                    album = c.getString(albumCol),
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durationCol),
                )
            }
        }
        return songs
    }
}
