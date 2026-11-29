package ir.mariaplayer

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.audio.AnalysisProgress
import ir.mariaplayer.audio.AudioProfile
import ir.mariaplayer.audio.AudioProfileStore
import ir.mariaplayer.audio.FitVibe
import ir.mariaplayer.audio.FlowMode
import ir.mariaplayer.audio.FlowQueueBuilder
import ir.mariaplayer.data.BookmarkStore
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.data.LibraryScanner
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.AppStrings
import ir.mariaplayer.i18n.EnglishStrings
import ir.mariaplayer.i18n.stringsFor
import ir.mariaplayer.playback.PlaybackRepository
import ir.mariaplayer.playback.PlaybackSnapshot
import ir.mariaplayer.ui.ArtColorExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MariaUiState(
    val hasAudioPermission: Boolean = false,
    val tracks: List<Track>? = null,
    val scanning: Boolean = true,
    val collections: List<Collection> = emptyList(),
    val selectedCollectionId: String = CollectionRepository.ALL_ID,
    val trashedIds: Set<Long> = emptySet(),
    val blacklistedIds: Set<Long> = emptySet(),
    val favorites: Set<Long> = emptySet(),
    val savedPositions: Map<Long, Long> = emptyMap(),
    val audioProfiles: Map<Long, AudioProfile> = emptyMap(),
    val analysisProgress: AnalysisProgress = AnalysisProgress(),
    val bookmarks: Map<Long, List<TrackBookmark>> = emptyMap(),
    val sortMode: SortMode = SortMode.TITLE,
    val query: String = "",
    val folderFilter: String = "",
    val folders: List<String> = emptyList(),
    val visibleTracks: List<Track>? = null,
    val collectionCounts: Map<String, Int> = emptyMap(),
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val activeTrack: Track? = null,
    val activeProfile: AudioProfile? = null,
    val activeArt: Bitmap? = null,
    val accentColor: Color? = null,
    val language: AppLanguage = AppLanguage.AUTO,
    val strings: AppStrings = EnglishStrings,
    val isRtl: Boolean = false,
    val skipIntroEnabled: Boolean = false,
    val shakeToSkipEnabled: Boolean = false,
)

private data class FilterParams(
    val selectedCollectionId: String,
    val sortMode: SortMode,
    val query: String,
    val folderFilter: String,
)

private data class SettingsData(
    val language: AppLanguage = AppLanguage.AUTO,
    val skipIntro: Boolean = false,
    val shakeToSkip: Boolean = false,
)

private data class ArtAccentState(
    val trackId: Long? = null,
    val bitmap: Bitmap? = null,
    val accentColor: Color? = null,
)

class MariaViewModel(app: Application) : AndroidViewModel(app) {

    val playbackRepository = PlaybackRepository(app.applicationContext)

    private val hasPermissionFlow = MutableStateFlow(
        LibraryScanner.hasAudioPermission(app.applicationContext)
    )
    private val rawTracksFlow = MutableStateFlow<List<Track>?>(null)
    private val selectedCollectionIdFlow = MutableStateFlow(CollectionRepository.ALL_ID)
    private val queryFlow = MutableStateFlow("")
    private val folderFilterFlow = MutableStateFlow("")
    private val artAccentFlow = MutableStateFlow(ArtAccentState())
    private var initialQueueSeeded = false

    private val filterFlow = combine(
        selectedCollectionIdFlow,
        LibraryPrefs.observeSort(app.applicationContext),
        queryFlow,
        folderFilterFlow,
    ) { collId, sort, q, folder ->
        FilterParams(collId, sort, q, folder)
    }

    private val settingsFlow = combine(
        LibraryPrefs.observeLanguage(app.applicationContext),
        LibraryPrefs.observeSkipIntro(app.applicationContext),
        LibraryPrefs.observeShakeToSkip(app.applicationContext),
    ) { lang, skipIntro, shake ->
        SettingsData(lang, skipIntro, shake)
    }

    private val libraryDataFlow = combine(
        rawTracksFlow,
        CollectionRepository.observe(app.applicationContext),
        CollectionRepository.observeTrashIds(app.applicationContext),
        CollectionRepository.observeBlacklistedIds(app.applicationContext),
        AudioProfileStore.profiles,
    ) { tracks, collections, trash, blacklist, profiles ->
        LibraryData(tracks, collections, trash, blacklist, profiles)
    }

    private val auxiliaryFlow = combine(
        PlaybackPrefs.observePositions(app.applicationContext),
        AudioProfileStore.progress,
        BookmarkStore.observeAll(app.applicationContext),
        playbackRepository.state,
        artAccentFlow,
    ) { positions, progress, bookmarks, playback, artAccent ->
        AuxData(positions, progress, bookmarks, playback, artAccent)
    }

    val uiState: StateFlow<MariaUiState> = combine(
        hasPermissionFlow,
        libraryDataFlow,
        filterFlow,
        auxiliaryFlow,
        settingsFlow,
    ) { hasPerm, lib, filter, aux, settings ->
        val tracks = lib.tracks
        val collections = lib.collections
        val trashed = lib.trashedIds
        val blacklisted = lib.blacklistedIds
        val profiles = lib.profiles

        val selectedColl = collections.firstOrNull { it.id == filter.selectedCollectionId }
            ?: collections.firstOrNull()

        val favorites = (collections.firstOrNull { it.id == CollectionRepository.FAVORITES_ID }
            ?.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()

        val excludedIds = if (tracks != null) {
            CollectionRepository.computeExcludedIds(tracks, collections, trashed, blacklisted, profiles)
        } else emptySet()

        val visible = if (tracks == null) null else {
            val ownExcluded = if (selectedColl?.excludeFromOthers == true) {
                val ownIds = CollectionRepository.resolveTracks(
                    tracks, selectedColl, trashed, blacklisted, emptySet(), profiles
                ).map { it.id }.toSet()
                excludedIds - ownIds
            } else excludedIds

            val inColl = selectedColl?.let {
                CollectionRepository.resolveTracks(tracks, it, trashed, blacklisted, ownExcluded, profiles)
            } ?: tracks.filter {
                it.id !in trashed && it.id !in blacklisted && it.id !in ownExcluded
            }

            val q = filter.query.trim().lowercase()
            inColl.asSequence()
                .filter { t ->
                    (filter.folderFilter.isEmpty() || t.folder == filter.folderFilter) &&
                        (q.isEmpty() ||
                            t.title.lowercase().contains(q) ||
                            t.artist?.lowercase()?.contains(q) == true ||
                            t.album?.lowercase()?.contains(q) == true)
                }
                .sortedWith(comparatorFor(filter.sortMode, profiles))
                .toList()
        }

        val counts = if (tracks == null) emptyMap() else {
            collections.associate { c ->
                val ownExcl = if (c.excludeFromOthers) {
                    val ownIds = CollectionRepository.resolveTracks(
                        tracks, c, trashed, blacklisted, emptySet(), profiles
                    ).map { it.id }.toSet()
                    excludedIds - ownIds
                } else excludedIds
                c.id to CollectionRepository.resolveTracks(
                    tracks, c, trashed, blacklisted, ownExcl, profiles
                ).size
            }
        }

        val folders = tracks?.map { it.folder }?.filter { it.isNotEmpty() }?.distinct()?.sorted()
            ?: emptyList()

        val activeId = aux.playback.trackId
        val activeTrack = activeId?.let { id -> tracks?.firstOrNull { it.id == id } }
        val activeProfile = activeId?.let { profiles[it] }
        val resolvedLang = AppLanguage.resolve(settings.language)

        MariaUiState(
            hasAudioPermission = hasPerm,
            tracks = tracks,
            scanning = hasPerm && tracks == null,
            collections = collections,
            selectedCollectionId = selectedColl?.id ?: CollectionRepository.ALL_ID,
            trashedIds = trashed,
            blacklistedIds = blacklisted,
            favorites = favorites,
            savedPositions = aux.positions,
            audioProfiles = profiles,
            analysisProgress = aux.progress,
            bookmarks = aux.bookmarks,
            sortMode = filter.sortMode,
            query = filter.query,
            folderFilter = filter.folderFilter,
            folders = folders,
            visibleTracks = visible,
            collectionCounts = counts,
            playback = aux.playback,
            activeTrack = activeTrack,
            activeProfile = activeProfile,
            activeArt = if (aux.artAccent.trackId == activeId) aux.artAccent.bitmap else null,
            accentColor = if (aux.artAccent.trackId == activeId) aux.artAccent.accentColor else null,
            language = settings.language,
            strings = stringsFor(settings.language),
            isRtl = resolvedLang.isRtl,
            skipIntroEnabled = settings.skipIntro,
            shakeToSkipEnabled = settings.shakeToSkip,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MariaUiState(
            hasAudioPermission = LibraryScanner.hasAudioPermission(app.applicationContext),
            scanning = LibraryScanner.hasAudioPermission(app.applicationContext),
            strings = stringsFor(AppLanguage.AUTO),
            isRtl = AppLanguage.resolve(AppLanguage.AUTO).isRtl,
        ),
    )

    init {
        val ctx = app.applicationContext
        viewModelScope.launch {
            CollectionRepository.initializeIfNeeded(ctx)
            CollectionRepository.ensureTrash(ctx)
            CollectionRepository.ensureSystemDefaults(ctx)
            CollectionRepository.migrateDefaultLabelsToEmoji(ctx)
        }
        viewModelScope.launch {
            AudioProfileStore.ensureLoaded(ctx)
        }
        // Keep PlaybackRepository's intro-skipper synchronized with SSOT
        viewModelScope.launch {
            combine(
                LibraryPrefs.observeSkipIntro(ctx),
                AudioProfileStore.profiles,
            ) { enabled, profiles -> enabled to profiles }.collect { (enabled, profiles) ->
                playbackRepository.configureIntroSkip(enabled, profiles)
            }
        }
        if (hasPermissionFlow.value) {
            scanLibrary()
        }
        // SSOT active track art & dominant color extraction
        viewModelScope.launch {
            playbackRepository.state
                .map { it.trackId }
                .distinctUntilChanged()
                .collect { tid ->
                    if (tid == null) {
                        artAccentFlow.value = ArtAccentState()
                        return@collect
                    }
                    val track = rawTracksFlow.value?.firstOrNull { it.id == tid }
                    val uri = track?.contentUri ?: return@collect
                    val bmp = AlbumArtCache.get(ctx, tid, uri)
                    val accent = withContext(Dispatchers.Default) {
                        ArtColorExtractor.extractAccent(bmp)
                    }
                    artAccentFlow.value = ArtAccentState(tid, bmp, accent)
                    if (AudioProfileStore.profiles.value[tid] == null) {
                        AudioProfileStore.analyzeSingleIfNeeded(ctx, track)
                    }
                }
        }
    }

    fun onPermissionGranted() {
        hasPermissionFlow.value = true
        scanLibrary()
    }

    fun scanLibrary() {
        val ctx = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val scanned = LibraryScanner.scan(ctx)
            rawTracksFlow.value = scanned
            AudioProfileStore.startBackgroundAnalysis(ctx, scanned)
            val activeId = playbackRepository.state.value.trackId
            if (activeId != null && artAccentFlow.value.trackId != activeId) {
                scanned.firstOrNull { it.id == activeId }?.let { t ->
                    val bmp = AlbumArtCache.get(ctx, activeId, t.contentUri)
                    val accent = withContext(Dispatchers.Default) { ArtColorExtractor.extractAccent(bmp) }
                    artAccentFlow.value = ArtAccentState(activeId, bmp, accent)
                }
            }
        }
    }

    fun bindController(controller: MediaController?) {
        if (controller == null) {
            playbackRepository.unbind()
            return
        }
        playbackRepository.bind(controller)
        if (!initialQueueSeeded) {
            viewModelScope.launch {
                val list = rawTracksFlow.value ?: return@launch
                if (list.isEmpty()) return@launch
                initialQueueSeeded = true
                val saved = playbackRepository.readLastSession()
                val idx = saved.trackId?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
                if (idx >= 0) {
                    val pos = saved.trackId?.let {
                        PlaybackPrefs.readPosition(getApplication(), it)
                    } ?: saved.positionMs
                    playbackRepository.seedInitialQueueIfEmpty(list, idx, pos)
                }
            }
        }
    }

    fun seedInitialQueueWhenTracksReady(controller: MediaController?) {
        val c = controller ?: return
        val list = rawTracksFlow.value ?: return
        if (initialQueueSeeded || list.isEmpty() || c.mediaItemCount > 0) return
        initialQueueSeeded = true
        viewModelScope.launch {
            val saved = playbackRepository.readLastSession()
            val idx = saved.trackId?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
            if (idx >= 0) {
                val pos = saved.trackId?.let {
                    PlaybackPrefs.readPosition(getApplication(), it)
                } ?: saved.positionMs
                playbackRepository.seedInitialQueueIfEmpty(list, idx, pos)
            }
        }
    }

    fun onTrackDeletedBroadcast(deletedUri: String?, trackId: Long) {
        if (deletedUri != null) {
            rawTracksFlow.value = rawTracksFlow.value?.filterNot { it.contentUri == deletedUri }
        }
        if (trackId > 0L) {
            viewModelScope.launch {
                CollectionRepository.permanentDelete(getApplication(), trackId)
            }
        }
    }

    fun selectCollection(id: String) { selectedCollectionIdFlow.value = id }
    fun setQuery(q: String) { queryFlow.value = q }
    fun setFolderFilter(folder: String) { folderFilterFlow.value = folder }

    fun setSortMode(mode: SortMode) {
        viewModelScope.launch { LibraryPrefs.saveSort(getApplication(), mode) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { LibraryPrefs.saveLanguage(getApplication(), lang) }
    }

    fun setSkipIntro(enabled: Boolean) {
        viewModelScope.launch { LibraryPrefs.saveSkipIntro(getApplication(), enabled) }
    }

    fun setShakeToSkip(enabled: Boolean) {
        viewModelScope.launch { LibraryPrefs.saveShakeToSkip(getApplication(), enabled) }
    }

    fun onTrackClick(track: Track) {
        val list = uiState.value.visibleTracks ?: return
        playbackRepository.playOrToggleTrack(list, track)
    }

    fun onPreviewHook(track: Track) {
        val list = uiState.value.visibleTracks ?: return
        val profile = uiState.value.audioProfiles[track.id]
        playbackRepository.previewHook(track, profile, list)
    }

    fun applySmartFlow(mode: FlowMode) {
        val pool = if (mode == FlowMode.SIMILAR_VIBE) {
            uiState.value.tracks ?: uiState.value.visibleTracks ?: return
        } else {
            uiState.value.visibleTracks ?: return
        }
        playbackRepository.applySmartFlow(pool, uiState.value.audioProfiles, mode)
    }

    fun launchFitToTimeMix(minutes: Int, vibe: FitVibe): Pair<Int, Int> {
        val pool = uiState.value.visibleTracks ?: uiState.value.tracks ?: return 0 to 0
        val picked = FlowQueueBuilder.buildFitToTime(pool, uiState.value.audioProfiles, minutes, vibe)
        if (picked.isEmpty()) return 0 to 0
        playbackRepository.playQueueImmediately(picked, startIndex = 0, flowMode = FlowMode.SMOOTH_FLOW)
        val totalMins = (picked.sumOf { it.durationMs } / 60_000L).toInt().coerceAtLeast(1)
        return picked.size to totalMins
    }

    fun toggleShuffle() {
        val list = uiState.value.visibleTracks ?: emptyList()
        playbackRepository.toggleShuffle(list)
    }

    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch { CollectionRepository.toggleFavorite(getApplication(), trackId) }
    }

    fun trashTrack(trackId: Long) {
        viewModelScope.launch { CollectionRepository.trash(getApplication(), trackId) }
    }

    fun trashTracks(trackIds: List<Long>) {
        viewModelScope.launch {
            for (id in trackIds) CollectionRepository.trash(getApplication(), id)
        }
    }

    fun restoreTrack(trackId: Long) {
        viewModelScope.launch { CollectionRepository.restore(getApplication(), trackId) }
    }

    fun restoreAllTrash() {
        viewModelScope.launch { CollectionRepository.restoreAll(getApplication()) }
    }

    fun emptyTrash() {
        viewModelScope.launch { CollectionRepository.emptyTrash(getApplication()) }
    }

    fun createCollection(label: String, rule: CollectionRule, exclude: Boolean) {
        viewModelScope.launch {
            val id = CollectionRepository.create(getApplication(), label, rule, exclude)
            selectedCollectionIdFlow.value = id
        }
    }

    fun updateCollection(id: String, label: String, rule: CollectionRule, exclude: Boolean) {
        viewModelScope.launch {
            CollectionRepository.update(getApplication(), id, label, rule, exclude)
        }
    }

    fun deleteCollection(id: String) {
        viewModelScope.launch {
            CollectionRepository.delete(getApplication(), id)
            if (selectedCollectionIdFlow.value == id) {
                selectedCollectionIdFlow.value = CollectionRepository.ALL_ID
            }
        }
    }

    fun startAudioAnalysis(forceRescan: Boolean = false) {
        val list = rawTracksFlow.value ?: return
        AudioProfileStore.startBackgroundAnalysis(getApplication(), list, forceRescan)
    }

    fun addBookmark(trackId: Long, positionMs: Long, label: String) {
        viewModelScope.launch {
            BookmarkStore.addBookmark(getApplication(), trackId, positionMs, label)
        }
    }

    fun removeBookmark(trackId: Long, bookmarkId: Long) {
        viewModelScope.launch {
            BookmarkStore.removeBookmark(getApplication(), trackId, bookmarkId)
        }
    }

    override fun onCleared() {
        playbackRepository.dispose()
        super.onCleared()
    }

    private data class LibraryData(
        val tracks: List<Track>?,
        val collections: List<Collection>,
        val trashedIds: Set<Long>,
        val blacklistedIds: Set<Long>,
        val profiles: Map<Long, AudioProfile>,
    )

    private data class AuxData(
        val positions: Map<Long, Long>,
        val progress: AnalysisProgress,
        val bookmarks: Map<Long, List<TrackBookmark>>,
        val playback: PlaybackSnapshot,
        val artAccent: ArtAccentState,
    )
}

private fun comparatorFor(mode: SortMode, profiles: Map<Long, AudioProfile>): Comparator<Track> =
    when (mode) {
        SortMode.TITLE -> Comparator { a, b -> a.title.compareTo(b.title, ignoreCase = true) }
        SortMode.ARTIST -> Comparator { a, b ->
            val c = (a.artist ?: "\uFFFF").compareTo(b.artist ?: "\uFFFF", ignoreCase = true)
            if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
        }
        SortMode.ALBUM -> Comparator { a, b ->
            val c = (a.album ?: "\uFFFF").compareTo(b.album ?: "\uFFFF", ignoreCase = true)
            if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
        }
        SortMode.RECENT -> Comparator { a, b -> b.id.compareTo(a.id) }
        SortMode.DURATION -> Comparator { a, b -> b.durationMs.compareTo(a.durationMs) }
        SortMode.BPM -> Comparator { a, b ->
            val ba = profiles[a.id]?.bpm ?: Int.MAX_VALUE
            val bb = profiles[b.id]?.bpm ?: Int.MAX_VALUE
            val cmp = ba.compareTo(bb)
            if (cmp != 0) cmp else a.title.compareTo(b.title, ignoreCase = true)
        }
        SortMode.ENERGY -> Comparator { a, b ->
            val ea = profiles[a.id]?.energy ?: -1
            val eb = profiles[b.id]?.energy ?: -1
            val cmp = eb.compareTo(ea)
            if (cmp != 0) cmp else a.title.compareTo(b.title, ignoreCase = true)
        }
    }
