package com.nomedia.gallery

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Supplies Coil with a single tuned [ImageLoader]: one shared memory cache, a disk cache
 * for decoded thumbnails/frames so scrolling does not re-decode videos, and the video
 * frame decoder registered once for the whole app.
 */
class NomediaApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder(this)
                    // Album covers are re-used constantly while scrolling back up a list, so
                    // keep as many as the app can comfortably hold.
                    .maxSizePercent(0.30)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("thumbnails"))
                    // Large enough that scrolling can come back to a cover without decoding it
                    // again; a small cache thrashes on libraries with hundreds of albums.
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            // Hush is offline: every image comes from a file or a MediaStore content URI, so
            // there is no network to watch for and nothing to fetch over it.
            .networkObserverEnabled(false)
            .build()
}
