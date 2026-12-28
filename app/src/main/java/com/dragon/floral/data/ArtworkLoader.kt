package com.dragon.floral.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** Loads artwork from the song pack first, then from the audio file's embedded picture. */
object ArtworkLoader {

    private val bitmapCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val bytesCache = object : LruCache<String, ByteArray>(10 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }

    private val noArtwork: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    fun cachedBitmap(track: Track, sizePx: Int): Bitmap? =
        bitmapCache.get(cacheKey(track, sizePx))

    fun cachedBytes(track: Track): ByteArray? = bytesCache.get(bytesKey(track))

    suspend fun loadBitmap(context: Context, track: Track, sizePx: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = cacheKey(track, sizePx)
            bitmapCache.get(key)?.let { return@withContext it }
            if (key in noArtwork) return@withContext null

            val bytes = loadPackArtwork(track) ?: loadEmbeddedArtwork(context, track)
            val bitmap = bytes?.let { decodeSampled(it, sizePx) }
            if (bitmap != null) {
                bitmapCache.put(key, bitmap)
            } else {
                noArtwork.add(key)
            }
            bitmap
        }

    suspend fun loadBytes(context: Context, track: Track): ByteArray? =
        withContext(Dispatchers.IO) {
            bytesCache.get(bytesKey(track))?.let { return@withContext it }
            val bitmap = loadBitmap(context, track, 768) ?: return@withContext null
            val stream = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)) return@withContext null
            val bytes = stream.toByteArray()
            bytesCache.put(bytesKey(track), bytes)
            bytes
        }

    private fun cacheKey(track: Track, sizePx: Int) = "${track.key}#${track.artworkStamp}@$sizePx"
    private fun bytesKey(track: Track) = "${track.key}#${track.artworkStamp}"

    private fun loadPackArtwork(track: Track): ByteArray? {
        val path = track.directPath ?: return null
        return TrackPackage.readArtwork(File(path))
    }

    private fun loadEmbeddedArtwork(context: Context, track: Track): ByteArray? {
        if (track.key.endsWith(".opus", ignoreCase = true)) {
            OpusMetadataReader.readPicture(context, track.uri)?.let { return it }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            try {
                retriever.setDataSource(context, track.uri)
            } catch (_: Exception) {
                val path = track.directPath ?: return null
                retriever.setDataSource(path)
            }
            retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeSampled(bytes: ByteArray, maxSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxSize || bounds.outHeight / (sample * 2) >= maxSize) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null
        val largest = maxOf(decoded.width, decoded.height)
        if (largest <= maxSize) return decoded
        val scale = maxSize.toFloat() / largest
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }
}
