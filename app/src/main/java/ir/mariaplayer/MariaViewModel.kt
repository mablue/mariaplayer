package ir.mariaplayer

import android.app.Application
import android.database.ContentObserver
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AudioDeviceHelper
import ir.mariaplayer.autoplay.AutoPlayConfig
import ir.mariaplayer.autoplay.AutoPlayGlobalSettings
import ir.mariaplayer.autoplay.AutoPlayStore
import ir.mariaplayer.autoplay.ConnectedAudioDevice
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.SensorTriggerRule
import ir.mariaplayer.autoplay.TriggerType
import ir.mariaplayer.playback.PlaybackService
import ir.mariaplayer.data.BookmarkStore
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.data.LibraryScanner
import ir.mariaplayer.data.ListDisplayPrefs
import ir.mariaplayer.data.PlaybackHistory
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.data.QueryNormalizer
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.SavedNavState
import ir.mariaplayer.data.ScrollPos
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.AppStrings
import ir.mariaplayer.i18n.EnglishStrings
import ir.mariaplayer.i18n.stringsFor
import ir.mariaplayer.lyrics.LyricsCache
import ir.mariaplayer.lyrics.LyricsFetcher
import ir.mariaplayer.lyrics.LyricsIndex
import ir.mariaplayer.lyrics.LyricsProbeCache
import ir.mariaplayer.playback.PlaybackRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FolderInfo(
    val name: String,
    val trackCount: Int,
    val totalDurationMs: Long,
    val trackIds: Set<Long> = emptySet(),
)

data class PlaybackLite(
    val trackId: Long? = null,
    val isPlaying: Boolean = false,
    val shuffleEnabled: Boolean = false,
)

data class LyricsAlert(
    val trackId: Long,
    val title: String,
)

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
    val bookmarks: Map<Long, List<TrackBookmark>> = emptyMap(),
    val sortMode: SortMode = SortMode.TITLE,
    val sortAscending: Boolean = true,
    val query: String = "",
    val folderFilter: String = "",
    val folderViewEnabled: Boolean = false,
    val openFolderName: String? = null,
    val folderItems: List<FolderInfo> = emptyList(),
    val folders: List<String> = emptyList(),
    val listDisplayPrefs: ListDisplayPrefs = ListDisplayPrefs(),
    val visibleTracks: List<Track>? = null,
    val collectionCounts: Map<String, Int> = emptyMap(),
    val playback: PlaybackLite = PlaybackLite(),
    val activeTrack: Track? = null,
    val activeArt: Bitmap? = null,
    val lyricsAlert: LyricsAlert? = null,
    val language: AppLanguage = AppLanguage.AUTO,
    val strings: AppStrings = EnglishStrings,
    val isRtl: Boolean = false,
    val navRestored: Boolean = false,
    val activeScreen: String = SavedNavState.SCREEN_LIBRARY,
    val lyricsFromNowPlaying: Boolean = false,
    val ruleEvalContext: RuleEvalContext = RuleEvalContext.EMPTY,
)

private data class FilterParams(
    val selectedCollectionId: String,
    val sortMode: SortMode,
    val sortAscending: Boolean,
    val query: String,
    val folderFilter: String,
    val folderViewEnabled: Boolean,
    val openFolderName: String?,
)

private data class SettingsData(
    val language: AppLanguage = AppLanguage.AUTO,
    val displayPrefs: ListDisplayPrefs = ListDisplayPrefs(),
    val navRestored: Boolean = false,
    val activeScreen: String = SavedNavState.SCREEN_LIBRARY,
    val lyricsFromNowPlaying: Boolean = false,
)

private data class LibraryData(
    val tracks: List<Track>?,
    val collections: List<Collection>,
    val trashedIds: Set<Long>,
    val blacklistedIds: Set<Long>,
)

private data class EvalSignals(
    val history: PlaybackHistory = PlaybackHistory(),
    val inProgressPositions: Map<Long, Long> = emptyMap(),
    val bookmarkedIds: Set<Long> = emptySet(),
    val lyricsIndex: LyricsIndex = LyricsIndex(),
)

private data class ComputedLibrary(
    val hasPermission: Boolean,
    val lib: LibraryData,
    val selectedCollectionId: String,
    val favorites: Set<Long>,
    val sortMode: SortMode,
    val sortAscending: Boolean,
    val query: String,
    val folderFilter: String,
    val folderViewEnabled: Boolean,
    val openFolderName: String?,
    val folderItems: List<FolderInfo>,
    val folders: List<String>,
    val visibleTracks: List<Track>?,
    val collectionCounts: Map<String, Int>,
    val evalContext: RuleEvalContext,
)

private data class AuxData(
    val positions: Map<Long, Long>,
    val bookmarks: Map<Long, List<TrackBookmark>>,
    val playback: PlaybackLite,
    val activeArt: Pair<Long, Bitmap?>?,
    val lyricsAlert: LyricsAlert?,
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
    private val openFolderNameFlow = MutableStateFlow<String?>(null)
    private val activeScreenFlow = MutableStateFlow(SavedNavState.SCREEN_LIBRARY)
    private val lyricsFromNowPlayingFlow = MutableStateFlow(false)
    private val navRestoredFlow = MutableStateFlow(false)
    private val navRestoredSignal = CompletableDeferred<Unit>()
    private val scrollPositionsLock = Any()
    private val scrollPositionsCache = LinkedHashMap<String, ScrollPos>()
    private var scrollSaveJob: Job? = null
    private val activeArtFlow = MutableStateFlow<Pair<Long, Bitmap?>?>(null)
    private val lyricsAlertFlow = MutableStateFlow<LyricsAlert?>(null)

    private var initialQueueSeeded = false
    private var appOpenAutoPlayHandled = false
    private val probedLyricsTrackIds = HashSet<Long>()
    private var lyricsProbeJob: Job? = null
    private var lyricsAlertTimerJob: Job? = null
    private var libraryScanJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    @Volatile private var lastLibraryScanMs = 0L
    private var mediaStoreObserver: ContentObserver? = null

    val autoPlayConfig: StateFlow<AutoPlayConfig> = AutoPlayStore.observeConfig(app.applicationContext)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AutoPlayConfig(),
        )

    private val localDetectedDevicesFlow = MutableStateFlow(
        AudioDeviceHelper.getKnownAudioDevices(app.applicationContext)
    )
    val detectedAudioDevices: StateFlow<List<ConnectedAudioDevice>> = combine(
        localDetectedDevicesFlow,
        PlaybackService.connectedDevicesFlow,
    ) { local, live ->
        live ?: local
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList(),
    )

    @OptIn(FlowPreview::class)
    private val debouncedQueryFlow = queryFlow.debounce { q -> if (q.isEmpty()) 0L else 80L }

    private val filterFlow = combine(
        selectedCollectionIdFlow,
        LibraryPrefs.observeSort(app.applicationContext),
        LibraryPrefs.observeSortAscending(app.applicationContext),
        debouncedQueryFlow,
        folderFilterFlow,
        LibraryPrefs.observeFolderView(app.applicationContext),
        openFolderNameFlow,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        FilterParams(
            selectedCollectionId = arr[0] as String,
            sortMode = arr[1] as SortMode,
            sortAscending = arr[2] as Boolean,
            query = arr[3] as String,
            folderFilter = arr[4] as String,
            folderViewEnabled = arr[5] as Boolean,
            openFolderName = arr[6] as String?,
        )
    }

    private val settingsFlow = combine(
        LibraryPrefs.observeLanguage(app.applicationContext),
        LibraryPrefs.observeListDisplayPrefs(app.applicationContext),
        navRestoredFlow,
        activeScreenFlow,
        lyricsFromNowPlayingFlow,
    ) { lang, displayPrefs, restored, activeScreen, lyricsFromNp ->
        SettingsData(lang, displayPrefs, restored, activeScreen, lyricsFromNp)
    }

    private val libraryDataFlow = combine(
        rawTracksFlow,
        CollectionRepository.observe(app.applicationContext),
        CollectionRepository.observeTrashIds(app.applicationContext),
        CollectionRepository.observeBlacklistedIds(app.applicationContext),
    ) { tracks, collections, trash, blacklist ->
        LibraryData(tracks, collections, trash, blacklist)
    }

    private val evalSignalsFlow = combine(
        PlaybackPrefs.observeHistory(app.applicationContext).distinctUntilChanged(),
        PlaybackPrefs.observePositions(app.applicationContext)
            .map { m -> m.filterValues { it > 1_000L }.mapValues { 2_000L } }
            .distinctUntilChanged(),
        BookmarkStore.observeAll(app.applicationContext)
            .map { it.keys }
            .distinctUntilChanged(),
        LyricsCache.observeIndex(app.applicationContext).distinctUntilChanged(),
    ) { history, inProgress, bookmarkedIds, lyricsIndex ->
        EvalSignals(history, inProgress, bookmarkedIds, lyricsIndex)
    }

    private val computedLibraryFlow = combine(
        hasPermissionFlow,
        libraryDataFlow,
        filterFlow,
        evalSignalsFlow,
    ) { hasPerm, lib, filter, sig ->
        val tracks = lib.tracks
        val collections = lib.collections
        val trashed = lib.trashedIds
        val blacklisted = lib.blacklistedIds

        val selectedColl = collections.firstOrNull { it.id == filter.selectedCollectionId }
            ?: collections.firstOrNull()

        val favorites = (collections.firstOrNull { it.id == CollectionRepository.FAVORITES_ID }
            ?.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()

        val evalCtx = RuleEvalContext(
            playedIds = sig.history.playedIds,
            playCounts = sig.history.playCounts,
            skipCounts = sig.history.skipCounts,
            savedPositions = sig.inProgressPositions,
            favoriteIds = favorites,
            bookmarkedIds = sig.bookmarkedIds,
            anyLyricsIds = sig.lyricsIndex.anyIds,
            syncedLyricsIds = sig.lyricsIndex.syncedIds,
            manualPlaylistTrackIds = CollectionRepository.buildManualPlaylistTrackIds(collections),
        )

        val excludedIds = if (tracks != null) {
            CollectionRepository.computeExcludedIds(tracks, collections, trashed, blacklisted, evalCtx)
        } else emptySet()

        val activeFolderFilter = if (filter.folderViewEnabled) {
            filter.openFolderName.orEmpty()
        } else {
            filter.folderFilter
        }

        val inCollection = if (tracks == null) null else {
            val ownExcluded = when {
                selectedColl?.id == CollectionRepository.ALL_ID -> emptySet()
                selectedColl?.excludeFromOthers == true -> {
                    val ownIds = CollectionRepository.resolveTracks(
                        tracks, selectedColl, trashed, blacklisted, emptySet(), evalCtx
                    ).mapTo(HashSet()) { it.id }
                    excludedIds - ownIds
                }
                else -> excludedIds
            }

            selectedColl?.let {
                CollectionRepository.resolveTracks(tracks, it, trashed, blacklisted, ownExcluded, evalCtx)
            } ?: tracks.filter {
                it.id !in trashed && it.id !in blacklisted
            }
        }

        val q = filter.query.trim().lowercase()

        val folderItems = if (inCollection == null) emptyList() else {
            inCollection.asSequence()
                .filter { t ->
                    t.folder.isNotEmpty() && (q.isEmpty() || matchesSearch(t, q))
                }
                .groupBy { it.folder }
                .map { (name, list) ->
                    FolderInfo(
                        name = name,
                        trackCount = list.size,
                        totalDurationMs = list.sumOf { it.durationMs.coerceAtLeast(0L) },
                        trackIds = list.mapTo(HashSet(list.size)) { it.id },
                    )
                }
                .sortedWith { a, b -> a.name.compareTo(b.name, ignoreCase = true) }
        }

        val visible = inCollection?.let { pool ->
            val cmp = comparatorFor(filter.sortMode, filter.sortAscending)
            pool.asSequence()
                .filter { t ->
                    (activeFolderFilter.isEmpty() || t.folder == activeFolderFilter) &&
                        (q.isEmpty() || matchesSearch(t, q))
                }
                .sortedWith(cmp)
                .toList()
        }

        val counts = if (tracks == null) emptyMap() else {
            collections.associate { c ->
                val ownExcl = when {
                    c.id == CollectionRepository.ALL_ID -> emptySet()
                    c.excludeFromOthers -> {
                        val ownIds = CollectionRepository.resolveTracks(
                            tracks, c, trashed, blacklisted, emptySet(), evalCtx
                        ).mapTo(HashSet()) { it.id }
                        excludedIds - ownIds
                    }
                    else -> excludedIds
                }
                c.id to CollectionRepository.resolveTracks(
                    tracks, c, trashed, blacklisted, ownExcl, evalCtx
                ).size
            }
        }

        val folders = tracks?.asSequence()
            ?.map { it.folder }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.sortedWith { a, b -> a.compareTo(b, ignoreCase = true) }
            ?.toList()
            ?: emptyList()

        ComputedLibrary(
            hasPermission = hasPerm,
            lib = lib,
            selectedCollectionId = selectedColl?.id ?: CollectionRepository.ALL_ID,
            favorites = favorites,
            sortMode = filter.sortMode,
            sortAscending = filter.sortAscending,
            query = filter.query,
            folderFilter = filter.folderFilter,
            folderViewEnabled = filter.folderViewEnabled,
            openFolderName = filter.openFolderName,
            folderItems = folderItems,
            folders = folders,
            visibleTracks = visible,
            collectionCounts = counts,
            evalContext = evalCtx,
        )
    }.flowOn(Dispatchers.Default)

    private val playbackLiteFlow = playbackRepository.state
        .map { PlaybackLite(it.trackId, it.isPlaying, it.shuffleEnabled) }
        .distinctUntilChanged()

    private val auxFlow = combine(
        PlaybackPrefs.observePositions(app.applicationContext),
        BookmarkStore.observeAll(app.applicationContext),
        playbackLiteFlow,
        activeArtFlow,
        lyricsAlertFlow,
    ) { positions, bookmarks, playback, activeArt, lyricsAlert ->
        AuxData(positions, bookmarks, playback, activeArt, lyricsAlert)
    }

    val uiState: StateFlow<MariaUiState> = combine(
        computedLibraryFlow,
        auxFlow,
        settingsFlow,
    ) { comp, aux, settings ->
        val tracks = comp.lib.tracks
        val activeId = aux.playback.trackId
        val activeTrack = activeId?.let { id -> tracks?.firstOrNull { it.id == id } }
        val resolvedLang = AppLanguage.resolve(settings.language)

        MariaUiState(
            hasAudioPermission = comp.hasPermission,
            tracks = tracks,
            scanning = comp.hasPermission && tracks == null,
            collections = comp.lib.collections,
            selectedCollectionId = comp.selectedCollectionId,
            trashedIds = comp.lib.trashedIds,
            blacklistedIds = comp.lib.blacklistedIds,
            favorites = comp.favorites,
            savedPositions = aux.positions,
            bookmarks = aux.bookmarks,
            sortMode = comp.sortMode,
            sortAscending = comp.sortAscending,
            query = comp.query,
            folderFilter = comp.folderFilter,
            folderViewEnabled = comp.folderViewEnabled,
            openFolderName = comp.openFolderName,
            folderItems = comp.folderItems,
            folders = comp.folders,
            listDisplayPrefs = settings.displayPrefs,
            visibleTracks = comp.visibleTracks,
            collectionCounts = comp.collectionCounts,
            playback = aux.playback,
            activeTrack = activeTrack,
            activeArt = if (aux.activeArt?.first == activeId) aux.activeArt?.second else null,
            lyricsAlert = aux.lyricsAlert?.takeIf { it.trackId == activeId },
            language = settings.language,
            strings = stringsFor(settings.language),
            isRtl = resolvedLang.isRtl,
            navRestored = settings.navRestored,
            activeScreen = settings.activeScreen,
            lyricsFromNowPlaying = settings.lyricsFromNowPlaying,
            ruleEvalContext = comp.evalContext,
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
            try {
                CollectionRepository.initializeIfNeeded(ctx)
                CollectionRepository.ensureTrash(ctx)
                CollectionRepository.ensureSystemDefaults(ctx)
                CollectionRepository.migrateDefaultLabelsToEmoji(ctx)
                val nav = LibraryPrefs.readNavState(ctx)
                synchronized(scrollPositionsLock) {
                    scrollPositionsCache.clear()
                    scrollPositionsCache.putAll(nav.scrollPositions)
                }
                selectedCollectionIdFlow.value = nav.selectedCollectionId
                openFolderNameFlow.value = nav.openFolderName
                activeScreenFlow.value = nav.activeScreen
                lyricsFromNowPlayingFlow.value = nav.lyricsFromNowPlaying
                navRestoredFlow.value = true
                val apCfg = AutoPlayStore.snapshot(ctx)
                AlarmScheduler.syncAll(ctx, apCfg)
                PlaybackService.syncMonitorService(ctx, apCfg.global.keepBackgroundMonitor)
            } finally {
                navRestoredSignal.complete(Unit)
            }
        }
        if (hasPermissionFlow.value) {
            scanLibrary(nudgeDownloads = true)
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (!hasPermissionFlow.value) return
                mediaObserverDebounceJob?.cancel()
                mediaObserverDebounceJob = viewModelScope.launch {
                    delay(450L)
                    scanLibrary(nudgeDownloads = false)
                }
            }
        }
        mediaStoreObserver = observer
        try {
            ctx.contentResolver.registerContentObserver(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                true,
                observer,
            )
        } catch (_: Exception) {
        }
        // Load cover art & trigger quiet background lyrics check on track change
        viewModelScope.launch {
            combine(
                playbackLiteFlow.map { it.trackId }.distinctUntilChanged(),
                rawTracksFlow,
            ) { tid, tracks -> tid to tracks }
                .collect { (tid, tracks) ->
                    if (tid == null) {
                        activeArtFlow.value = null
                        lyricsAlertFlow.value = null
                        lyricsProbeJob?.cancel()
                        return@collect
                    }
                    val track = tracks?.firstOrNull { it.id == tid } ?: return@collect
                    if (activeArtFlow.value?.first != tid) {
                        val bmp = AlbumArtCache.get(ctx, tid, track.contentUri)
                        activeArtFlow.value = tid to bmp
                    }
                    maybeProbeLyricsQuietly(track)
                }
        }
    }

    private fun maybeProbeLyricsQuietly(track: Track) {
        val tid = track.id
        if (tid in probedLyricsTrackIds) return
        probedLyricsTrackIds += tid
        lyricsProbeJob?.cancel()
        lyricsAlertTimerJob?.cancel()
        lyricsAlertFlow.value = null

        val ctx = getApplication<Application>().applicationContext
        lyricsProbeJob = viewModelScope.launch {
            delay(1_100L)
            if (playbackRepository.state.value.trackId != tid) return@launch
            val cached = LyricsCache.read(ctx, tid)
            if (cached.hasLyrics) return@launch
            val existingProbe = LyricsProbeCache.get(tid)
            if (existingProbe != null && existingProbe.isNotEmpty()) {
                showAutoLyricsPill(tid, track.title)
                return@launch
            }
            val norm = QueryNormalizer.normalize(track.title, track.artist.orEmpty(), track.filename)
            if (norm.title.isBlank()) return@launch
            val results = runCatching {
                LyricsFetcher(
                    lrclibTimeoutMs = 3500,
                    geniusTimeoutMs = 4000,
                    ovhTimeoutMs = 2500,
                    totalBudgetMs = 5500L,
                ).fetchAll(
                    title = norm.title,
                    artist = norm.artist,
                    durationSec = (track.durationMs / 1000L).toInt(),
                    respectCooldown = true,
                )
            }.getOrNull().orEmpty()
            if (results.isNotEmpty() && playbackRepository.state.value.trackId == tid) {
                LyricsProbeCache.put(tid, results)
                showAutoLyricsPill(tid, track.title)
            }
        }
    }

    private fun showAutoLyricsPill(trackId: Long, title: String) {
        lyricsAlertFlow.value = LyricsAlert(trackId, title)
        lyricsAlertTimerJob?.cancel()
        lyricsAlertTimerJob = viewModelScope.launch {
            delay(6_500L)
            if (lyricsAlertFlow.value?.trackId == trackId) {
                lyricsAlertFlow.value = null
            }
        }
    }

    fun dismissLyricsAlert() {
        lyricsAlertTimerJob?.cancel()
        lyricsAlertFlow.value = null
    }

    fun onPermissionGranted() {
        hasPermissionFlow.value = true
        scanLibrary(nudgeDownloads = true)
    }

    fun refreshLibraryOnResume() {
        val ctx = getApplication<Application>().applicationContext
        val hasPermNow = LibraryScanner.hasAudioPermission(ctx)
        val prevPerm = hasPermissionFlow.value
        hasPermissionFlow.value = hasPermNow
        if (!hasPermNow) return
        val now = SystemClock.elapsedRealtime()
        if (!prevPerm || rawTracksFlow.value == null || (now - lastLibraryScanMs) >= 800L) {
            scanLibrary(nudgeDownloads = true)
        }
    }

    fun scanLibrary(nudgeDownloads: Boolean = false) {
        val ctx = getApplication<Application>().applicationContext
        if (!LibraryScanner.hasAudioPermission(ctx)) return
        libraryScanJob?.cancel()
        libraryScanJob = viewModelScope.launch {
            if (nudgeDownloads) {
                val knownNames = rawTracksFlow.value
                    ?.mapNotNullTo(HashSet()) { it.filename.takeIf { f -> f.isNotBlank() } }
                    ?: emptySet()
                LibraryScanner.nudgeRecentDownloadsMediaScanner(ctx, knownNames)
            }
            val scanned = LibraryScanner.scan(ctx)
            lastLibraryScanMs = SystemClock.elapsedRealtime()
            navRestoredSignal.await()
            if (rawTracksFlow.value != scanned) {
                rawTracksFlow.value = scanned
            }
            val activeId = playbackRepository.state.value.trackId
            if (activeId != null && activeArtFlow.value?.first != activeId) {
                scanned.firstOrNull { it.id == activeId }?.let { t ->
                    val bmp = AlbumArtCache.get(ctx, activeId, t.contentUri)
                    activeArtFlow.value = activeId to bmp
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
                navRestoredSignal.await()
                val allList = rawTracksFlow.value ?: return@launch
                if (allList.isEmpty() || initialQueueSeeded || controller.mediaItemCount > 0) return@launch
                initialQueueSeeded = true
                seedQueueForRestoredState(allList)
            }
        }
    }

    fun seedInitialQueueWhenTracksReady(controller: MediaController?) {
        val c = controller ?: return
        val allList = rawTracksFlow.value ?: return
        if (initialQueueSeeded || allList.isEmpty() || c.mediaItemCount > 0) return
        initialQueueSeeded = true
        viewModelScope.launch {
            navRestoredSignal.await()
            if (c.mediaItemCount > 0) return@launch
            seedQueueForRestoredState(allList)
        }
    }

    private suspend fun seedQueueForRestoredState(allList: List<Track>) {
        val ctx = getApplication<Application>()
        val saved = playbackRepository.readLastSession()
        val tid = saved.trackId ?: return
        val modes = playbackRepository.readSavedModes()
        val collections = CollectionRepository.snapshot(ctx)
        val trashed = CollectionRepository.trashIds(ctx)
        if (tid in trashed) return
        val blacklisted = CollectionRepository.observeBlacklistedIds(ctx).first()
        if (tid in blacklisted) return

        val sig = evalSignalsFlow.first()
        val favs = (collections.firstOrNull { it.id == CollectionRepository.FAVORITES_ID }
            ?.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()
        val evalCtx = RuleEvalContext(
            playedIds = sig.history.playedIds,
            playCounts = sig.history.playCounts,
            skipCounts = sig.history.skipCounts,
            savedPositions = sig.inProgressPositions,
            favoriteIds = favs,
            bookmarkedIds = sig.bookmarkedIds,
            anyLyricsIds = sig.lyricsIndex.anyIds,
            syncedLyricsIds = sig.lyricsIndex.syncedIds,
            manualPlaylistTrackIds = CollectionRepository.buildManualPlaylistTrackIds(collections),
        )
        val selId = selectedCollectionIdFlow.value
        val selectedColl = collections.firstOrNull { it.id == selId }
        val excludedIds = CollectionRepository.computeExcludedIds(allList, collections, trashed, blacklisted, evalCtx)
        val inCollection = selectedColl?.let { coll ->
            val ownExcl = when {
                coll.id == CollectionRepository.ALL_ID -> emptySet()
                coll.excludeFromOthers -> {
                    val ownIds = CollectionRepository.resolveTracks(
                        allList, coll, trashed, blacklisted, emptySet(), evalCtx
                    ).mapTo(HashSet()) { it.id }
                    excludedIds - ownIds
                }
                else -> excludedIds
            }
            CollectionRepository.resolveTracks(allList, coll, trashed, blacklisted, ownExcl, evalCtx)
        }
        val folderView = LibraryPrefs.observeFolderView(ctx).first()
        val openFolder = openFolderNameFlow.value.orEmpty()
        val sortMode = LibraryPrefs.readSort(ctx)
        val sortAsc = LibraryPrefs.observeSortAscending(ctx).first()
        val scopedList = inCollection?.let { pool ->
            val filtered = if (folderView && openFolder.isNotEmpty()) {
                pool.filter { it.folder == openFolder }
            } else pool
            filtered.sortedWith(comparatorFor(sortMode, sortAsc))
        }
        val nonTrashed = allList
            .filter { it.id !in trashed && it.id !in blacklisted }
            .sortedWith(comparatorFor(sortMode, sortAsc))
        val targetList = scopedList?.takeIf { vis -> vis.any { it.id == tid } }
            ?: inCollection?.sortedWith(comparatorFor(sortMode, sortAsc))?.takeIf { vis -> vis.any { it.id == tid } }
            ?: nonTrashed
        val idx = targetList.indexOfFirst { it.id == tid }
        if (idx >= 0) {
            val pos = PlaybackPrefs.readPosition(ctx, tid) ?: saved.positionMs
            playbackRepository.seedInitialQueueIfEmpty(
                tracks = targetList,
                startIndex = idx,
                startPositionMs = pos,
                shuffleEnabled = modes.shuffleEnabled,
                repeatMode = modes.repeatMode,
            )
        }
    }

    fun onTrackDeletedBroadcast(deletedUri: String?, trackId: Long) {
        onTracksDeletedBroadcast(
            deletedUris = listOfNotNull(deletedUri),
            trackIds = if (trackId > 0L) setOf(trackId) else emptySet(),
        )
    }

    fun onTracksDeletedBroadcast(deletedUris: List<String>, trackIds: Set<Long>) {
        if (trackIds.isNotEmpty()) {
            playbackRepository.clearEphemeralStateForTracks(trackIds)
        }
        if (deletedUris.isNotEmpty() || trackIds.isNotEmpty()) {
            val uriSet = deletedUris.toHashSet()
            rawTracksFlow.value = rawTracksFlow.value?.filterNot {
                it.contentUri in uriSet || it.id in trackIds
            }
        }
        if (trackIds.isNotEmpty()) {
            viewModelScope.launch {
                val ctx = getApplication<Application>()
                CollectionRepository.permanentDeleteMultiple(ctx, trackIds)
                PlaybackPrefs.clearPositions(ctx, trackIds)
                PlaybackPrefs.clearSessionIfMatches(ctx, trackIds)
            }
        }
    }

    fun selectCollection(id: String) {
        selectedCollectionIdFlow.value = id
        openFolderNameFlow.value = null
        viewModelScope.launch { LibraryPrefs.saveSelectedCollection(getApplication(), id) }
    }

    fun setQuery(q: String) { queryFlow.value = q }
    fun setFolderFilter(folder: String) { folderFilterFlow.value = folder }

    fun setFolderView(enabled: Boolean) {
        if (!enabled) openFolderNameFlow.value = null
        viewModelScope.launch { LibraryPrefs.saveFolderView(getApplication(), enabled) }
    }

    fun openFolder(folderName: String?) {
        openFolderNameFlow.value = folderName
        viewModelScope.launch { LibraryPrefs.saveOpenFolder(getApplication(), folderName) }
    }

    fun setActiveScreen(screen: String, lyricsFromNowPlaying: Boolean = lyricsFromNowPlayingFlow.value) {
        activeScreenFlow.value = screen
        lyricsFromNowPlayingFlow.value = lyricsFromNowPlaying
        if (screen == SavedNavState.SCREEN_LIBRARY ||
            screen == SavedNavState.SCREEN_NOW_PLAYING ||
            screen == SavedNavState.SCREEN_LYRICS
        ) {
            viewModelScope.launch {
                LibraryPrefs.saveActiveScreen(getApplication(), screen, lyricsFromNowPlaying)
            }
        }
    }

    fun getSavedScrollPosition(key: String): ScrollPos =
        synchronized(scrollPositionsLock) { scrollPositionsCache[key] ?: ScrollPos() }

    fun saveScrollPosition(key: String, index: Int, offset: Int, flushImmediately: Boolean = false) {
        val snapshot: Map<String, ScrollPos>
        synchronized(scrollPositionsLock) {
            if (index <= 0 && offset <= 0) {
                if (scrollPositionsCache.remove(key) == null && !flushImmediately) return
            } else {
                val next = ScrollPos(index, offset)
                if (scrollPositionsCache[key] == next && !flushImmediately) return
                scrollPositionsCache[key] = next
            }
            snapshot = LinkedHashMap(scrollPositionsCache)
        }
        if (flushImmediately) {
            scrollSaveJob?.cancel()
            viewModelScope.launch(NonCancellable) {
                LibraryPrefs.saveScrollPositions(getApplication(), snapshot)
            }
        } else {
            scrollSaveJob?.cancel()
            scrollSaveJob = viewModelScope.launch {
                delay(220L)
                LibraryPrefs.saveScrollPositions(getApplication(), snapshot)
            }
        }
    }

    fun setSortMode(mode: SortMode) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val curMode = uiState.value.sortMode
            if (curMode == mode) {
                LibraryPrefs.saveSortAscending(ctx, !uiState.value.sortAscending)
            } else {
                LibraryPrefs.saveSort(ctx, mode)
                val defaultAsc = mode != SortMode.RECENT
                LibraryPrefs.saveSortAscending(ctx, defaultAsc)
            }
        }
    }

    fun toggleSortDirection() {
        viewModelScope.launch {
            LibraryPrefs.saveSortAscending(getApplication(), !uiState.value.sortAscending)
        }
    }

    fun setListDisplayPrefs(prefs: ListDisplayPrefs) {
        viewModelScope.launch {
            LibraryPrefs.saveListDisplayPrefs(getApplication(), prefs)
        }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { LibraryPrefs.saveLanguage(getApplication(), lang) }
    }

    fun onTrackClick(track: Track) {
        val list = uiState.value.visibleTracks ?: return
        playbackRepository.playOrToggleTrack(list, track)
    }

    fun toggleShuffle() {
        val list = uiState.value.visibleTracks ?: emptyList()
        playbackRepository.toggleShuffle(list)
    }

    fun toggleFavorite(trackId: Long) {
        viewModelScope.launch { CollectionRepository.toggleFavorite(getApplication(), trackId) }
    }

    private fun activePlaylistQueueForRemoval(): List<Track>? {
        val snap = uiState.value
        if (snap.activeScreen != SavedNavState.SCREEN_LIBRARY) return null
        if (snap.selectedCollectionId == CollectionRepository.ALL_ID ||
            snap.selectedCollectionId == CollectionRepository.TRASH_ID
        ) return null
        return snap.visibleTracks
    }

    fun trashTrack(trackId: Long): Boolean {
        val hasRemaining = playbackRepository.removeTracksFromQueueAndAdvance(
            trackIds = setOf(trackId),
            preferredQueue = activePlaylistQueueForRemoval(),
        )
        viewModelScope.launch { CollectionRepository.trash(getApplication(), trackId) }
        return hasRemaining
    }

    fun trashTracks(trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        playbackRepository.removeTracksFromQueueAndAdvance(
            trackIds = trackIds.toSet(),
            preferredQueue = activePlaylistQueueForRemoval(),
        )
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

    fun reorderCollections(orderedIds: List<String>) {
        viewModelScope.launch {
            CollectionRepository.reorderCollections(getApplication(), orderedIds)
        }
    }

    fun removeTracksFromCollection(collectionId: String, trackIds: Set<Long>) {
        viewModelScope.launch {
            CollectionRepository.removeTracks(getApplication(), collectionId, trackIds)
        }
    }

    fun clearCollectionOverrides(collectionId: String) {
        viewModelScope.launch {
            CollectionRepository.clearOverrides(getApplication(), collectionId)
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

    fun refreshDetectedDevices() {
        val ctx = getApplication<Application>()
        val known = AudioDeviceHelper.getKnownAudioDevices(ctx)
        localDetectedDevicesFlow.value = known
        PlaybackService.refreshDevices(ctx)
    }

    fun setAutoPlayMasterEnabled(enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            AutoPlayStore.updateGlobalSettings(ctx) { it.copy(masterEnabled = enabled) }
            AlarmScheduler.syncAll(ctx, AutoPlayStore.snapshot(ctx))
        }
    }

    fun saveDeviceRule(rule: DeviceRule) {
        viewModelScope.launch {
            AutoPlayStore.saveDeviceRule(getApplication(), rule)
        }
    }

    fun deleteDeviceRule(ruleId: String) {
        viewModelScope.launch {
            AutoPlayStore.deleteDeviceRule(getApplication(), ruleId)
        }
    }

    fun toggleDeviceRule(rule: DeviceRule, enabled: Boolean) {
        viewModelScope.launch {
            AutoPlayStore.saveDeviceRule(getApplication(), rule.copy(enabled = enabled))
        }
    }

    fun saveAlarm(alarm: ScheduledAlarm) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            AutoPlayStore.saveAlarm(ctx, alarm)
            AlarmScheduler.syncAll(ctx, AutoPlayStore.snapshot(ctx))
        }
    }

    fun deleteAlarm(alarmId: String) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            AlarmScheduler.cancelAlarm(ctx, alarmId)
            AutoPlayStore.deleteAlarm(ctx, alarmId)
        }
    }

    fun toggleAlarm(alarmId: String, enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            AutoPlayStore.toggleAlarm(ctx, alarmId, enabled)
            AlarmScheduler.syncAll(ctx, AutoPlayStore.snapshot(ctx))
        }
    }

    fun testAlarmNow(alarm: ScheduledAlarm) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            AutoPlayStore.saveAlarm(ctx, alarm)
            val intent = PlaybackService.buildAlarmTriggerIntent(ctx, alarm.id, isSnooze = false)
            try {
                ContextCompat.startForegroundService(ctx, intent)
            } catch (_: Exception) {
                ctx.startService(intent)
            }
        }
    }

    fun saveSensorRule(rule: SensorTriggerRule) {
        viewModelScope.launch {
            AutoPlayStore.saveSensorRule(getApplication(), rule)
        }
    }

    fun updateAutoPlayGlobal(transform: (AutoPlayGlobalSettings) -> AutoPlayGlobalSettings) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            AutoPlayStore.updateGlobalSettings(ctx, transform)
            val snap = AutoPlayStore.snapshot(ctx)
            AlarmScheduler.syncAll(ctx, snap)
            PlaybackService.syncMonitorService(ctx, snap.global.keepBackgroundMonitor)
        }
    }

    fun clearAutoPlayLogs() {
        viewModelScope.launch {
            AutoPlayStore.clearLog(getApplication())
        }
    }

    fun playCollectionInCarMode(collection: Collection) {
        selectCollection(collection.id)
        val snap = uiState.value
        val allTracks = snap.tracks ?: return
        val resolved = CollectionRepository.resolveTracks(
            allTracks = allTracks,
            collection = collection,
            trashedIds = snap.trashedIds,
            blacklistedIds = snap.blacklistedIds,
            evalContext = snap.ruleEvalContext,
        )
        val sorted = resolved.sortedWith(comparatorFor(snap.sortMode, snap.sortAscending))
        if (sorted.isNotEmpty()) {
            playbackRepository.playQueueImmediately(sorted, 0)
        }
    }

    fun maybeTriggerAppOpenAutoPlay(controller: MediaController?) {
        if (appOpenAutoPlayHandled || controller == null) return
        val tracks = uiState.value.tracks ?: return
        if (tracks.isEmpty()) return
        appOpenAutoPlayHandled = true

        val cfg = autoPlayConfig.value
        if (!cfg.global.masterEnabled) return
        val appOpenRule = cfg.sensorRules.firstOrNull {
            it.type == TriggerType.APP_OPEN && it.enabled
        } ?: return

        if (playbackRepository.state.value.isPlaying) return

        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val colId = appOpenRule.collectionId
            if (colId.isNullOrBlank()) {
                delay(250L)
                if (!playbackRepository.state.value.isPlaying) {
                    playbackRepository.togglePlayPause()
                    AutoPlayStore.appendLog(ctx, "APP_OPEN", "MariaPlayer", "Resumed queue")
                }
            } else {
                val snap = uiState.value
                val coll = snap.collections.firstOrNull { it.id == colId } ?: return@launch
                val resolved = CollectionRepository.resolveTracks(
                    allTracks = tracks,
                    collection = coll,
                    trashedIds = snap.trashedIds,
                    blacklistedIds = snap.blacklistedIds,
                    evalContext = snap.ruleEvalContext,
                )
                if (resolved.isNotEmpty()) {
                    val queue = if (appOpenRule.shuffle) resolved.shuffled() else resolved
                    playbackRepository.playQueueImmediately(queue, 0)
                    AutoPlayStore.appendLog(ctx, "APP_OPEN", coll.label, "Started playlist")
                }
            }
        }
    }

    override fun onCleared() {
        mediaStoreObserver?.let { obs ->
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(obs)
            } catch (_: Exception) {
            }
        }
        mediaStoreObserver = null
        playbackRepository.dispose()
        super.onCleared()
    }
}

private fun matchesSearch(t: Track, q: String): Boolean =
    t.title.lowercase().contains(q) ||
        t.artist?.lowercase()?.contains(q) == true ||
        t.album?.lowercase()?.contains(q) == true ||
        t.filename.lowercase().contains(q) ||
        t.folder.lowercase().contains(q)

fun comparatorFor(mode: SortMode, ascending: Boolean): Comparator<Track> {
    val base = Comparator<Track> { a, b ->
        when (mode) {
            SortMode.TITLE -> a.title.compareTo(b.title, ignoreCase = true)
            SortMode.ARTIST -> {
                val c = (a.artist ?: "\uFFFF").compareTo(b.artist ?: "\uFFFF", ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.ALBUM -> {
                val c = (a.album ?: "\uFFFF").compareTo(b.album ?: "\uFFFF", ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.FILENAME -> {
                val fa = a.filename.ifBlank { a.title }
                val fb = b.filename.ifBlank { b.title }
                val c = fa.compareTo(fb, ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.FOLDER -> {
                val c = a.folder.compareTo(b.folder, ignoreCase = true)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.RECENT -> {
                val c = a.dateAddedSec.compareTo(b.dateAddedSec)
                if (c != 0) c else a.id.compareTo(b.id)
            }
            SortMode.DURATION -> {
                val c = a.durationMs.compareTo(b.durationMs)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
            SortMode.SIZE -> {
                val c = a.sizeBytes.compareTo(b.sizeBytes)
                if (c != 0) c else a.title.compareTo(b.title, ignoreCase = true)
            }
        }
    }
    return if (ascending) base else base.reversed()
}
