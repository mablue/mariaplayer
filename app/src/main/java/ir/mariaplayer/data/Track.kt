package ir.mariaplayer.data

data class Track(
    val id: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    val durationMs: Long,
    val contentUri: String,
    val folder: String = "",
    val filename: String = "",
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L,
    val bitrateKbps: Int = 0,
    val mimeType: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val genre: String? = null,
    val artworkUrl: String? = null,
)
