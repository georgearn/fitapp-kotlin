package com.example.fitapp

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.fitapp.data.BodyMapping
import com.example.fitapp.data.ExerciseCatalog

class FitAppApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        ExerciseCatalog.initialize(this)
        BodyMapping.initialize(this)
        coil.Coil.setImageLoader(this)
    }

    override fun newImageLoader(): ImageLoader {
        // Default ImageLoader for all preview cards, thumbnails and lists:
        // Decodes only static first frames (NO animated GifDecoder or ImageDecoderDecoder)
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizePercent(0.05)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }
}
