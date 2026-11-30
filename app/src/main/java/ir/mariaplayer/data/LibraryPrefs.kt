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
)

object LibraryPrefs {
    private val KEY_SORT = stringPreferencesKey("sort")
    private val KEY_SORT_ASC = booleanPreferencesKey("sort_asc")
    private val KEY_LANG = stringPreferencesKey("language")
    private val KEY_FOLDER_VIEW = booleanPreferencesKey("folder_view")
    private val KEY_SHOW_ARTIST = booleanPreferencesKey("disp_artist")
    private val KEY_SHOW_ALBUM = booleanPreferencesKey("disp_album")
    private val KEY_SHOW_FOLDER = booleanPreferencesKey("disp_folder")
    private val KEY_SHOW_DURATION = booleanPreferencesKey("disp_duration")
    private val KEY_SHOW_FILENAME = booleanPreferencesKey("disp_filename")
    private val KEY_SHOW_SIZE = booleanPreferencesKey("disp_size")
    private val KEY_SHOW_ART = booleanPreferencesKey("disp_art")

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
        context.libraryDataStore.edit { it[KEY_FOLDER_VIEW] = enabled }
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
        }
    }
}
