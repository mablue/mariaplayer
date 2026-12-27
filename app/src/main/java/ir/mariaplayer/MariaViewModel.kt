package ir.mariaplayer

import android.app.Application
import android.database.ContentObserver
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.session.MediaController
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AutoPlayConfig
import ir.mariaplayer.autoplay.AutoPlayGlobalSettings
import ir.mariaplayer.autoplay.AutoPlayStore
import ir.mariaplayer.autoplay.ConnectedAudioDevice
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.SensorTriggerRule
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
import ir.mariaplayer.feeds.FeedConfig
import ir.mariaplayer.feeds.FeedFetchResult
import ir.mariaplayer.feeds.FeedRepository
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.AppStrings
import ir.mariaplayer.i18n.EnglishStrings
import ir.mariaplayer.i18n.stringsFor
import ir.mariaplayer.lyrics.LyricsCache
import ir.mariaplayer.lyrics.LyricsFetcher
import ir.mariaplayer.lyrics.LyricsIndex
import ir.mariaplayer.lyrics.LyricsProbeCache
import ir.mariaplayer.playback.PlaybackRepository
import ir.mariaplayer.playback.PlaybackService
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
    val feedConfig: FeedConfig = FeedConfig(),
    val syncingFeedIds: Set<String> = emptySet(),
    val allFeedTracks: List<Track> = emptyList(),
    val globalSortMode: SortMode = SortMode.TITLE,
    val globalSortAscending: Boolean = true,
    val feedSortOverrides: Map<String, Pair<SortMode, Boolean>> = emptyMap(),
) {
    fun sortFor(collection: Collection?): Pair<SortMode, Boolean> =
        LibraryPrefs.effectiveSortFor(collection, globalSortMode, globalSortAscending, feedSortOverrides)
}

private data class FilterParams(
    val selectedCollectionId: String,
    val sortMode: SortMode,
    val sortAscending: Boolean,
    val query: String,
    val folderFilter: String,
    val folderViewEnabled: Boolean,
    val openFolderName: String?,
    val feedSortOverrides: Map<String, Pair<SortMode, Boolean>>,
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
    val feedConfig: FeedConfig,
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
    val globalSortMode: SortMode,
    val globalSortAscending: Boolean,
    val feedSortOverrides: Map<String, Pair<SortMode, Boolean>>,
    val query: String,
    val folderFilter: String,
    val folderViewEnabled: Boolean,
    val openFolderName: String?,
    val folderItems: List<FolderInfo>,
    val folders: List<String>,
    val visibleTracks: List<Track>?,
    val collectionCounts: Map<String, Int>,
    val evalContext: RuleEvalContext,
    val allFeedTracks: List<Track>,
)

private data class AuxData(
    val positions: Map<Long, Long>,
    val bookmarks: Map<Long, List<TrackBookmark>>,
    val playback: PlaybackLite,
    val activeArt: Pair<Long, Bitmap?>?,
    val lyricsAlert: LyricsAlert?,
    val syncingFeedIds: Set<String> = emptySet(),
)

class MariaViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx = app.applicationContext
    val playbackRepository = PlaybackRepository(ctx)

    private val hasPermissionFlow = MutableStateFlow(LibraryScanner.hasAudioPermission(ctx))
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

    private val feedCoordinator = FeedSyncCoordinator(
        appContext = ctx,
        scope = viewModelScope,
        onSelectCollectionId = { selectedCollectionIdFlow.value = it },
        collectionsProvider = { uiState.value.collections },
    )

    private var initialQueueSeeded = false
    private val probedLyricsTrackIds = HashSet<Long>()
    private var lyricsProbeJob: Job? = null
    private var lyricsAlertTimerJob: Job? = null
    private var libraryScanJob: Job? = null
    private var mediaObserverDebounceJob: Job? = null
    @Volatile private var lastLibraryScanMs = 0L
    private var mediaStoreObserver: ContentObserver? = null

    @OptIn(FlowPreview::class)
    private val debouncedQueryFlow = queryFlow.debounce { q -> if (q.isEmpty()) 0L else 80L }

    private val filterFlow = combine(
        selectedCollectionIdFlow,
        LibraryPrefs.observeSort(ctx),
        LibraryPrefs.observeSortAscending(ctx),
        debouncedQueryFlow,
        folderFilterFlow,
        LibraryPrefs.observeFolderView(ctx),
        openFolderNameFlow,
        LibraryPrefs.observeFeedSortOverrides(ctx),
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
            feedSortOverrides = arr[7] as Map<String, Pair<SortMode, Boolean>>,
        )
    }

    private val settingsFlow = combine(
        LibraryPrefs.observeLanguage(ctx),
        LibraryPrefs.observeListDisplayPrefs(ctx),
        navRestoredFlow,
        activeScreenFlow,
        lyricsFromNowPlayingFlow,
    ) { lang, displayPrefs, restored, activeScreen, lyricsFromNp ->
        SettingsData(lang, displayPrefs, restored, activeScreen, lyricsFromNp)
    }

    private val libraryDataFlow = combine(
        rawTracksFlow,
        CollectionRepository.observe(ctx),
        CollectionRepository.observeTrashIds(ctx),
        CollectionRepository.observeBlacklistedIds(ctx),
        FeedRepository.observe(ctx),
    ) { tracks, collections, trash, blacklist, feedCfg ->
        LibraryData(tracks, collections, trash, blacklist, feedCfg)
    }

    private val evalSignalsFlow = combine(
        PlaybackPrefs.observeHistory(ctx).distinctUntilChanged(),
        PlaybackPrefs.observePositions(ctx)
            .map { m -> m.filterValues { it > 1_000L }.mapValues { 2_000L } }
            .distinctUntilChanged(),
        BookmarkStore.observeAll(ctx).map { it.keys }.distinctUntilChanged(),
        LyricsCache.observeIndex(ctx).distinctUntilChanged(),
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

        val feedTracksByFeedId = LibraryTrackResolver.buildFeedTracksByFeedId(lib.feedConfig)
        val allFeedTracks = feedTracksByFeedId.values.flatten().distinctBy { it.id }

        val excludedIds = if (tracks != null) {
            CollectionRepository.computeExcludedIds(tracks, collections, trashed, blacklisted, evalCtx)
        } else emptySet()

        val activeFolderFilter = if (filter.folderViewEnabled) {
            filter.openFolderName.orEmpty()
        } else {
            filter.folderFilter
        }

        val inCollection = if (tracks == null) {
            if (selectedColl?.rule is CollectionRule.Feed) {
                CollectionRepository.resolveTracks(
                    emptyList(), selectedColl, trashed, blacklisted, emptySet(), evalCtx, feedTracksByFeedId
                )
            } else null
        } else {
            selectedColl?.let {
                LibraryTrackResolver.resolveForCollection(
                    tracks, it, trashed, blacklisted, excludedIds, evalCtx, feedTracksByFeedId
                )
            } ?: tracks.filter { it.id !in trashed && it.id !in blacklisted }
        }

        val q = filter.query.trim().lowercase()
        val folderItems = inCollection?.let { LibraryTrackResolver.groupFolders(it, q) } ?: emptyList()

        val (effectiveSortMode, effectiveSortAsc) = LibraryPrefs.effectiveSortFor(
            collection = selectedColl,
            globalMode = filter.sortMode,
            globalAscending = filter.sortAscending,
            feedOverrides = filter.feedSortOverrides,
        )

        val visible = inCollection?.let { pool ->
            val cmp = comparatorFor(effectiveSortMode, effectiveSortAsc)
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
                c.id to LibraryTrackResolver.resolveForCollection(
                    tracks, c, trashed, blacklisted, excludedIds, evalCtx, feedTracksByFeedId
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
            sortMode = effectiveSortMode,
            sortAscending = effectiveSortAsc,
            globalSortMode = filter.sortMode,
            globalSortAscending = filter.sortAscending,
            feedSortOverrides = filter.feedSortOverrides,
            query = filter.query,
            folderFilter = filter.folderFilter,
            folderViewEnabled = filter.folderViewEnabled,
            openFolderName = filter.openFolderName,
            folderItems = folderItems,
            folders = folders,
            visibleTracks = visible,
            collectionCounts = counts,
            evalContext = evalCtx,
            allFeedTracks = allFeedTracks,
        )
    }.flowOn(Dispatchers.Default)

    private val playbackLiteFlow = playbackRepository.state
        .map { PlaybackLite(it.trackId, it.isPlaying, it.shuffleEnabled) }
        .distinctUntilChanged()

    private val auxFlow = combine(
        PlaybackPrefs.observePositions(ctx),
        BookmarkStore.observeAll(ctx),
        playbackLiteFlow,
        activeArtFlow,
        lyricsAlertFlow,
        feedCoordinator.syncingFeedIds,
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        AuxData(
            positions = arr[0] as Map<Long, Long>,
            bookmarks = arr[1] as Map<Long, List<TrackBookmark>>,
            playback = arr[2] as PlaybackLite,
            activeArt = arr[3] as Pair<Long, Bitmap?>?,
            lyricsAlert = arr[4] as LyricsAlert?,
            syncingFeedIds = arr[5] as Set<String>,
        )
    }

    val uiState: StateFlow<MariaUiState> = combine(
        computedLibraryFlow,
        auxFlow,
        settingsFlow,
    ) { comp, aux, settings ->
        val tracks = comp.lib.tracks
        val activeId = aux.playback.trackId
        val activeTrack = activeId?.let { id ->
            tracks?.firstOrNull { it.id == id } ?: comp.allFeedTracks.firstOrNull { it.id == id }
        }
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
            feedConfig = comp.lib.feedConfig,
            syncingFeedIds = aux.syncingFeedIds,
            allFeedTracks = comp.allFeedTracks,
            globalSortMode = comp.globalSortMode,
            globalSortAscending = comp.globalSortAscending,
            feedSortOverrides = comp.feedSortOverrides,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MariaUiState(
            hasAudioPermission = LibraryScanner.hasAudioPermission(ctx),
            scanning = LibraryScanner.hasAudioPermission(ctx),
            strings = stringsFor(AppLanguage.AUTO),
            isRtl = AppLanguage.resolve(AppLanguage.AUTO).isRtl,
        ),
    )

    private val autoPlayCoordinator = AutoPlayCoordinator(
        appContext = ctx,
        scope = viewModelScope,
        playbackRepository = playbackRepository,
        uiStateProvider = { uiState.value },
        selectCollection = ::selectCollection,
    )

    val autoPlayConfig: StateFlow<AutoPlayConfig> get() = autoPlayCoordinator.autoPlayConfig
    val detectedAudioDevices: StateFlow<List<ConnectedAudioDevice>> get() = autoPlayCoordinator.detectedAudioDevices

    init {
        viewModelScope.launch {
            try {
                CollectionRepository.initializeIfNeeded(ctx)
                CollectionRepository.ensureTrash(ctx)
                CollectionRepository.ensureSystemDefaults(ctx)
                CollectionRepository.migrateDefaultLabelsToEmoji(ctx)
                FeedRepository.ensureDefaultFeeds(ctx)
                val feedCfg = FeedRepository.snapshot(ctx)
                CollectionRepository.ensureFeedCollections(
                    ctx,
                    feedCfg.feeds.map { f ->
                        Triple(FeedRepository.feedCollectionIdFor(f.id), f.id, f.label)
                    },
                )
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
        viewModelScope.launch {
            delay(900L)
            feedCoordinator.syncDueFeedsQuietly()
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
        viewModelScope.launch {
            combine(
                playbackLiteFlow.map { it.trackId }.distinctUntilChanged(),
                rawTracksFlow,
                FeedRepository.observe(ctx),
            ) { tid, tracks, feedCfg -> Triple(tid, tracks, feedCfg) }
                .collect { (tid, tracks, feedCfg) ->
                    if (tid == null) {
                        activeArtFlow.value = null
                        lyricsAlertFlow.value = null
                        lyricsProbeJob?.cancel()
                        return@collect
                    }
                    val localTrack = tracks?.firstOrNull { it.id == tid }
                    val track = localTrack ?: feedCfg.cachedEpisodes.entries.firstNotNullOfOrNull { (fid, eps) ->
                        val ep = eps.firstOrNull { it.id == tid } ?: return@firstNotNullOfOrNull null
                        val sub = feedCfg.feeds.firstOrNull { it.id == fid }
                        ep.toTrack(sub?.label.orEmpty(), sub?.sourceType ?: FeedSourceType.PODCAST_RSS)
                    } ?: return@collect

                    val isRemote = track.contentUri.startsWith("http://", true) ||
                        track.contentUri.startsWith("https://", true)
                    if (activeArtFlow.value?.first != tid) {
                        val artUri = if (isRemote) track.artworkUrl else track.contentUri
                        val bmp = if (!artUri.isNullOrBlank()) AlbumArtCache.get(ctx, tid, artUri) else null
                        activeArtFlow.value = tid to bmp
                    }
                    if (!isRemote) {
                        maybeProbeLyricsQuietly(track)
                    }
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
                val allList = rawTracksFlow.value ?: emptyList()
                val hasFeedTracks = uiState.value.allFeedTracks.isNotEmpty()
                if ((allList.isEmpty() && !hasFeedTracks) || initialQueueSeeded || controller.mediaItemCount > 0) return@launch
                initialQueueSeeded = true
                seedQueueForRestoredState(allList)
            }
        }
    }

    fun seedInitialQueueWhenTracksReady(controller: MediaController?) {
        val c = controller ?: return
        val allList = rawTracksFlow.value ?: emptyList()
        val hasFeedTracks = uiState.value.allFeedTracks.isNotEmpty()
        if (initialQueueSeeded || (allList.isEmpty() && !hasFeedTracks) || c.mediaItemCount > 0) return
        initialQueueSeeded = true
        viewModelScope.launch {
            navRestoredSignal.await()
            if (c.mediaItemCount > 0) return@launch
            seedQueueForRestoredState(allList)
        }
    }

    private suspend fun seedQueueForRestoredState(allList: List<Track>) {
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
        val feedCfg = FeedRepository.snapshot(ctx)
        val feedTracksByFeedId = LibraryTrackResolver.buildFeedTracksByFeedId(feedCfg)
        val excludedIds = CollectionRepository.computeExcludedIds(allList, collections, trashed, blacklisted, evalCtx)
        val inCollection = selectedColl?.let { coll ->
            LibraryTrackResolver.resolveForCollection(
                allList, coll, trashed, blacklisted, excludedIds, evalCtx, feedTracksByFeedId
            )
        }
        val folderView = LibraryPrefs.observeFolderView(ctx).first()
        val openFolder = openFolderNameFlow.value.orEmpty()
        val globalSortMode = LibraryPrefs.readSort(ctx)
        val globalSortAsc = LibraryPrefs.observeSortAscending(ctx).first()
        val feedOverrides = LibraryPrefs.readFeedSortOverrides(ctx)
        val (sortMode, sortAsc) = LibraryPrefs.effectiveSortFor(
            collection = selectedColl,
            globalMode = globalSortMode,
            globalAscending = globalSortAsc,
            feedOverrides = feedOverrides,
        )
        val scopedList = inCollection?.let { pool ->
            val filtered = if (folderView && openFolder.isNotEmpty()) {
                pool.filter { it.folder == openFolder }
            } else pool
            filtered.sortedWith(comparatorFor(sortMode, sortAsc))
        }
        val nonTrashed = (allList + feedTracksByFeedId.values.flatten())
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
                CollectionRepository.permanentDeleteMultiple(ctx, trackIds)
                PlaybackPrefs.clearPositions(ctx, trackIds)
                PlaybackPrefs.clearSessionIfMatches(ctx, trackIds)
            }
        }
    }

    fun selectCollection(id: String) {
        selectedCollectionIdFlow.value = id
        openFolderNameFlow.value = null
        viewModelScope.launch {
            LibraryPrefs.saveSelectedCollection(ctx, id)
            val coll = uiState.value.collections.firstOrNull { it.id == id }
            val feedRule = coll?.rule as? CollectionRule.Feed
            if (feedRule != null) {
                feedCoordinator.maybeAutoSyncSingleFeed(feedRule.feedId, uiState.value.feedConfig)
            }
        }
    }

    fun setQuery(q: String) { queryFlow.value = q }
    fun setFolderFilter(folder: String) { folderFilterFlow.value = folder }

    fun setFolderView(enabled: Boolean) {
        if (!enabled) openFolderNameFlow.value = null
        viewModelScope.launch { LibraryPrefs.saveFolderView(ctx, enabled) }
    }

    fun openFolder(folderName: String?) {
        openFolderNameFlow.value = folderName
        viewModelScope.launch { LibraryPrefs.saveOpenFolder(ctx, folderName) }
    }

    fun setActiveScreen(screen: String, lyricsFromNowPlaying: Boolean = lyricsFromNowPlayingFlow.value) {
        activeScreenFlow.value = screen
        lyricsFromNowPlayingFlow.value = lyricsFromNowPlaying
        if (screen == SavedNavState.SCREEN_LIBRARY ||
            screen == SavedNavState.SCREEN_NOW_PLAYING ||
            screen == SavedNavState.SCREEN_LYRICS
        ) {
            viewModelScope.launch {
                LibraryPrefs.saveActiveScreen(ctx, screen, lyricsFromNowPlaying)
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
            viewModelScope.launch(NonCancellable) { LibraryPrefs.saveScrollPositions(ctx, snapshot) }
        } else {
            scrollSaveJob?.cancel()
            scrollSaveJob = viewModelScope.launch {
                delay(220L)
                LibraryPrefs.saveScrollPositions(ctx, snapshot)
            }
        }
    }

    fun setSortMode(mode: SortMode) {
        viewModelScope.launch {
            val snap = uiState.value
            val selectedColl = snap.collections.firstOrNull { it.id == snap.selectedCollectionId }
            val curMode = snap.sortMode
            val nextAsc = if (curMode == mode) !snap.sortAscending else (mode != SortMode.RECENT)
            if (selectedColl?.isFeed == true) {
                LibraryPrefs.saveFeedSortOverride(ctx, selectedColl.id, mode, nextAsc)
            } else {
                if (curMode != mode) LibraryPrefs.saveSort(ctx, mode)
                LibraryPrefs.saveSortAscending(ctx, nextAsc)
            }
        }
    }

    fun toggleSortDirection() {
        viewModelScope.launch {
            val snap = uiState.value
            val selectedColl = snap.collections.firstOrNull { it.id == snap.selectedCollectionId }
            val nextAsc = !snap.sortAscending
            if (selectedColl?.isFeed == true) {
                LibraryPrefs.saveFeedSortOverride(ctx, selectedColl.id, snap.sortMode, nextAsc)
            } else {
                LibraryPrefs.saveSortAscending(ctx, nextAsc)
            }
        }
    }

    fun setListDisplayPrefs(prefs: ListDisplayPrefs) {
        viewModelScope.launch { LibraryPrefs.saveListDisplayPrefs(ctx, prefs) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { LibraryPrefs.saveLanguage(ctx, lang) }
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
        viewModelScope.launch { CollectionRepository.toggleFavorite(ctx, trackId) }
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
        viewModelScope.launch { CollectionRepository.trash(ctx, trackId) }
        return hasRemaining
    }

    fun trashTracks(trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        playbackRepository.removeTracksFromQueueAndAdvance(
            trackIds = trackIds.toSet(),
            preferredQueue = activePlaylistQueueForRemoval(),
        )
        viewModelScope.launch {
            for (id in trackIds) CollectionRepository.trash(ctx, id)
        }
    }

    fun restoreTrack(trackId: Long) {
        viewModelScope.launch { CollectionRepository.restore(ctx, trackId) }
    }

    fun restoreAllTrash() {
        viewModelScope.launch { CollectionRepository.restoreAll(ctx) }
    }

    fun emptyTrash() {
        viewModelScope.launch { CollectionRepository.emptyTrash(ctx) }
    }

    fun createCollection(label: String, rule: CollectionRule, exclude: Boolean) {
        viewModelScope.launch {
            val id = CollectionRepository.create(ctx, label, rule, exclude)
            selectedCollectionIdFlow.value = id
        }
    }

    fun updateCollection(id: String, label: String, rule: CollectionRule, exclude: Boolean) {
        viewModelScope.launch { CollectionRepository.update(ctx, id, label, rule, exclude) }
    }

    fun reorderCollections(orderedIds: List<String>) {
        viewModelScope.launch { CollectionRepository.reorderCollections(ctx, orderedIds) }
    }

    fun removeTracksFromCollection(collectionId: String, trackIds: Set<Long>) {
        viewModelScope.launch { CollectionRepository.removeTracks(ctx, collectionId, trackIds) }
    }

    fun clearCollectionOverrides(collectionId: String) {
        viewModelScope.launch { CollectionRepository.clearOverrides(ctx, collectionId) }
    }

    fun deleteCollection(id: String) {
        viewModelScope.launch {
            val existing = uiState.value.collections.firstOrNull { it.id == id }
            val feedRule = existing?.rule as? CollectionRule.Feed
            CollectionRepository.delete(ctx, id)
            if (feedRule != null) FeedRepository.deleteSubscription(ctx, feedRule.feedId)
            if (selectedCollectionIdFlow.value == id) {
                selectedCollectionIdFlow.value = CollectionRepository.ALL_ID
            }
        }
    }

    fun refreshFeed(feedId: String) = feedCoordinator.refreshFeed(feedId)
    fun refreshAllFeeds() = feedCoordinator.refreshAllFeeds()
    fun setGlobalFeedSyncInterval(hours: Int) = feedCoordinator.setGlobalFeedSyncInterval(hours)
    fun saveFeedPlaylist(
        existingCollectionId: String? = null,
        existingFeedId: String? = null,
        label: String,
        sourceType: FeedSourceType,
        urls: List<String>,
        autoSyncHours: Int = 0,
        preloadedResult: FeedFetchResult? = null,
        artworkUrl: String? = null,
        description: String? = null,
    ) = feedCoordinator.saveFeedPlaylist(
        existingCollectionId, existingFeedId, label, sourceType, urls, autoSyncHours, preloadedResult, artworkUrl, description
    )

    fun addBookmark(trackId: Long, positionMs: Long, label: String) {
        viewModelScope.launch { BookmarkStore.addBookmark(ctx, trackId, positionMs, label) }
    }

    fun removeBookmark(trackId: Long, bookmarkId: Long) {
        viewModelScope.launch { BookmarkStore.removeBookmark(ctx, trackId, bookmarkId) }
    }

    fun refreshDetectedDevices() = autoPlayCoordinator.refreshDetectedDevices()
    fun setAutoPlayMasterEnabled(enabled: Boolean) = autoPlayCoordinator.setAutoPlayMasterEnabled(enabled)
    fun saveDeviceRule(rule: DeviceRule) = autoPlayCoordinator.saveDeviceRule(rule)
    fun deleteDeviceRule(ruleId: String) = autoPlayCoordinator.deleteDeviceRule(ruleId)
    fun toggleDeviceRule(rule: DeviceRule, enabled: Boolean) = autoPlayCoordinator.toggleDeviceRule(rule, enabled)
    fun saveAlarm(alarm: ScheduledAlarm) = autoPlayCoordinator.saveAlarm(alarm)
    fun deleteAlarm(alarmId: String) = autoPlayCoordinator.deleteAlarm(alarmId)
    fun toggleAlarm(alarmId: String, enabled: Boolean) = autoPlayCoordinator.toggleAlarm(alarmId, enabled)
    fun testAlarmNow(alarm: ScheduledAlarm) = autoPlayCoordinator.testAlarmNow(alarm)
    fun saveSensorRule(rule: SensorTriggerRule) = autoPlayCoordinator.saveSensorRule(rule)
    fun updateAutoPlayGlobal(transform: (AutoPlayGlobalSettings) -> AutoPlayGlobalSettings) =
        autoPlayCoordinator.updateAutoPlayGlobal(transform)
    fun clearAutoPlayLogs() = autoPlayCoordinator.clearAutoPlayLogs()
    fun playCollectionInCarMode(collection: Collection) = autoPlayCoordinator.playCollectionInCarMode(collection)
    fun maybeTriggerAppOpenAutoPlay(controller: MediaController?) =
        autoPlayCoordinator.maybeTriggerAppOpenAutoPlay(controller)

    override fun onCleared() {
        mediaStoreObserver?.let { obs ->
            try {
                ctx.contentResolver.unregisterContentObserver(obs)
            } catch (_: Exception) {
            }
        }
        mediaStoreObserver = null
        playbackRepository.dispose()
        super.onCleared()
    }
}
