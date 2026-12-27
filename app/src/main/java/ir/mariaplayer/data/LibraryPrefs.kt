package ir.mariaplayer.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.AppStrings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.libraryDataStore by preferencesDataStore(name = "library")

enum class SortMode {
    TITLE, ARTIST, ALBUM, FILENAME, FOLDER, RECENT, DURATION, SIZE;

    val label: String
        get() = when (this) {
            TITLE    -> "Title"
            ARTIST   -> "Artist"
            ALBUM    -> "Album"
            FILENAME -> "Filename"
            FOLDER   -> "Folder"
            RECENT   -> "Recent"
            DURATION -> "Duration"
            SIZE     -> "File Size"
        }

    fun localizedLabel(s: AppStrings): String = when (this) {
        TITLE    -> s.sortTitle
        ARTIST   -> s.sortArtist
        ALBUM    -> s.sortAlbum
        FILENAME -> s.sortFilename
        FOLDER   -> s.sortFolder
        RECENT   -> s.sortRecent
        DURATION -> s.sortDuration
        SIZE     -> s.sortSize
    }

    companion object {
        fun fromName(n: String?): SortMode =
            entries.firstOrNull { it.name == n } ?: TITLE
    }
}

data class ListDisplayPrefs(
    val showArtist: Boolean = true,
    val showAlbum: Boolean = true,
    val showFolder: Boolean = true,
    val showDuration: Boolean = true,
    val showFilename: Boolean = false,
    val showSize: Boolean = false,
    val showAlbumArt: Boolean = true,
    val wrapText: Boolean = false,
)

data class ScrollPos(
    val index: Int = 0,
    val offset: Int = 0,
)

data class SavedNavState(
    val selectedCollectionId: String = CollectionRepository.ALL_ID,
    val openFolderName: String? = null,
    val activeScreen: String = SCREEN_LIBRARY,
    val lyricsFromNowPlaying: Boolean = false,
    val scrollPositions: Map<String, ScrollPos> = emptyMap(),
) {
    companion object {
        const val SCREEN_LIBRARY = "library"
        const val SCREEN_NOW_PLAYING = "now_playing"
        const val SCREEN_LYRICS = "lyrics_display"
    }
}

object LibraryPrefs {
    private val KEY_SORT = stringPreferencesKey("sort")
    private val KEY_SORT_ASC = booleanPreferencesKey("sort_asc")
    private val KEY_FEED_SORT_OVERRIDES = stringPreferencesKey("feed_sort_overrides")
    private val KEY_LANG = stringPreferencesKey("language")
    private val KEY_FOLDER_VIEW = booleanPreferencesKey("folder_view")
    private val KEY_SHOW_ARTIST = booleanPreferencesKey("disp_artist")
    private val KEY_SHOW_ALBUM = booleanPreferencesKey("disp_album")
    private val KEY_SHOW_FOLDER = booleanPreferencesKey("disp_folder")
    private val KEY_SHOW_DURATION = booleanPreferencesKey("disp_duration")
    private val KEY_SHOW_FILENAME = booleanPreferencesKey("disp_filename")
    private val KEY_SHOW_SIZE = booleanPreferencesKey("disp_size")
    private val KEY_SHOW_ART = booleanPreferencesKey("disp_art")
    private val KEY_WRAP_TEXT = booleanPreferencesKey("disp_wrap_text")

    private val KEY_SELECTED_COLLECTION = stringPreferencesKey("selected_collection")
    private val KEY_OPEN_FOLDER = stringPreferencesKey("open_folder")
    private val KEY_ACTIVE_SCREEN = stringPreferencesKey("active_screen")
    private val KEY_LYRICS_FROM_NP = booleanPreferencesKey("lyrics_from_np")
    private val KEY_SCROLL_POSITIONS = stringPreferencesKey("scroll_positions")
    private const val MAX_SCROLL_ENTRIES = 60

    fun trackScrollKey(
        collectionId: String,
        folderViewEnabled: Boolean,
        openFolderName: String?,
    ): String = if (folderViewEnabled && !openFolderName.isNullOrEmpty()) {
        "t:$collectionId:$openFolderName"
    } else {
        "t:$collectionId"
    }

    fun folderScrollKey(collectionId: String): String = "f:$collectionId"

    internal fun parseScrollPositions(raw: String?): Map<String, ScrollPos> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, ScrollPos>(obj.length())
            obj.keys().forEach { k ->
                val item = obj.optJSONObject(k) ?: return@forEach
                val idx = item.optInt("i", 0).coerceAtLeast(0)
                val off = item.optInt("o", 0).coerceAtLeast(0)
                if (idx > 0 || off > 0) {
                    out[k] = ScrollPos(idx, off)
                }
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    internal fun encodeScrollPositions(map: Map<String, ScrollPos>): String {
        val entries = map.entries.toList()
        val trimmed = if (entries.size > MAX_SCROLL_ENTRIES) {
            entries.takeLast(MAX_SCROLL_ENTRIES)
        } else {
            entries
        }
        val obj = JSONObject()
        trimmed.forEach { (k, v) ->
            if (v.index > 0 || v.offset > 0) {
                obj.put(
                    k,
                    JSONObject().apply {
                        put("i", v.index.coerceAtLeast(0))
                        put("o", v.offset.coerceAtLeast(0))
                    },
                )
            }
        }
        return obj.toString()
    }

    suspend fun readNavState(context: Context): SavedNavState {
        val p = context.libraryDataStore.data.first()
        val screen = p[KEY_ACTIVE_SCREEN]?.takeIf {
            it == SavedNavState.SCREEN_LIBRARY ||
                it == SavedNavState.SCREEN_NOW_PLAYING ||
                it == SavedNavState.SCREEN_LYRICS
        } ?: SavedNavState.SCREEN_LIBRARY
        return SavedNavState(
            selectedCollectionId = p[KEY_SELECTED_COLLECTION]?.takeIf { it.isNotBlank() }
                ?: CollectionRepository.ALL_ID,
            openFolderName = p[KEY_OPEN_FOLDER]?.takeIf { it.isNotBlank() },
            activeScreen = screen,
            lyricsFromNowPlaying = p[KEY_LYRICS_FROM_NP] ?: false,
            scrollPositions = parseScrollPositions(p[KEY_SCROLL_POSITIONS]),
        )
    }

    suspend fun saveSelectedCollection(context: Context, collectionId: String) {
        context.libraryDataStore.edit {
            it[KEY_SELECTED_COLLECTION] = collectionId
            it.remove(KEY_OPEN_FOLDER)
        }
    }

    suspend fun saveOpenFolder(context: Context, folderName: String?) {
        context.libraryDataStore.edit {
            if (folderName.isNullOrBlank()) it.remove(KEY_OPEN_FOLDER)
            else it[KEY_OPEN_FOLDER] = folderName
        }
    }

    suspend fun saveActiveScreen(
        context: Context,
        screen: String,
        lyricsFromNowPlaying: Boolean,
    ) {
        val safe = when (screen) {
            SavedNavState.SCREEN_NOW_PLAYING,
            SavedNavState.SCREEN_LYRICS -> screen
            else -> SavedNavState.SCREEN_LIBRARY
        }
        context.libraryDataStore.edit {
            it[KEY_ACTIVE_SCREEN] = safe
            it[KEY_LYRICS_FROM_NP] = lyricsFromNowPlaying
        }
    }

    suspend fun saveScrollPositions(context: Context, positions: Map<String, ScrollPos>) {
        val encoded = encodeScrollPositions(positions)
        context.libraryDataStore.edit {
            it[KEY_SCROLL_POSITIONS] = encoded
        }
    }

    fun observeSort(context: Context): Flow<SortMode> =
        context.libraryDataStore.data.map { prefs ->
            SortMode.fromName(prefs[KEY_SORT])
        }

    suspend fun readSort(context: Context): SortMode {
        val prefs = context.libraryDataStore.data.first()
        return SortMode.fromName(prefs[KEY_SORT])
    }

    suspend fun saveSort(context: Context, mode: SortMode) {
        context.libraryDataStore.edit { it[KEY_SORT] = mode.name }
    }

    fun observeSortAscending(context: Context): Flow<Boolean> =
        context.libraryDataStore.data.map { prefs -> prefs[KEY_SORT_ASC] ?: true }

    suspend fun saveSortAscending(context: Context, ascending: Boolean) {
        context.libraryDataStore.edit { it[KEY_SORT_ASC] = ascending }
    }

    internal fun parseFeedSortOverrides(raw: String?): Map<String, Pair<SortMode, Boolean>> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, Pair<SortMode, Boolean>>(obj.length())
            obj.keys().forEach { id ->
                val entry = obj.optJSONObject(id) ?: return@forEach
                val modeName = entry.optString("m", "")
                if (modeName.isNotBlank()) {
                    val mode = SortMode.fromName(modeName)
                    val asc = entry.optBoolean("a", mode != SortMode.RECENT)
                    out[id] = mode to asc
                }
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    internal fun encodeFeedSortOverrides(map: Map<String, Pair<SortMode, Boolean>>): String {
        val obj = JSONObject()
        map.forEach { (id, pair) ->
            obj.put(
                id,
                JSONObject().apply {
                    put("m", pair.first.name)
                    put("a", pair.second)
                },
            )
        }
        return obj.toString()
    }

    fun observeFeedSortOverrides(context: Context): Flow<Map<String, Pair<SortMode, Boolean>>> =
        context.libraryDataStore.data.map { prefs ->
            parseFeedSortOverrides(prefs[KEY_FEED_SORT_OVERRIDES])
        }

    suspend fun readFeedSortOverrides(context: Context): Map<String, Pair<SortMode, Boolean>> {
        val prefs = context.libraryDataStore.data.first()
        return parseFeedSortOverrides(prefs[KEY_FEED_SORT_OVERRIDES])
    }

    suspend fun saveFeedSortOverride(
        context: Context,
        collectionId: String,
        mode: SortMode,
        ascending: Boolean,
    ) {
        context.libraryDataStore.edit { prefs ->
            val current = parseFeedSortOverrides(prefs[KEY_FEED_SORT_OVERRIDES]).toMutableMap()
            current[collectionId] = mode to ascending
            prefs[KEY_FEED_SORT_OVERRIDES] = encodeFeedSortOverrides(current)
        }
    }

    fun effectiveSortFor(
        collection: Collection?,
        globalMode: SortMode,
        globalAscending: Boolean,
        feedOverrides: Map<String, Pair<SortMode, Boolean>>,
    ): Pair<SortMode, Boolean> =
        if (collection?.isFeed == true) {
            feedOverrides[collection.id] ?: (SortMode.RECENT to false)
        } else {
            globalMode to globalAscending
        }

    fun observeLanguage(context: Context): Flow<AppLanguage> =
        context.libraryDataStore.data.map { prefs ->
            AppLanguage.fromCode(prefs[KEY_LANG])
        }

    suspend fun saveLanguage(context: Context, lang: AppLanguage) {
        context.libraryDataStore.edit { it[KEY_LANG] = lang.code }
    }

    fun observeFolderView(context: Context): Flow<Boolean> =
        context.libraryDataStore.data.map { prefs -> prefs[KEY_FOLDER_VIEW] ?: false }

    suspend fun saveFolderView(context: Context, enabled: Boolean) {
        context.libraryDataStore.edit {
            it[KEY_FOLDER_VIEW] = enabled
            if (!enabled) it.remove(KEY_OPEN_FOLDER)
        }
    }

    fun observeListDisplayPrefs(context: Context): Flow<ListDisplayPrefs> =
        context.libraryDataStore.data.map { prefs ->
            ListDisplayPrefs(
                showArtist = prefs[KEY_SHOW_ARTIST] ?: true,
                showAlbum = prefs[KEY_SHOW_ALBUM] ?: true,
                showFolder = prefs[KEY_SHOW_FOLDER] ?: true,
                showDuration = prefs[KEY_SHOW_DURATION] ?: true,
                showFilename = prefs[KEY_SHOW_FILENAME] ?: false,
                showSize = prefs[KEY_SHOW_SIZE] ?: false,
                showAlbumArt = prefs[KEY_SHOW_ART] ?: true,
                wrapText = prefs[KEY_WRAP_TEXT] ?: false,
            )
        }

    suspend fun saveListDisplayPrefs(context: Context, prefs: ListDisplayPrefs) {
        context.libraryDataStore.edit {
            it[KEY_SHOW_ARTIST] = prefs.showArtist
            it[KEY_SHOW_ALBUM] = prefs.showAlbum
            it[KEY_SHOW_FOLDER] = prefs.showFolder
            it[KEY_SHOW_DURATION] = prefs.showDuration
            it[KEY_SHOW_FILENAME] = prefs.showFilename
            it[KEY_SHOW_SIZE] = prefs.showSize
            it[KEY_SHOW_ART] = prefs.showAlbumArt
            it[KEY_WRAP_TEXT] = prefs.wrapText
        }
    }
}
