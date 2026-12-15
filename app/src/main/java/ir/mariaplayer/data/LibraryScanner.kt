package ir.mariaplayer.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

object LibraryScanner {

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "m4a", "aac", "ogg", "opus", "wav", "alac", "wma", "aiff", "oga",
    )

    fun hasAudioPermission(context: Context): Boolean {
        val perm = requiredPermission()
        return ContextCompat.checkSelfPermission(context, perm) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_AUDIO
        else
            Manifest.permission.READ_EXTERNAL_STORAGE

    suspend fun nudgeRecentDownloadsMediaScanner(
        context: Context,
        knownFilenames: Set<String>,
    ) = withContext(Dispatchers.IO) {
        if (!hasAudioPermission(context)) return@withContext
        val nowMs = System.currentTimeMillis()
        val recentCutoffMs = nowMs - 30L * 60_000L
        val dirs = listOfNotNull(
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            @Suppress("DEPRECATION")
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
        )
        val candidates = ArrayList<String>()
        fun collectDir(dir: File, depth: Int) {
            if (candidates.size >= 40) return
            val children = try {
                dir.listFiles()
            } catch (_: SecurityException) {
                null
            } ?: return
            for (f in children) {
                if (candidates.size >= 40) break
                if (f.isDirectory && depth < 1) {
                    collectDir(f, depth + 1)
                } else if (f.isFile && f.length() > 8_192L && f.lastModified() >= recentCutoffMs) {
                    val ext = f.extension.lowercase()
                    if (ext in AUDIO_EXTENSIONS && f.name !in knownFilenames) {
                        candidates += f.absolutePath
                    }
                }
            }
        }
        for (d in dirs) {
            if (d.exists() && d.isDirectory) collectDir(d, 0)
        }
        if (candidates.isEmpty()) return@withContext
        withTimeoutOrNull(1_500L) {
            suspendCancellableCoroutine<Unit> { cont ->
                val remaining = AtomicInteger(candidates.size)
                MediaScannerConnection.scanFile(
                    context.applicationContext,
                    candidates.toTypedArray(),
                    null,
                ) { _, _ ->
                    if (remaining.decrementAndGet() <= 0 && cont.isActive) {
                        cont.resume(Unit)
                    }
                }
            }
        }
    }

    suspend fun scan(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val collection: Uri = if (Build.VERSION.SDK_INT >= 29)
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

        val base = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
        )
        if (Build.VERSION.SDK_INT >= 30) {
            base += MediaStore.Audio.Media.BITRATE
            base += MediaStore.Audio.Media.GENRE
        }
        val pathCol = if (Build.VERSION.SDK_INT >= 29)
            MediaStore.Audio.Media.RELATIVE_PATH
        else
            @Suppress("DEPRECATION") MediaStore.Audio.Media.DATA
        base += pathCol
        val projection = base.toTypedArray()

        val musicOrAudio = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR (" +
            "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
            "${MediaStore.Audio.Media.IS_ALARM} = 0 AND " +
            "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
            "(${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%' OR ${MediaStore.Audio.Media.MIME_TYPE} = 'application/ogg') AND " +
            "${MediaStore.Audio.Media.DURATION} >= 15000))"
        val selection = if (Build.VERSION.SDK_INT >= 29) {
            "$musicOrAudio AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
        } else {
            musicOrAudio
        }
        val sort = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val out = ArrayList<Track>()
        context.contentResolver.query(collection, projection, selection, null, sort)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val nameCol = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeCol = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val dateCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val mimeCol = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val yearCol = c.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val trackCol = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val bitrateCol = if (Build.VERSION.SDK_INT >= 30) {
                c.getColumnIndex(MediaStore.Audio.Media.BITRATE)
            } else -1
            val genreCol = if (Build.VERSION.SDK_INT >= 30) {
                c.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else -1
            val pCol = c.getColumnIndex(pathCol)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val uri = ContentUris.withAppendedId(collection, id)
                val raw = if (pCol >= 0) c.getString(pCol) else null
                val durMs = c.getLong(durCol).coerceAtLeast(0L)
                val sizeBytes = if (sizeCol >= 0) c.getLong(sizeCol).coerceAtLeast(0L) else 0L
                val rawBitrate = if (bitrateCol >= 0) c.getInt(bitrateCol).coerceAtLeast(0) else 0
                val bitrateKbps = when {
                    rawBitrate > 2_000 -> (rawBitrate + 500) / 1_000
                    rawBitrate > 0 -> rawBitrate
                    durMs >= 3_000L && sizeBytes > 0L -> ((sizeBytes * 8L) / durMs).toInt().coerceIn(8, 10_000)
                    else -> 0
                }
                val rawTrackNum = if (trackCol >= 0) c.getInt(trackCol).coerceAtLeast(0) else 0
                val cleanTrackNum = if (rawTrackNum >= 1000) rawTrackNum % 1000 else rawTrackNum
                val rawYear = if (yearCol >= 0) c.getInt(yearCol).coerceAtLeast(0) else 0
                val cleanYear = if (rawYear in 1900..2100) rawYear else 0
                val rawGenre = if (genreCol >= 0) {
                    c.getString(genreCol)?.trim()?.takeUnless { it.isBlank() || it == "<unknown>" }
                } else null
                out += Track(
                    id = id,
                    title = c.getString(titleCol) ?: "Unknown title",
                    artist = c.getString(artistCol)?.takeUnless { it.isBlank() || it == "<unknown>" },
                    album = c.getString(albumCol)?.takeUnless { it.isBlank() || it == "<unknown>" },
                    durationMs = durMs,
                    contentUri = uri.toString(),
                    folder = folderName(raw),
                    filename = if (nameCol >= 0) (c.getString(nameCol) ?: "") else "",
                    sizeBytes = sizeBytes,
                    dateAddedSec = if (dateCol >= 0) c.getLong(dateCol).coerceAtLeast(0L) else 0L,
                    bitrateKbps = bitrateKbps,
                    mimeType = if (mimeCol >= 0) (c.getString(mimeCol) ?: "") else "",
                    year = cleanYear,
                    trackNumber = cleanTrackNum,
                    genre = rawGenre,
                )
            }
        }
        out
    }

    private fun folderName(raw: String?): String {
        if (raw.isNullOrBlank()) return "Unknown"
        val trimmed = raw.trimEnd('/')
        val seg = if (trimmed.contains('/')) trimmed.substringAfterLast('/') else trimmed
        return seg.ifBlank { "Root" }
    }
}
