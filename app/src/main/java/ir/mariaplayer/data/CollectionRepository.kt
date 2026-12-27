package ir.mariaplayer.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.collectionStore by preferencesDataStore(name = "collections_v2")
private val Context.legacyFavoritesStore by preferencesDataStore(name = "favorites")
private val Context.legacyPlaylistsStore by preferencesDataStore(name = "playlists")

object CollectionRepository {
    private val KEY = stringPreferencesKey("collections_json")

    const val ALL_ID        = "all"
    const val FAVORITES_ID  = "fav"
    const val MUSIC_ID      = "music"
    const val PODCASTS_ID   = "podcasts"
    const val AUDIOBOOKS_ID = "audiobooks"
    const val UNPLAYED_ID   = "unplayed"
    const val FEED_JADI_ID  = "feedcol_radiogeek"
    const val FEED_MASOUD_ID = "feedcol_masoudsoft"
    const val FEED_ROKH_TG_ID = "feedcol_rokh_telegram"
    const val FEED_MABLUE_ID = "feedcol_mablue"
    const val TRASH_ID      = "trash"

    private val TRASH_KEY = stringSetPreferencesKey("trash_ids")
    private val BLACKLIST_KEY = stringSetPreferencesKey("blacklist_ids")
    private val TRASH_ORIGIN_KEY = stringPreferencesKey("trash_origin_json")

    fun observe(context: Context): Flow<List<Collection>> =
        context.collectionStore.data.map { p ->
            decode(p[KEY].orEmpty()).sortedBy { it.sortOrder }
        }

    suspend fun snapshot(context: Context): List<Collection> = observe(context).first()

    suspend fun initializeIfNeeded(context: Context) {
        val raw = context.collectionStore.data.first()[KEY]
        if (raw != null) return
        val defaults = buildDefaults(migrateLegacy(context))
        context.collectionStore.edit { p -> p[KEY] = encode(defaults) }
    }

    private suspend fun migrateLegacy(context: Context): List<Collection> {
        val out = mutableListOf<Collection>()
        var order = 100
        try {
            val p = context.legacyFavoritesStore.data.first()
            val ids = p[stringSetPreferencesKey("ids")]
                ?.mapNotNull { it.toLongOrNull() }?.toList() ?: emptyList()
            if (ids.isNotEmpty()) {
                out += Collection(FAVORITES_ID, "❤️",
                    CollectionRule.Manual(ids), sortOrder = 1)
            }
        } catch (_: Exception) {}
        try {
            val p = context.legacyPlaylistsStore.data.first()
            val raw = p[stringPreferencesKey("playlists_json")].orEmpty()
            if (raw.isNotBlank()) {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.getLong("id")
                    val name = o.optString("name", "Untitled")
                    val ids = o.optJSONArray("trackIds") ?: JSONArray()
                    val list = ArrayList<Long>(ids.length())
                    for (j in 0 until ids.length()) list += ids.getLong(j)
                    out += Collection("user_$id", name,
                        CollectionRule.Manual(list), sortOrder = order++,
                        createdAt = o.optLong("createdAt", 0L),
                        updatedAt = o.optLong("updatedAt", 0L))
                }
            }
        } catch (_: Exception) {}
        return out
    }

    private fun buildDefaults(migrated: List<Collection>): List<Collection> {
        val out = mutableListOf<Collection>()
        out += Collection(ALL_ID, "All", CollectionRule.All, isSystem = true, sortOrder = 0)
        migrated.firstOrNull { it.id == FAVORITES_ID }?.let { out += it }
        out += Collection(MUSIC_ID, "🎵", CollectionRule.Duration(maxMs = 10 * 60_000L),
            isSystem = true, sortOrder = 10)
        out += Collection(PODCASTS_ID, "🎙️",
            CollectionRule.Duration(minMs = 10 * 60_000L, maxMs = 2 * 60 * 60_000L),
            isSystem = true, sortOrder = 11)
        out += Collection(AUDIOBOOKS_ID, "📚",
            CollectionRule.Duration(minMs = 2L * 60 * 60_000L),
            isSystem = true, sortOrder = 12)
        out += Collection(UNPLAYED_ID, "🧌",
            CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNPLAYED),
            isSystem = true, sortOrder = 13)
        out += Collection(TRASH_ID, "🗑️", CollectionRule.All,
            isSystem = true, sortOrder = 999)
        migrated.filter { !it.isSystem && it.id != FAVORITES_ID }.forEach { out += it }
        return out
    }

    suspend fun ensureTrash(context: Context) {
        val raw = context.collectionStore.data.first()[KEY] ?: return
        val list = decode(raw)
        if (list.none { it.id == TRASH_ID }) {
            context.collectionStore.edit { p ->
                p[KEY] = encode(list + Collection(TRASH_ID, "🗑️", CollectionRule.All,
                    isSystem = true, sortOrder = 999))
            }
        }
    }

    suspend fun ensureSystemDefaults(context: Context) {
        val raw = context.collectionStore.data.first()[KEY] ?: return
        val list = decode(raw)
        val ids = list.map { it.id }.toSet()
        val additions = mutableListOf<Collection>()
        if (MUSIC_ID !in ids) {
            additions += Collection(MUSIC_ID, "🎵",
                CollectionRule.Duration(maxMs = 10 * 60_000L),
                isSystem = true, sortOrder = 10)
        }
        if (PODCASTS_ID !in ids) {
            additions += Collection(PODCASTS_ID, "🎙️",
                CollectionRule.Duration(minMs = 10 * 60_000L, maxMs = 2 * 60 * 60_000L),
                isSystem = true, sortOrder = 11)
        }
        if (AUDIOBOOKS_ID !in ids) {
            additions += Collection(AUDIOBOOKS_ID, "📚",
                CollectionRule.Duration(minMs = 2L * 60 * 60_000L),
                isSystem = true, sortOrder = 12)
        }
        if (UNPLAYED_ID !in ids) {
            additions += Collection(UNPLAYED_ID, "🧌",
                CollectionRule.TrackState(CollectionRule.TrackState.StateKind.UNPLAYED),
                isSystem = true, sortOrder = 13)
        }
        if (additions.isNotEmpty()) {
            context.collectionStore.edit { p ->
                p[KEY] = encode(decode(p[KEY].orEmpty()) + additions)
            }
        }
        // Repair system invariants: ALL_ID must stay CollectionRule.All without exclusions/hides,
        // and clear any legacy blacklist created by the old non-deleting emptyTrash implementation.
        context.collectionStore.edit { p ->
            val current = decode(p[KEY].orEmpty())
            val repaired = current.map { c ->
                if (c.id == ALL_ID && (c.rule !is CollectionRule.All || c.excludeFromOthers ||
                        c.pinnedTrackIds.isNotEmpty() || c.excludedTrackIds.isNotEmpty())
                ) {
                    c.copy(
                        rule = CollectionRule.All,
                        excludeFromOthers = false,
                        pinnedTrackIds = emptySet(),
                        excludedTrackIds = emptySet(),
                        sortOrder = 0,
                    )
                } else if (c.id == TRASH_ID && (c.rule !is CollectionRule.All || c.excludeFromOthers ||
                        c.pinnedTrackIds.isNotEmpty() || c.excludedTrackIds.isNotEmpty())
                ) {
                    c.copy(
                        rule = CollectionRule.All,
                        excludeFromOthers = false,
                        pinnedTrackIds = emptySet(),
                        excludedTrackIds = emptySet(),
                    )
                } else c
            }
            if (repaired != current) {
                p[KEY] = encode(repaired)
            }
            if (!p[BLACKLIST_KEY].isNullOrEmpty()) {
                p[BLACKLIST_KEY] = emptySet()
            }
        }
    }

    suspend fun migrateDefaultLabelsToEmoji(context: Context) {
        val oldToNew = mapOf(
            FAVORITES_ID to ("Favorites" to "❤️"),
            MUSIC_ID to ("Music" to "🎵"),
            PODCASTS_ID to ("Podcasts" to "🎙️"),
            AUDIOBOOKS_ID to ("Audiobooks" to "📚"),
            TRASH_ID to ("Trash" to "🗑️"),
            FEED_MASOUD_ID to ("🛸 masoudsoftpodcast" to "🎧 موزیک ایرانی"),
        )
        val raw = context.collectionStore.data.first()[KEY] ?: return
        var changed = false
        val next = decode(raw).map { c ->
            val pair = oldToNew[c.id] ?: return@map c
            if (c.label == pair.first) {
                changed = true
                c.copy(label = pair.second, updatedAt = System.currentTimeMillis())
            } else c
        }
        if (changed) {
            context.collectionStore.edit { p -> p[KEY] = encode(next) }
        }
    }

    suspend fun favoriteIds(context: Context): Set<Long> {
        val fav = snapshot(context).firstOrNull { it.id == FAVORITES_ID } ?: return emptySet()
        return (fav.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()
    }

    suspend fun toggleFavorite(context: Context, trackId: Long) {
        context.collectionStore.edit { p ->
            var list = decode(p[KEY].orEmpty())
            val existing = list.firstOrNull { it.id == FAVORITES_ID }
            if (existing == null) {
                list = list + Collection(FAVORITES_ID, "❤️",
                    CollectionRule.Manual(listOf(trackId)), sortOrder = 1,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis())
            } else {
                val r = existing.rule
                if (r is CollectionRule.Manual) {
                    val next = if (trackId in r.trackIds) r.trackIds - trackId
                               else r.trackIds + trackId
                    list = list.map { if (it.id == FAVORITES_ID)
                        it.copy(rule = CollectionRule.Manual(next),
                                updatedAt = System.currentTimeMillis()) else it }
                }
            }
            p[KEY] = encode(list)
        }
    }

    suspend fun create(
        context: Context,
        label: String,
        rule: CollectionRule,
        excludeFromOthers: Boolean = false,
    ): String {
        val id = "user_${System.currentTimeMillis()}"
        val now = System.currentTimeMillis()
        context.collectionStore.edit { p ->
            val list = decode(p[KEY].orEmpty())
            val order = (list.filter { it.id != TRASH_ID }.maxOfOrNull { it.sortOrder } ?: 12) + 1
            p[KEY] = encode(list + Collection(
                id = id,
                label = label.trim().ifBlank { "Untitled" },
                rule = rule,
                sortOrder = order,
                createdAt = now,
                updatedAt = now,
                excludeFromOthers = excludeFromOthers,
            ))
        }
        return id
    }

    suspend fun ensureFeedCollections(
        context: Context,
        feeds: List<Triple<String, String, String>>,
        sortOrderStart: Int = 20,
    ) {
        if (feeds.isEmpty()) return
        context.collectionStore.edit { p ->
            val current = decode(p[KEY].orEmpty())
            val existingFeedIds = current.mapNotNull { (it.rule as? CollectionRule.Feed)?.feedId }.toSet()
            val existingColIds = current.mapTo(HashSet()) { it.id }
            val additions = mutableListOf<Collection>()
            var nextOrder = (current.filter { it.id != TRASH_ID }.maxOfOrNull { it.sortOrder } ?: sortOrderStart) + 1
            val now = System.currentTimeMillis()
            for ((colId, feedId, label) in feeds) {
                if (feedId !in existingFeedIds && colId !in existingColIds) {
                    additions += Collection(
                        id = colId,
                        label = label,
                        rule = CollectionRule.Feed(feedId),
                        isSystem = false,
                        sortOrder = nextOrder++,
                        createdAt = now,
                        updatedAt = now,
                    )
                }
            }
            if (additions.isNotEmpty()) {
                p[KEY] = encode(current + additions)
            }
        }
    }

    suspend fun createFeedCollection(
        context: Context,
        collectionId: String,
        feedId: String,
        label: String,
    ): String {
        val now = System.currentTimeMillis()
        context.collectionStore.edit { p ->
            val current = decode(p[KEY].orEmpty())
            if (current.any { it.id == collectionId }) return@edit
            val order = (current.filter { it.id != TRASH_ID }.maxOfOrNull { it.sortOrder } ?: 19) + 1
            p[KEY] = encode(
                current + Collection(
                    id = collectionId,
                    label = label.trim().ifBlank { "Podcast" },
                    rule = CollectionRule.Feed(feedId),
                    sortOrder = order,
                    createdAt = now,
                    updatedAt = now,
                )
            )
        }
        return collectionId
    }

    suspend fun update(
        context: Context,
        id: String,
        label: String,
        rule: CollectionRule,
        excludeFromOthers: Boolean,
    ) {
        val trimmed = label.trim()
        if (trimmed.isBlank()) return
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                if (c.id != id) c
                else when (id) {
                    ALL_ID -> c.copy(
                        label = trimmed,
                        rule = CollectionRule.All,
                        excludeFromOthers = false,
                        pinnedTrackIds = emptySet(),
                        excludedTrackIds = emptySet(),
                        sortOrder = 0,
                        updatedAt = System.currentTimeMillis(),
                    )
                    TRASH_ID -> c.copy(
                        label = trimmed,
                        rule = CollectionRule.All,
                        excludeFromOthers = false,
                        pinnedTrackIds = emptySet(),
                        excludedTrackIds = emptySet(),
                        updatedAt = System.currentTimeMillis(),
                    )
                    else -> c.copy(
                        label = trimmed,
                        rule = rule,
                        excludeFromOthers = excludeFromOthers,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            })
        }
    }

    suspend fun delete(context: Context, id: String) {
        if (id == ALL_ID || id == TRASH_ID) return
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).filterNot { it.id == id })
        }
    }

    suspend fun rename(context: Context, id: String, newLabel: String) {
        val trimmed = newLabel.trim()
        if (trimmed.isBlank()) return
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map {
                if (it.id == id) it.copy(label = trimmed, updatedAt = System.currentTimeMillis()) else it
            })
        }
    }

    suspend fun reorderCollections(context: Context, orderedIds: List<String>) {
        context.collectionStore.edit { p ->
            val current = decode(p[KEY].orEmpty())
            val otherOrder = orderedIds.filter { it != ALL_ID }
            val indexMap = otherOrder.withIndex().associate { (i, cid) -> cid to (i + 1) }
            var fallback = otherOrder.size + 1
            val updated = current.map { c ->
                val newOrder = when {
                    c.id == ALL_ID -> 0
                    c.id in indexMap -> indexMap.getValue(c.id)
                    else -> fallback++
                }
                if (c.sortOrder == newOrder) c else c.copy(sortOrder = newOrder)
            }
            p[KEY] = encode(updated)
        }
    }

    /**
     * Adds or force-includes a track in any non-All, non-Trash collection.
     * For Manual rules: appends to trackIds.
     * For Parametric rules: adds to pinnedTrackIds and clears from excludedTrackIds.
     */
    suspend fun addTrack(context: Context, id: String, trackId: Long): Boolean {
        if (id == ALL_ID || id == TRASH_ID) return false
        var added = false
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                if (c.id != id) c
                else when (val r = c.rule) {
                    is CollectionRule.Manual -> {
                        if (trackId in r.trackIds && trackId !in c.excludedTrackIds) c else {
                            added = true
                            val nextIds = if (trackId in r.trackIds) r.trackIds else r.trackIds + trackId
                            c.copy(
                                rule = CollectionRule.Manual(nextIds),
                                excludedTrackIds = c.excludedTrackIds - trackId,
                                updatedAt = System.currentTimeMillis(),
                            )
                        }
                    }
                    else -> {
                        if (trackId in c.pinnedTrackIds && trackId !in c.excludedTrackIds) c else {
                            added = true
                            c.copy(
                                pinnedTrackIds = c.pinnedTrackIds + trackId,
                                excludedTrackIds = c.excludedTrackIds - trackId,
                                updatedAt = System.currentTimeMillis(),
                            )
                        }
                    }
                }
            })
        }
        return added
    }

    suspend fun removeTrack(context: Context, id: String, trackId: Long) {
        removeTracks(context, id, setOf(trackId))
    }

    /**
     * Removes or force-excludes trackIds from any non-All, non-Trash collection.
     * For Manual rules: removes from trackIds and pinnedTrackIds.
     * For Parametric rules: removes from pinnedTrackIds and adds to excludedTrackIds.
     */
    suspend fun removeTracks(context: Context, id: String, trackIds: Set<Long>) {
        if (id == ALL_ID || id == TRASH_ID || trackIds.isEmpty()) return
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                if (c.id != id) c
                else when (val r = c.rule) {
                    is CollectionRule.Manual -> c.copy(
                        rule = CollectionRule.Manual(r.trackIds.filterNot { it in trackIds }),
                        pinnedTrackIds = c.pinnedTrackIds - trackIds,
                        excludedTrackIds = c.excludedTrackIds - trackIds,
                        updatedAt = System.currentTimeMillis(),
                    )
                    else -> c.copy(
                        pinnedTrackIds = c.pinnedTrackIds - trackIds,
                        excludedTrackIds = c.excludedTrackIds + trackIds,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            })
        }
    }

    /**
     * Returns true when moving tracks from [sourceId] to [targetId] should remove/exclude
     * them from [sourceId]. System lists (All, Favorites, Trash) are never stripped on move.
     */
    fun shouldMoveRemoveFromSource(sourceId: String?, targetId: String): Boolean {
        if (sourceId == null) return false
        if (targetId == ALL_ID || targetId == TRASH_ID || targetId == FAVORITES_ID) return false
        if (sourceId == ALL_ID || sourceId == TRASH_ID || sourceId == FAVORITES_ID) return false
        return sourceId != targetId
    }

    /**
     * Atomically adds trackIds to targetId and (if [shouldMoveRemoveFromSource] holds)
     * removes/excludes them from sourceId.
     */
    suspend fun moveTracks(
        context: Context,
        sourceId: String?,
        targetId: String,
        trackIds: Set<Long>,
    ) {
        if (targetId == ALL_ID || targetId == TRASH_ID || trackIds.isEmpty()) return
        val effectiveSource = if (shouldMoveRemoveFromSource(sourceId, targetId)) sourceId else null
        val now = System.currentTimeMillis()
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                when (c.id) {
                    targetId -> when (val r = c.rule) {
                        is CollectionRule.Manual -> {
                            val missing = trackIds.filterNot { it in r.trackIds }
                            c.copy(
                                rule = CollectionRule.Manual(r.trackIds + missing),
                                excludedTrackIds = c.excludedTrackIds - trackIds,
                                updatedAt = now,
                            )
                        }
                        else -> c.copy(
                            pinnedTrackIds = c.pinnedTrackIds + trackIds,
                            excludedTrackIds = c.excludedTrackIds - trackIds,
                            updatedAt = now,
                        )
                    }
                    effectiveSource -> when (val r = c.rule) {
                        is CollectionRule.Manual -> c.copy(
                            rule = CollectionRule.Manual(r.trackIds.filterNot { it in trackIds }),
                            pinnedTrackIds = c.pinnedTrackIds - trackIds,
                            excludedTrackIds = c.excludedTrackIds - trackIds,
                            updatedAt = now,
                        )
                        else -> c.copy(
                            pinnedTrackIds = c.pinnedTrackIds - trackIds,
                            excludedTrackIds = c.excludedTrackIds + trackIds,
                            updatedAt = now,
                        )
                    }
                    else -> c
                }
            })
        }
    }

    suspend fun clearOverrides(context: Context, id: String) {
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                if (c.id != id) c
                else c.copy(
                    pinnedTrackIds = emptySet(),
                    excludedTrackIds = emptySet(),
                    updatedAt = System.currentTimeMillis(),
                )
            })
        }
    }

    suspend fun reorderTrack(context: Context, id: String, newIndex: Int, trackId: Long) {
        context.collectionStore.edit { p ->
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                if (c.id != id) c
                else (c.rule as? CollectionRule.Manual)?.let { r ->
                    if (trackId !in r.trackIds) c else {
                        val filtered = r.trackIds.filterNot { it == trackId }
                        val at = newIndex.coerceIn(0, filtered.size)
                        val next = filtered.toMutableList().apply { add(at, trackId) }
                        c.copy(rule = CollectionRule.Manual(next),
                            updatedAt = System.currentTimeMillis())
                    }
                } ?: c
            })
        }
    }

    fun observeTrashIds(context: Context): Flow<Set<Long>> =
        context.collectionStore.data.map { p ->
            p[TRASH_KEY]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
        }

    fun observeBlacklistedIds(context: Context): Flow<Set<Long>> =
        context.collectionStore.data.map { p ->
            p[BLACKLIST_KEY]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
        }

    private fun decodeTrashOrigin(raw: String?): Map<Long, Set<String>> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            obj.keys().asSequence().associate { k ->
                val arr = obj.getJSONArray(k)
                val set = (0 until arr.length()).map { arr.getString(it) }.toSet()
                k.toLong() to set
            }
        } catch (_: Exception) { emptyMap() }
    }

    private fun encodeTrashOrigin(map: Map<Long, Set<String>>): String {
        val obj = JSONObject()
        map.forEach { (tid, colls) ->
            if (colls.isNotEmpty()) {
                val arr = JSONArray()
                colls.forEach { arr.put(it) }
                obj.put(tid.toString(), arr)
            }
        }
        return obj.toString()
    }

    suspend fun trashIds(context: Context): Set<Long> = observeTrashIds(context).first()

    suspend fun trash(context: Context, trackId: Long) {
        context.collectionStore.edit { p ->
            val current = p[TRASH_KEY]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
            p[TRASH_KEY] = (current + trackId).map { it.toString() }.toSet()
            val decoded = decode(p[KEY].orEmpty())
            val origin = decoded.filter { c ->
                c.id != TRASH_ID &&
                    ((c.rule as? CollectionRule.Manual)?.trackIds?.contains(trackId) == true ||
                        trackId in c.pinnedTrackIds)
            }.map { it.id }.toSet()
            val originMap = decodeTrashOrigin(p[TRASH_ORIGIN_KEY]).toMutableMap()
            if (origin.isNotEmpty()) originMap[trackId] = origin
            p[TRASH_ORIGIN_KEY] = encodeTrashOrigin(originMap)
            p[KEY] = encode(decoded.map { c ->
                val r = c.rule
                when {
                    r is CollectionRule.Manual && trackId in r.trackIds ->
                        c.copy(
                            rule = CollectionRule.Manual(r.trackIds.filterNot { it == trackId }),
                            pinnedTrackIds = c.pinnedTrackIds - trackId,
                            updatedAt = System.currentTimeMillis(),
                        )
                    trackId in c.pinnedTrackIds ->
                        c.copy(
                            pinnedTrackIds = c.pinnedTrackIds - trackId,
                            updatedAt = System.currentTimeMillis(),
                        )
                    else -> c
                }
            })
        }
    }

    suspend fun restore(context: Context, trackId: Long) {
        context.collectionStore.edit { p ->
            val current = p[TRASH_KEY]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
            p[TRASH_KEY] = (current - trackId).map { it.toString() }.toSet()
            val originMap = decodeTrashOrigin(p[TRASH_ORIGIN_KEY]).toMutableMap()
            val targets = originMap.remove(trackId) ?: emptySet()
            p[TRASH_ORIGIN_KEY] = encodeTrashOrigin(originMap)
            if (targets.isNotEmpty()) {
                p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                    val r = c.rule
                    if (c.id !in targets) c
                    else if (r is CollectionRule.Manual && trackId !in r.trackIds) {
                        c.copy(
                            rule = CollectionRule.Manual(r.trackIds + trackId),
                            updatedAt = System.currentTimeMillis(),
                        )
                    } else if (r !is CollectionRule.Manual) {
                        c.copy(
                            pinnedTrackIds = c.pinnedTrackIds + trackId,
                            excludedTrackIds = c.excludedTrackIds - trackId,
                            updatedAt = System.currentTimeMillis(),
                        )
                    } else c
                })
            }
        }
    }

    suspend fun restoreAll(context: Context) {
        context.collectionStore.edit { p ->
            p[TRASH_KEY] = emptySet()
            val originMap = decodeTrashOrigin(p[TRASH_ORIGIN_KEY])
            p[TRASH_ORIGIN_KEY] = ""
            if (originMap.isNotEmpty()) {
                p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                    val toAdd = originMap.filter { (_, colls) -> c.id in colls }.keys
                    if (toAdd.isEmpty()) c
                    else when (val r = c.rule) {
                        is CollectionRule.Manual -> {
                            val missing = toAdd.filterNot { it in r.trackIds }
                            if (missing.isEmpty()) c else c.copy(
                                rule = CollectionRule.Manual(r.trackIds + missing),
                                updatedAt = System.currentTimeMillis(),
                            )
                        }
                        else -> c.copy(
                            pinnedTrackIds = c.pinnedTrackIds + toAdd,
                            excludedTrackIds = c.excludedTrackIds - toAdd,
                            updatedAt = System.currentTimeMillis(),
                        )
                    }
                })
            }
        }
    }

    suspend fun emptyTrash(context: Context) {
        context.collectionStore.edit { p ->
            val trashed = p[TRASH_KEY]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
            if (trashed.isEmpty()) return@edit
            p[TRASH_KEY] = emptySet()
            p[TRASH_ORIGIN_KEY] = ""
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                val r = c.rule
                if (r is CollectionRule.Manual) {
                    c.copy(
                        rule = CollectionRule.Manual(r.trackIds.filterNot { it in trashed }),
                        pinnedTrackIds = c.pinnedTrackIds - trashed,
                        excludedTrackIds = c.excludedTrackIds - trashed,
                        updatedAt = System.currentTimeMillis(),
                    )
                } else {
                    c.copy(
                        pinnedTrackIds = c.pinnedTrackIds - trashed,
                        excludedTrackIds = c.excludedTrackIds - trashed,
                        updatedAt = System.currentTimeMillis(),
                    )
                }
            })
        }
    }

    suspend fun permanentDelete(context: Context, trackId: Long) {
        permanentDeleteMultiple(context, setOf(trackId))
    }

    suspend fun permanentDeleteMultiple(context: Context, trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        context.collectionStore.edit { p ->
            val trashed = p[TRASH_KEY]?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()
            val nextTrashed = trashed - trackIds
            if (nextTrashed.size != trashed.size) {
                p[TRASH_KEY] = nextTrashed.map { it.toString() }.toSet()
            }
            val originMap = decodeTrashOrigin(p[TRASH_ORIGIN_KEY]).toMutableMap()
            var originChanged = false
            for (tid in trackIds) {
                if (originMap.remove(tid) != null) originChanged = true
            }
            if (originChanged) {
                p[TRASH_ORIGIN_KEY] = encodeTrashOrigin(originMap)
            }
            p[KEY] = encode(decode(p[KEY].orEmpty()).map { c ->
                val r = c.rule
                val hasPinnedOrExcl = c.pinnedTrackIds.any { it in trackIds } ||
                    c.excludedTrackIds.any { it in trackIds }
                when {
                    r is CollectionRule.Manual &&
                        (r.trackIds.any { it in trackIds } || hasPinnedOrExcl) -> c.copy(
                        rule = CollectionRule.Manual(r.trackIds.filterNot { it in trackIds }),
                        pinnedTrackIds = c.pinnedTrackIds - trackIds,
                        excludedTrackIds = c.excludedTrackIds - trackIds,
                        updatedAt = System.currentTimeMillis(),
                    )
                    hasPinnedOrExcl -> c.copy(
                        pinnedTrackIds = c.pinnedTrackIds - trackIds,
                        excludedTrackIds = c.excludedTrackIds - trackIds,
                        updatedAt = System.currentTimeMillis(),
                    )
                    else -> c
                }
            })
        }
    }

    fun buildManualPlaylistTrackIds(collections: List<Collection>): Set<Long> {
        val out = HashSet<Long>()
        for (c in collections) {
            if (c.id == ALL_ID || c.id == TRASH_ID) continue
            (c.rule as? CollectionRule.Manual)?.let { out.addAll(it.trackIds) }
            if (!c.isSystem && c.pinnedTrackIds.isNotEmpty()) {
                out.addAll(c.pinnedTrackIds)
            }
        }
        return out
    }

    fun resolveTracks(
        allTracks: List<Track>,
        collection: Collection,
        trashedIds: Set<Long> = emptySet(),
        blacklistedIds: Set<Long> = emptySet(),
        excludeIds: Set<Long> = emptySet(),
        evalContext: RuleEvalContext = RuleEvalContext.EMPTY,
        feedTracksByFeedId: Map<String, List<Track>> = emptyMap(),
    ): List<Track> {
        if (collection.id == TRASH_ID) {
            val allPool = if (feedTracksByFeedId.isEmpty()) allTracks
            else (allTracks + feedTracksByFeedId.values.flatten()).distinctBy { it.id }
            return allPool.filter { it.id in trashedIds && it.id !in blacklistedIds }
        }
        // ALL tab always displays every non-trashed local track without exception.
        if (collection.id == ALL_ID) {
            return allTracks.filter { it.id !in trashedIds && it.id !in blacklistedIds }
        }
        val explicitlyIncluded: Set<Long> = when (val r = collection.rule) {
            is CollectionRule.Manual -> r.trackIds.toHashSet() + collection.pinnedTrackIds
            else -> collection.pinnedTrackIds
        }
        val base = when (val r = collection.rule) {
            is CollectionRule.All -> allTracks
            is CollectionRule.Feed -> {
                val feedList = feedTracksByFeedId[r.feedId].orEmpty()
                if (collection.pinnedTrackIds.isEmpty()) feedList
                else {
                    val existing = feedList.mapTo(HashSet()) { it.id }
                    val extras = allTracks.filter { it.id in collection.pinnedTrackIds && it.id !in existing }
                    feedList + extras
                }
            }
            is CollectionRule.Manual -> {
                val pool = if (feedTracksByFeedId.isEmpty()) allTracks
                else (allTracks + feedTracksByFeedId.values.flatten())
                val byId = pool.associateBy { it.id }
                val primary = r.trackIds.mapNotNull { byId[it] }
                if (collection.pinnedTrackIds.isEmpty()) primary
                else {
                    val primarySet = r.trackIds.toHashSet()
                    val extras = collection.pinnedTrackIds
                        .filter { it !in primarySet }
                        .mapNotNull { byId[it] }
                    primary + extras
                }
            }
            else -> allTracks.filter { collection.matchesWithOverrides(it, evalContext) }
        }
        // Precedence: Trash/Blacklist -> local excludedTrackIds -> user explicit include/pin -> excludeFromOthers.
        return base.filter { t ->
            t.id !in trashedIds &&
                t.id !in blacklistedIds &&
                t.id !in collection.excludedTrackIds &&
                (t.id !in excludeIds || t.id in explicitlyIncluded)
        }
    }

    fun computeExcludedIds(
        allTracks: List<Track>,
        collections: List<Collection>,
        trashedIds: Set<Long> = emptySet(),
        blacklistedIds: Set<Long> = emptySet(),
        evalContext: RuleEvalContext = RuleEvalContext.EMPTY,
    ): Set<Long> {
        val partitions = collections.filter {
            it.excludeFromOthers && it.id != TRASH_ID && it.id != ALL_ID
        }
        if (partitions.isEmpty()) return emptySet()
        val out = HashSet<Long>()
        val byId = allTracks.associateBy { it.id }
        for (c in partitions) {
            val base = when (val r = c.rule) {
                is CollectionRule.All -> allTracks
                is CollectionRule.Manual -> {
                    val primary = r.trackIds.mapNotNull { byId[it] }
                    if (c.pinnedTrackIds.isEmpty()) primary
                    else {
                        val pSet = r.trackIds.toHashSet()
                        primary + c.pinnedTrackIds.filter { it !in pSet }.mapNotNull { byId[it] }
                    }
                }
                else -> allTracks.filter { c.matchesWithOverrides(it, evalContext) }
            }
            for (t in base) {
                if (t.id !in trashedIds && t.id !in blacklistedIds && t.id !in c.excludedTrackIds) {
                    out += t.id
                }
            }
        }
        return out
    }

    private fun encode(list: List<Collection>): String {
        val arr = JSONArray()
        for (c in list) arr.put(JSONObject().apply {
            put("id", c.id); put("label", c.label)
            put("isSystem", c.isSystem); put("sortOrder", c.sortOrder)
            put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
            put("excludeFromOthers", c.excludeFromOthers)
            if (c.pinnedTrackIds.isNotEmpty()) put("pinnedIds", JSONArray(c.pinnedTrackIds.toList()))
            if (c.excludedTrackIds.isNotEmpty()) put("excludedIds", JSONArray(c.excludedTrackIds.toList()))
            put("rule", encodeRule(c.rule))
        })
        return arr.toString()
    }

    private fun encodeRule(rule: CollectionRule): JSONObject = JSONObject().apply {
        when (rule) {
            is CollectionRule.All -> put("type", "all")
            is CollectionRule.Manual -> { put("type", "manual"); put("trackIds", JSONArray(rule.trackIds)) }
            is CollectionRule.Feed -> { put("type", "feed"); put("feedId", rule.feedId) }
            is CollectionRule.Duration -> {
                put("type", "duration")
                if (rule.minMs == null) put("minMs", JSONObject.NULL) else put("minMs", rule.minMs)
                if (rule.maxMs == null) put("maxMs", JSONObject.NULL) else put("maxMs", rule.maxMs)
            }
            is CollectionRule.Pattern -> {
                put("type", "pattern")
                put("pattern", rule.pattern)
                put("fields", JSONArray(rule.fields.map { it.name }))
            }
            is CollectionRule.Bitrate -> {
                put("type", "bitrate")
                if (rule.minKbps == null) put("minKbps", JSONObject.NULL) else put("minKbps", rule.minKbps)
                if (rule.maxKbps == null) put("maxKbps", JSONObject.NULL) else put("maxKbps", rule.maxKbps)
            }
            is CollectionRule.Format -> {
                put("type", "format")
                put("formats", JSONArray(rule.formats.map { it.name }))
            }
            is CollectionRule.Year -> {
                put("type", "year")
                if (rule.minYear == null) put("minYear", JSONObject.NULL) else put("minYear", rule.minYear)
                if (rule.maxYear == null) put("maxYear", JSONObject.NULL) else put("maxYear", rule.maxYear)
            }
            is CollectionRule.Genre -> {
                put("type", "genre")
                put("pattern", rule.pattern)
            }
            is CollectionRule.Script -> {
                put("type", "script")
                put("scripts", JSONArray(rule.scripts.map { it.name }))
            }
            is CollectionRule.Folder -> {
                put("type", "folder")
                put("folders", JSONArray(rule.folders.toList()))
                put("exclude", rule.exclude)
            }
            is CollectionRule.TrackState -> {
                put("type", "state")
                put("kind", rule.kind.name)
            }
            is CollectionRule.And -> {
                put("type", "and")
                put("rules", JSONArray(rule.rules.map { encodeRule(it) }))
            }
            is CollectionRule.Or -> {
                put("type", "or")
                put("rules", JSONArray(rule.rules.map { encodeRule(it) }))
            }
            is CollectionRule.Not -> {
                put("type", "not")
                put("rule", encodeRule(rule.rule))
            }
        }
    }

    private fun decode(raw: String): List<Collection> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Collection>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pinnedArr = o.optJSONArray("pinnedIds")
                val pinned = if (pinnedArr != null) {
                    (0 until pinnedArr.length()).mapTo(HashSet()) { pinnedArr.getLong(it) }
                } else emptySet()
                val excludedArr = o.optJSONArray("excludedIds")
                val excluded = if (excludedArr != null) {
                    (0 until excludedArr.length()).mapTo(HashSet()) { excludedArr.getLong(it) }
                } else emptySet()
                out += Collection(
                    id = o.getString("id"),
                    label = o.optString("label", "Untitled"),
                    isSystem = o.optBoolean("isSystem", false),
                    sortOrder = o.optInt("sortOrder", 0),
                    createdAt = o.optLong("createdAt", 0L),
                    updatedAt = o.optLong("updatedAt", 0L),
                    excludeFromOthers = o.optBoolean("excludeFromOthers", false),
                    pinnedTrackIds = pinned,
                    excludedTrackIds = excluded,
                    rule = decodeRule(o.getJSONObject("rule")),
                )
            }
            out
        } catch (_: Exception) { emptyList() }
    }

    private fun decodeRule(o: JSONObject): CollectionRule = when (o.optString("type")) {
        "all" -> CollectionRule.All
        "feed" -> CollectionRule.Feed(o.optString("feedId", ""))
        "manual" -> {
            val ids = o.optJSONArray("trackIds") ?: JSONArray()
            val list = ArrayList<Long>(ids.length())
            for (i in 0 until ids.length()) list += ids.getLong(i)
            CollectionRule.Manual(list)
        }
        "duration" -> CollectionRule.Duration(
            minMs = if (o.isNull("minMs")) null else o.getLong("minMs"),
            maxMs = if (o.isNull("maxMs")) null else o.getLong("maxMs"))
        "bitrate" -> CollectionRule.Bitrate(
            minKbps = if (o.isNull("minKbps")) null else o.getInt("minKbps"),
            maxKbps = if (o.isNull("maxKbps")) null else o.getInt("maxKbps"),
        )
        "format" -> {
            val arr = o.optJSONArray("formats") ?: JSONArray()
            val set = mutableSetOf<CollectionRule.Format.AudioFormat>()
            for (i in 0 until arr.length()) {
                try { set += CollectionRule.Format.AudioFormat.valueOf(arr.getString(i)) } catch (_: Exception) {}
            }
            CollectionRule.Format(set)
        }
        "year" -> CollectionRule.Year(
            minYear = if (o.isNull("minYear")) null else o.getInt("minYear"),
            maxYear = if (o.isNull("maxYear")) null else o.getInt("maxYear"),
        )
        "genre" -> CollectionRule.Genre(pattern = o.optString("pattern", ""))
        "script" -> {
            val arr = o.optJSONArray("scripts") ?: JSONArray()
            val set = mutableSetOf<CollectionRule.Script.TextScript>()
            for (i in 0 until arr.length()) {
                try { set += CollectionRule.Script.TextScript.valueOf(arr.getString(i)) } catch (_: Exception) {}
            }
            CollectionRule.Script(set)
        }
        "folder" -> {
            val arr = o.optJSONArray("folders") ?: JSONArray()
            val set = LinkedHashSet<String>(arr.length())
            for (i in 0 until arr.length()) {
                val f = arr.optString(i, "")
                if (f.isNotBlank()) set += f
            }
            CollectionRule.Folder(folders = set, exclude = o.optBoolean("exclude", false))
        }
        "state" -> {
            val kind = try {
                CollectionRule.TrackState.StateKind.valueOf(o.optString("kind"))
            } catch (_: Exception) {
                CollectionRule.TrackState.StateKind.UNPLAYED
            }
            CollectionRule.TrackState(kind)
        }
        "tempo", "energy", "brightness", "types" -> CollectionRule.Manual(emptyList())
        "pattern" -> {
            val arr = o.optJSONArray("fields") ?: JSONArray()
            val set = mutableSetOf<CollectionRule.Pattern.Field>()
            for (i in 0 until arr.length()) {
                try { set += CollectionRule.Pattern.Field.valueOf(arr.getString(i)) } catch (_: Exception) {}
            }
            CollectionRule.Pattern(
                pattern = o.optString("pattern", ""),
                fields = if (set.isEmpty()) CollectionRule.Pattern.Field.entries.toSet() else set)
        }
        "and" -> {
            val arr = o.optJSONArray("rules") ?: JSONArray()
            val list = ArrayList<CollectionRule>(arr.length())
            for (i in 0 until arr.length()) {
                try { list += decodeRule(arr.getJSONObject(i)) } catch (_: Exception) {}
            }
            CollectionRule.And(list)
        }
        "or" -> {
            val arr = o.optJSONArray("rules") ?: JSONArray()
            val list = ArrayList<CollectionRule>(arr.length())
            for (i in 0 until arr.length()) {
                try { list += decodeRule(arr.getJSONObject(i)) } catch (_: Exception) {}
            }
            CollectionRule.Or(list)
        }
        "not" -> {
            val inner = o.optJSONObject("rule")
            if (inner == null) CollectionRule.All else CollectionRule.Not(decodeRule(inner))
        }
        else -> CollectionRule.All
    }
}
