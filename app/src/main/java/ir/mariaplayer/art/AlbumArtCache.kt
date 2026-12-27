package ir.mariaplayer.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * PR-L56: Album art cache — memory LruCache + disk cache, 256px max.
 * Uses loadThumbnail on API 29+, MediaMetadataRetriever fallback for 26-28.
 */
object AlbumArtCache {

    private const val SIZE_PX = 160
    private const val MEMORY_ITEMS = 72

    private val memory = object : LruCache<Long, Bitmap>(MEMORY_ITEMS) {
        override fun sizeOf(key: Long, value: Bitmap): Int = 1
    }

    suspend fun get(context: Context, trackId: Long, uriString: String): Bitmap? {
        memory.get(trackId)?.let { return it }
        return withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "covers").also { it.mkdirs() }
            val disk = File(dir, "$trackId.jpg")

            if (disk.exists()) {
                val cached = BitmapFactory.decodeFile(disk.absolutePath)
                if (cached != null) {
                    memory.put(trackId, cached)
                    return@withContext cached
                }
            }

            val bmp = extract(context, Uri.parse(uriString)) ?: return@withContext null
            runCatching {
                disk.outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
            }
            memory.put(trackId, bmp)
            bmp
        }
    }

    fun peek(trackId: Long): Bitmap? = memory.get(trackId)

    fun clear(context: Context) {
        memory.evictAll()
        runCatching { File(context.cacheDir, "covers").deleteRecursively() }
    }

    private fun extract(context: Context, uri: Uri): Bitmap? = runCatching {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme == "http" || scheme == "https") {
            return@runCatching extractFromHttpImage(uri.toString())
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, Size(SIZE_PX, SIZE_PX), null)
        } else {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(context, uri)
                val raw = mmr.embeddedPicture ?: return@runCatching null
                decodeScaledBitmap(raw)
            } finally {
                runCatching { mmr.release() }
            }
        }
    }.getOrNull()

    private fun extractFromHttpImage(imageUrl: String): Bitmap? {
        var conn: java.net.HttpURLConnection? = null
        return try {
            val url = java.net.URL(imageUrl)
            conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 7_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MariaPlayer/1.0")
            }
            if (conn.responseCode !in 200..299) return null
            val contentType = conn.contentType?.lowercase().orEmpty()
            if (contentType.startsWith("audio/") || contentType.startsWith("text/html")) return null
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > 2_000_000) return null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            decodeScaledBitmap(bytes)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodeScaledBitmap(raw: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > SIZE_PX * 2 || bounds.outHeight / sample > SIZE_PX * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val original = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts) ?: return null
        return if (original.width <= SIZE_PX && original.height <= SIZE_PX) {
            original
        } else {
            val ratio = minOf(SIZE_PX.toFloat() / original.width, SIZE_PX.toFloat() / original.height)
            val w = (original.width * ratio).toInt().coerceAtLeast(1)
            val h = (original.height * ratio).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(original, w, h, true)
            if (scaled !== original) original.recycle()
            scaled
        }
    }
}
