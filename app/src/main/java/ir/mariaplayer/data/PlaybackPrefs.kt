package ir.mariaplayer.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ir.mariaplayer.util.PlaybackDiagnostics
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "playback")

data class ResumeState(val trackId: Long?, val positionMs: Long)
data class PlaybackModes(val shuffleEnabled: Boolean = false, val repeatMode: Int = 2)
data class PlaybackHistory(
    val playedIds: Set<Long> = emptySet(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val skipCounts: Map<Long, Int> = emptyMap(),
)

object PlaybackPrefs {
    private val KEY_TRACK = longPreferencesKey("last_track_id")
    private val KEY_POS   = longPreferencesKey("last_position_ms")
    private val KEY_POSITIONS = stringPreferencesKey("track_positions")
    private val KEY_SHUFFLE = booleanPreferencesKey("shuffle_enabled")
    private val KEY_REPEAT  = intPreferencesKey("repeat_mode")
    private val KEY_PLAY_STATS = stringPreferencesKey("track_play_stats")
    private const val MAX_ENTRIES = 500
    private const val MAX_STATS_ENTRIES = 2500

    fun observe(context: Context): Flow<ResumeState> =
        context.dataStore.data.map { p ->
            ResumeState(p[KEY_TRACK], p[KEY_POS] ?: 0L)
        }

    suspend fun readModes(context: Context): PlaybackModes {
        val p = context.dataStore.data.first()
        return PlaybackModes(
            shuffleEnabled = p[KEY_SHUFFLE] ?: false,
            repeatMode = p[KEY_REPEAT] ?: 2,
        )
    }

    suspend fun saveModes(context: Context, shuffleEnabled: Boolean, repeatMode: Int) {
        context.dataStore.edit { p ->
            p[KEY_SHUFFLE] = shuffleEnabled
            p[KEY_REPEAT] = repeatMode
        }
    }

    suspend fun read(context: Context): ResumeState =
        observe(context).first()

    suspend fun save(context: Context, trackId: Long, positionMs: Long) {
        PlaybackDiagnostics.saveCalls.incrementAndGet()
        context.dataStore.edit { p ->
            p[KEY_TRACK] = trackId
            p[KEY_POS] = positionMs
        }
    }

    // ─── PR-L58: per-track position map ────────────────────────
    // JSON: {"123": 45000, "456": 120000}. Pruned to MAX_ENTRIES.
    suspend fun savePosition(context: Context, trackId: Long, positionMs: Long) {
        PlaybackDiagnostics.savePositionCalls.incrementAndGet()
        if (positionMs <= 0L) return
        context.dataStore.edit { p ->
            val current = p[KEY_POSITIONS] ?: "{}"
            val map = try { JSONObject(current) } catch (_: Exception) { JSONObject() }
            map.put(trackId.toString(), positionMs)
            if (map.length() > MAX_ENTRIES) {
                val keys = map.keys().asSequence().toList()
                keys.take(map.length() - MAX_ENTRIES).forEach { map.remove(it) }
            }
            p[KEY_POSITIONS] = map.toString()
        }
    }

    suspend fun readPosition(context: Context, trackId: Long): Long? {
        PlaybackDiagnostics.readPositionCalls.incrementAndGet()
        val p = context.dataStore.data.first()
        val json = p[KEY_POSITIONS] ?: return null
        return try {
            val map = JSONObject(json)
            if (map.has(trackId.toString())) map.getLong(trackId.toString()) else null
        } catch (_: Exception) { null }
    }

    fun observePositions(context: Context): Flow<Map<Long, Long>> =
        context.dataStore.data.map { p ->
            val json = p[KEY_POSITIONS] ?: return@map emptyMap()
            try {
                val obj = JSONObject(json)
                val out = HashMap<Long, Long>(obj.length())
                obj.keys().forEach { k ->
                    val tid = k.toLongOrNull() ?: return@forEach
                    val pos = obj.optLong(k, 0L)
                    if (pos > 0L) out[tid] = pos
                }
                out
            } catch (_: Exception) { emptyMap() }
        }

    suspend fun clearPosition(context: Context, trackId: Long) {
        PlaybackDiagnostics.clearPositionCalls.incrementAndGet()
        context.collectionStoreClearPosition(context, setOf(trackId))
    }

    suspend fun clearPositions(context: Context, trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        context.collectionStoreClearPosition(context, trackIds)
    }

    suspend fun clearSessionIfMatches(context: Context, trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        context.dataStore.edit { p ->
            val currentTrack = p[KEY_TRACK]
            if (currentTrack != null && currentTrack in trackIds) {
                p.remove(KEY_TRACK)
                p.remove(KEY_POS)
            }
        }
    }

    private suspend fun Context.collectionStoreClearPosition(context: Context, trackIds: Set<Long>) {
        context.dataStore.edit { p ->
            val current = p[KEY_POSITIONS] ?: return@edit
            val map = try { JSONObject(current) } catch (_: Exception) { return@edit }
            var changed = false
            for (id in trackIds) {
                if (map.remove(id.toString()) != null) changed = true
            }
            if (changed) {
                p[KEY_POSITIONS] = map.toString()
            }
        }
    }

    suspend fun recordPlay(context: Context, trackId: Long) {
        updatePlayStat(context, trackId, isSkip = false)
    }

    suspend fun recordSkip(context: Context, trackId: Long) {
        updatePlayStat(context, trackId, isSkip = true)
    }

    private suspend fun updatePlayStat(context: Context, trackId: Long, isSkip: Boolean) {
        context.dataStore.edit { p ->
            val obj = try {
                JSONObject(p[KEY_PLAY_STATS] ?: "{}")
            } catch (_: Exception) {
                JSONObject()
            }
            val key = trackId.toString()
            val entry = obj.optJSONObject(key) ?: JSONObject()
            if (isSkip) {
                entry.put("s", entry.optInt("s", 0) + 1)
            } else {
                entry.put("p", entry.optInt("p", 0) + 1)
            }
            // Refresh insertion order so pruning removes oldest inactive IDs first
            obj.remove(key)
            obj.put(key, entry)
            if (obj.length() > MAX_STATS_ENTRIES) {
                val keys = obj.keys().asSequence().toList()
                keys.take(obj.length() - MAX_STATS_ENTRIES).forEach { obj.remove(it) }
            }
            p[KEY_PLAY_STATS] = obj.toString()
        }
    }

    fun observeHistory(context: Context): Flow<PlaybackHistory> =
        context.dataStore.data.map { p ->
            val raw = p[KEY_PLAY_STATS] ?: return@map PlaybackHistory()
            try {
                val obj = JSONObject(raw)
                val played = HashSet<Long>(obj.length())
                val plays = HashMap<Long, Int>(obj.length())
                val skips = HashMap<Long, Int>()
                obj.keys().forEach { k ->
                    val tid = k.toLongOrNull() ?: return@forEach
                    val entry = obj.optJSONObject(k) ?: return@forEach
                    val pc = entry.optInt("p", 0)
                    val sc = entry.optInt("s", 0)
                    if (pc > 0) {
                        played += tid
                        plays[tid] = pc
                    }
                    if (sc > 0) {
                        skips[tid] = sc
                    }
                }
                PlaybackHistory(playedIds = played, playCounts = plays, skipCounts = skips)
            } catch (_: Exception) {
                PlaybackHistory()
            }
        }
}
