package app.pocketkoan.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes and caches small image previews for the chat. */
object Thumbnails {

    /**
     * Small bitmap for a file on disk, or null when it is not an image or cannot be read.
     * Decoding runs on [Dispatchers.IO]; cache access stays on the calling (main) thread.
     */
    suspend fun load(file: File, sizePx: Int): Bitmap? {
        cached(file, sizePx)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) { decode(file, sizePx) } ?: return null
        Cache.put(key(file, sizePx), bitmap)
        return bitmap
    }

    /** Recycles nothing the caller owns; caches up to 64 bitmaps by path+size. */
    fun cached(file: File, sizePx: Int): Bitmap? = Cache.get(key(file, sizePx))

    /** Drops every cached thumbnail; the bitmaps are not recycled. */
    fun clear() = Cache.clear()

    /**
     * Largest power of two that still decodes both sides above [target], so the result
     * stays between [target] and roughly twice it. Pure, testable.
     */
    internal fun sampleSize(width: Int, height: Int, target: Int): Int {
        if (target <= 0) return 1
        val halfWidth = width / 2
        val halfHeight = height / 2
        var sample = 1
        while (halfWidth / sample > target && halfHeight / sample > target) sample *= 2
        return sample
    }

    private fun key(file: File, sizePx: Int): String = "${file.absolutePath}:$sizePx"

    private fun decode(file: File, sizePx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, sizePx)
        }
        BitmapFactory.decodeFile(file.absolutePath, options)
    }.getOrNull()

    /** Main-thread only. [LruCache] counts entries because its default sizeOf is 1. */
    private object Cache {
        private const val MAX_ENTRIES = 64
        private val bitmaps = LruCache<String, Bitmap>(MAX_ENTRIES)

        fun get(key: String): Bitmap? = bitmaps.get(key)

        fun put(key: String, bitmap: Bitmap) {
            bitmaps.put(key, bitmap)
        }

        fun clear() {
            bitmaps.evictAll()
        }
    }
}
