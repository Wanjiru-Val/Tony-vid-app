package com.tonyvid.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import com.tonyvid.core.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Loads small frames for the timeline filmstrip, with a memory cache. */
class ThumbnailLoader(private val context: Context) {

    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    // One retriever at a time keeps decoder use modest while the editor is also playing video.
    private val mutex = Mutex()
    // A few open retrievers, so switching between clips doesn't reopen files each time.
    private val retrievers = object : LinkedHashMap<String, MediaMetadataRetriever>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MediaMetadataRetriever>): Boolean =
            (size > 3).also { if (it) eldest.value.release() }
    }

    /** [timeUs] is rounded to the nearest half second so nearby requests share a frame. */
    suspend fun load(uri: String, type: MediaType, timeUs: Long, heightPx: Int): Bitmap? {
        val roundedUs = if (type == MediaType.IMAGE) 0 else (timeUs / 500_000) * 500_000
        val key = "$uri@$roundedUs@$heightPx"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                cache.get(key) ?: runCatching { decode(uri, type, roundedUs, heightPx) }.getOrNull()?.also { cache.put(key, it) }
            }
        }
    }

    private fun decode(uri: String, type: MediaType, timeUs: Long, heightPx: Int): Bitmap? = when (type) {
        MediaType.IMAGE -> ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, Uri.parse(uri))) { decoder, info, _ ->
            val scale = heightPx.toFloat() / info.size.height
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), heightPx)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }

        MediaType.VIDEO -> {
            val r = retrieverFor(uri)
            val frame = r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            frame?.let {
                val scale = heightPx.toFloat() / it.height
                Bitmap.createScaledBitmap(it, (it.width * scale).toInt().coerceAtLeast(1), heightPx, true).also { scaled ->
                    if (scaled !== it) it.recycle()
                }
            }
        }

        MediaType.AUDIO -> null
    }

    private fun retrieverFor(uri: String): MediaMetadataRetriever =
        retrievers.getOrPut(uri) { MediaMetadataRetriever().apply { setDataSource(context, Uri.parse(uri)) } }

    /** Waits for any frame being read, so a retriever is never released while in use. */
    fun release() {
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            mutex.withLock {
                retrievers.values.forEach { it.release() }
                retrievers.clear()
                cache.evictAll()
            }
        }
    }
}
