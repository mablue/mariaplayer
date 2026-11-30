package ir.mariaplayer.lyrics

import android.util.LruCache

/**
 * Lightweight in-memory LRU cache of background lyrics probe hits, keyed by trackId.
 * Lets the player quietly notify the user when lyrics exist and open results instantly.
 */
object LyricsProbeCache {
    private val cache = object : LruCache<Long, List<LyricsResult>>(24) {}

    fun put(trackId: Long, results: List<LyricsResult>) {
        if (results.isNotEmpty()) {
            cache.put(trackId, results)
        }
    }

    fun get(trackId: Long): List<LyricsResult>? = cache.get(trackId)

    fun clear(trackId: Long) {
        cache.remove(trackId)
    }
}
