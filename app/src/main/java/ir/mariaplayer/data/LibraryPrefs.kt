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
    TITLE, ARTIST, ALBUM, RECENT, DURATION, BPM, ENERGY;

    val label: String
        get() = when (this) {
            TITLE    -> "Title"
            ARTIST   -> "Artist"
            ALBUM    -> "Album"
            RECENT   -> "Recent"
            DURATION -> "Duration"
            BPM      -> "Rhythm (BPM)"
            ENERGY   -> "Energy"
        }

    fun localizedLabel(s: AppStrings): String = when (this) {
        TITLE    -> s.sortTitle
        ARTIST   -> s.sortArtist
        ALBUM    -> s.sortAlbum
        RECENT   -> s.sortRecent
        DURATION -> s.sortDuration
        BPM      -> s.sortBpm
        ENERGY   -> s.sortEnergy
    }

    companion object {
        fun fromName(n: String?): SortMode =
            entries.firstOrNull { it.name == n } ?: TITLE
    }
}

object LibraryPrefs {
    private val KEY_SORT = stringPreferencesKey("sort")
    private val KEY_LANG = stringPreferencesKey("language")
    private val KEY_SKIP_INTRO = booleanPreferencesKey("skip_intro")
    private val KEY_SHAKE_SKIP = booleanPreferencesKey("shake_skip")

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

    fun observeLanguage(context: Context): Flow<AppLanguage> =
        context.libraryDataStore.data.map { prefs ->
            AppLanguage.fromCode(prefs[KEY_LANG])
        }

    suspend fun saveLanguage(context: Context, lang: AppLanguage) {
        context.libraryDataStore.edit { it[KEY_LANG] = lang.code }
    }

    fun observeSkipIntro(context: Context): Flow<Boolean> =
        context.libraryDataStore.data.map { prefs -> prefs[KEY_SKIP_INTRO] ?: false }

    suspend fun saveSkipIntro(context: Context, enabled: Boolean) {
        context.libraryDataStore.edit { it[KEY_SKIP_INTRO] = enabled }
    }

    fun observeShakeToSkip(context: Context): Flow<Boolean> =
        context.libraryDataStore.data.map { prefs -> prefs[KEY_SHAKE_SKIP] ?: false }

    suspend fun saveShakeToSkip(context: Context, enabled: Boolean) {
        context.libraryDataStore.edit { it[KEY_SHAKE_SKIP] = enabled }
    }
}
