package ir.mariaplayer.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object LibraryScanner {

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

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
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
