package ir.mariaplayer.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.bookmarkDataStore by preferencesDataStore(name = "track_bookmarks_v1")

data class TrackBookmark(
    val id: Long,
    val positionMs: Long,
    val label: String,
)

object BookmarkStore {
    private val KEY = stringPreferencesKey("bookmarks_json")

    fun observeAll(context: Context): Flow<Map<Long, List<TrackBookmark>>> =
        context.bookmarkDataStore.data.map { prefs ->
            decode(prefs[KEY].orEmpty())
        }

    suspend fun addBookmark(
        context: Context,
        trackId: Long,
        positionMs: Long,
        label: String,
    ) {
        context.bookmarkDataStore.edit { prefs ->
            val map = decode(prefs[KEY].orEmpty()).toMutableMap()
            val list = (map[trackId] ?: emptyList()).toMutableList()
            // Replace if within 2 seconds of an existing bookmark
            list.removeAll { kotlin.math.abs(it.positionMs - positionMs) < 2_000L }
            list += TrackBookmark(
                id = System.currentTimeMillis(),
                positionMs = positionMs,
                label = label.trim().ifBlank { "نشان" },
            )
            map[trackId] = list.sortedBy { it.positionMs }
            prefs[KEY] = encode(map)
        }
    }

    suspend fun removeBookmark(context: Context, trackId: Long, bookmarkId: Long) {
        context.bookmarkDataStore.edit { prefs ->
            val map = decode(prefs[KEY].orEmpty()).toMutableMap()
            val list = (map[trackId] ?: return@edit).filterNot { it.id == bookmarkId }
            if (list.isEmpty()) map.remove(trackId) else map[trackId] = list
            prefs[KEY] = encode(map)
        }
    }

    private fun encode(map: Map<Long, List<TrackBookmark>>): String {
        val obj = JSONObject()
        map.forEach { (tid, items) ->
            val arr = JSONArray()
            items.forEach { b ->
                arr.put(JSONObject().apply {
                    put("id", b.id)
                    put("pos", b.positionMs)
                    put("lbl", b.label)
                })
            }
            obj.put(tid.toString(), arr)
        }
        return obj.toString()
    }

    private fun decode(raw: String): Map<Long, List<TrackBookmark>> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val out = HashMap<Long, List<TrackBookmark>>()
            obj.keys().forEach { k ->
                val tid = k.toLongOrNull() ?: return@forEach
                val arr = obj.getJSONArray(k)
                val list = ArrayList<TrackBookmark>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list += TrackBookmark(
                        id = o.optLong("id", i.toLong()),
                        positionMs = o.optLong("pos", 0L),
                        label = o.optString("lbl", "نشان"),
                    )
                }
                if (list.isNotEmpty()) out[tid] = list
            }
            out
        }.getOrDefault(emptyMap())
    }
}
