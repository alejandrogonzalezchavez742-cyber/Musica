package com.example.musica

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory

class MusicaApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Library.init(this)
        CoverStore.init(this)
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components {
            add(SongArtFetcher.Factory())
            add(SongArtKeyer())
        }
        .crossfade(true)
        .build()
}
