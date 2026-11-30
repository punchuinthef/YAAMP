package com.punchuinthef.yaamp.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object ArtworkLoader {
    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val missing = LruCache<String, Boolean>(2048)
    private val mutex = Mutex()

    suspend fun load(context: Context, uri: Uri, size: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$uri:$size"
        mutex.withLock {
            cache.get(key)?.let { return@withLock it }
            if (missing.get(key) == true) return@withLock null
            val bitmap = try {
                val retriever = MediaMetadataRetriever()
                val bytes = try {
                    retriever.setDataSource(context, uri)
                    retriever.embeddedPicture
                } finally { retriever.release() }
                bytes?.let {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(it, 0, it.size, bounds)
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > size * 2) sample *= 2
                    val decoded = BitmapFactory.decodeByteArray(it, 0, it.size,
                        BitmapFactory.Options().apply { inSampleSize = sample })
                    decoded?.let { image ->
                        val scale = minOf(1f, size.toFloat() / maxOf(image.width, image.height))
                        if (scale == 1f) image else Bitmap.createScaledBitmap(image,
                            (image.width * scale).toInt().coerceAtLeast(1),
                            (image.height * scale).toInt().coerceAtLeast(1), true)
                    }
                }
            } catch (_: Exception) { null }
            if (bitmap != null) cache.put(key, bitmap) else missing.put(key, true)
            bitmap
        }
    }
}
