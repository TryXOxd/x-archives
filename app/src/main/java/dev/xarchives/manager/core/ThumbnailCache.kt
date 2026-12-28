package dev.xarchives.manager.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Memory-safe LRU bitmap cache for buttery 120 FPS scrolling over real photos,
 * video frame previews, and embedded MP3/FLAC album artwork.
 */
object ThumbnailCache {
    private val maxKb = (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceAtLeast(8 * 1024)
    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    suspend fun getThumbnail(file: File, targetPx: Int = 144): Bitmap? = withContext(Dispatchers.IO) {
        val key = "${file.absolutePath}@${file.lastModified()}@$targetPx"
        cache.get(key)?.let { return@withContext it }

        val ext = file.extension.lowercase()
        val bmp = runCatching {
            when (ext) {
                "jpg", "jpeg", "png", "webp", "gif", "bmp" -> decodeSampled(file, targetPx)
                "mp4", "mkv", "mov", "webm", "3gp" -> extractVideoFrame(file, targetPx)
                "mp3", "flac", "m4a", "ogg", "wav" -> extractAlbumArt(file, targetPx)
                else -> null
            }
        }.getOrNull()

        if (bmp != null) cache.put(key, bmp)
        bmp
    }

    private fun decodeSampled(file: File, reqPx: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var sample = 1
        while ((opts.outWidth / sample) > reqPx * 2 && (opts.outHeight / sample) > reqPx * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun extractVideoFrame(file: File, reqPx: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            val frame = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.frameAtTime
            frame?.let {
                val scale = reqPx.toFloat() / it.width.coerceAtLeast(it.height).coerceAtLeast(1)
                if (scale < 1f) Bitmap.createScaledBitmap(it, (it.width * scale).toInt().coerceAtLeast(1), (it.height * scale).toInt().coerceAtLeast(1), true)
                else it
            }
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun extractAlbumArt(file: File, reqPx: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            val bytes = mmr.embeddedPicture ?: return null
            val opts = BitmapFactory.Options().apply { inSampleSize = 2; inPreferredConfig = Bitmap.Config.RGB_565 }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val scale = reqPx.toFloat() / raw.width.coerceAtLeast(raw.height).coerceAtLeast(1)
            if (scale < 1f) Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
            else raw
        } finally {
            runCatching { mmr.release() }
        }
    }
}
