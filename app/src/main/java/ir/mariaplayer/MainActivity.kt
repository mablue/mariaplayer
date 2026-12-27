package ir.mariaplayer

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.data.SavedNavState
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.PlaylistBuilderMode
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AudioDeviceHelper
import ir.mariaplayer.playback.ACTION_TRACK_DELETED
import ir.mariaplayer.playback.EXTRA_DELETED_TRACK_ID
import ir.mariaplayer.playback.EXTRA_DELETED_TRACK_IDS
import ir.mariaplayer.playback.EXTRA_DELETED_URI
import ir.mariaplayer.playback.EXTRA_DELETED_URIS
import ir.mariaplayer.playback.LocalPlaybackRepository
import ir.mariaplayer.playback.NowPlayingScreen
import ir.mariaplayer.playback.PlaybackNotice
import ir.mariaplayer.playback.PlaybackService
import ir.mariaplayer.playback.rememberPlayerController
import ir.mariaplayer.ui.AddToPlaylistSheet
import ir.mariaplayer.ui.AutoPlayHubScreen
import ir.mariaplayer.ui.CarModeScreen
import ir.mariaplayer.ui.CollectionRuleEditor
import ir.mariaplayer.ui.FeedEditorDialog
import ir.mariaplayer.ui.LanguagePickerDialog
import ir.mariaplayer.ui.LibraryScreen
import ir.mariaplayer.ui.ListDisplayOptionsDialog
import ir.mariaplayer.ui.LyricsDisplayScreen
import ir.mariaplayer.ui.ManageTabsDialog
import ir.mariaplayer.ui.MariaPlayerTheme
import ir.mariaplayer.ui.PermissionScreen
import ir.mariaplayer.ui.SelfTestScreen
import ir.mariaplayer.ui.UnifiedPlaylistBuilderSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: MariaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val isDark = isSystemInDarkTheme()
            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                )
            }
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            MariaPlayerTheme(darkTheme = isDark, isRtl = uiState.isRtl) {
                CompositionLocalProvider(
                    LocalStrings provides uiState.strings,
                    LocalLayoutDirection provides if (uiState.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    AppRoot(viewModel = viewModel, uiState = uiState)
                }
            }
        }
    }
}

@Composable
private fun AppRoot(
    viewModel: MariaViewModel,
    uiState: MariaUiState,
) {
    val context = LocalContext.current
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    if (Build.VERSION.SDK_INT >= 33) {
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }
        LaunchedEffect(Unit) { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    var hasBtPermission by remember {
        mutableStateOf(AudioDeviceHelper.hasBluetoothConnectPermission(context))
    }
    var canExactAlarm by remember {
        mutableStateOf(AlarmScheduler.canScheduleExactAlarms(context))
    }
    val autoPlayLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(autoPlayLifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasBtPermission = AudioDeviceHelper.hasBluetoothConnectPermission(context)
                canExactAlarm = AlarmScheduler.canScheduleExactAlarms(context)
                viewModel.refreshLibraryOnResume()
                viewModel.refreshDetectedDevices()
            }
        }
        autoPlayLifecycleOwner.lifecycle.addObserver(obs)
        onDispose { autoPlayLifecycleOwner.lifecycle.removeObserver(obs) }
    }

    if (!uiState.hasAudioPermission) {
        PermissionScreen(onGranted = { viewModel.onPermissionGranted() })
        return
    }

    val controller = rememberPlayerController()
    DisposableEffect(controller) {
        viewModel.bindController(controller)
        onDispose { viewModel.bindController(null) }
    }
    LaunchedEffect(controller, uiState.tracks, uiState.allFeedTracks) {
        viewModel.seedInitialQueueWhenTracksReady(controller)
        viewModel.maybeTriggerAppOpenAutoPlay(controller)
    }

    val autoPlayConfig by viewModel.autoPlayConfig.collectAsStateWithLifecycle()
    val detectedDevices by viewModel.detectedAudioDevices.collectAsStateWithLifecycle()
    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasBtPermission = granted || AudioDeviceHelper.hasBluetoothConnectPermission(context)
        viewModel.refreshDetectedDevices()
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                if (i?.action == ACTION_TRACK_DELETED) {
                    val multiUris = i.getStringArrayListExtra(EXTRA_DELETED_URIS)
                    val multiIds = i.getLongArrayExtra(EXTRA_DELETED_TRACK_IDS)
                    if (!multiUris.isNullOrEmpty() || (multiIds != null && multiIds.isNotEmpty())) {
                        viewModel.onTracksDeletedBroadcast(
                            deletedUris = multiUris.orEmpty(),
                            trackIds = multiIds?.filter { it > 0L }?.toSet() ?: emptySet(),
                        )
                    } else {
                        val deletedUri = i.getStringExtra(EXTRA_DELETED_URI)
                        val tid = i.getLongExtra(EXTRA_DELETED_TRACK_ID, -1L)
                        viewModel.onTrackDeletedBroadcast(deletedUri, tid)
                    }
                }
            }
        }
        val filter = IntentFilter(ACTION_TRACK_DELETED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
        }
        onDispose { try { context.unregisterReceiver(receiver) } catch (_: Exception) {} }
    }

    val libraryListState = rememberLazyListState()
    val folderListState = rememberLazyListState()
    var lastAutoScrolledTid by remember { mutableStateOf<Long?>(null) }
    var lastAutoScrolledFolder by remember { mutableStateOf<String?>(null) }
    var initialPlaybackSeedHandled by remember { mutableStateOf(false) }
    var showSelfTest by rememberSaveable { mutableStateOf(false) }
    var showAutoPlayHub by rememberSaveable { mutableStateOf(false) }
    var showCarMode by rememberSaveable { mutableStateOf(false) }
    var carModeDeviceLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var returnToCarModeAfterLyrics by rememberSaveable { mutableStateOf(false) }
    var pendingTrackForPlaylist by remember { mutableStateOf<Track?>(null) }
    var pendingPlaylistSourceId by remember { mutableStateOf<String?>(null) }
    var builderMode by remember { mutableStateOf<PlaylistBuilderMode?>(null) }
    var prefillFeedUrl by remember { mutableStateOf<String?>(null) }
    var feedCollectionToEdit by remember { mutableStateOf<Collection?>(null) }
    var collectionToEdit by remember { mutableStateOf<Collection?>(null) }
    var showManageTabsDialog by remember { mutableStateOf(false) }
    var manageTabsFocusId by remember { mutableStateOf<String?>(null) }
    var showDisplayOptionsDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

    val combinedTracks = remember(uiState.tracks, uiState.allFeedTracks) {
        uiState.tracks.orEmpty() + uiState.allFeedTracks
    }
    val feedSubscriptionsById = remember(uiState.feedConfig.feeds) {
        uiState.feedConfig.feeds.associateBy { it.id }
    }

    LaunchedEffect(Unit) {
        PlaybackService.carModeTriggerEvents.collect { rule ->
            carModeDeviceLabel = rule.name
            showCarMode = true
        }
    }

    LaunchedEffect(viewModel.playbackRepository) {
        viewModel.playbackRepository.notices.collect { notice ->
            when (notice) {
                PlaybackNotice.OFFLINE_STREAM -> {
                    snackbarHostState.showSnackbar(
                        message = s.feeds.playbackOfflineError,
                        duration = SnackbarDuration.Short,
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        PlaybackService.playbackErrorEvents.collect { kind ->
            when (kind) {
                PlaybackService.PlaybackErrorKind.NETWORK -> {
                    snackbarHostState.showSnackbar(
                        message = s.feeds.playbackNetworkPaused,
                        duration = SnackbarDuration.Short,
                    )
                }
            }
        }
    }

    fun openPlaylistPicker(track: Track, fromPlayer: Boolean) {
        val selId = uiState.selectedCollectionId
        val source = if (fromPlayer) {
            val inCurrentTab = selId != CollectionRepository.ALL_ID &&
                selId != CollectionRepository.TRASH_ID &&
                uiState.tracks?.let { all ->
                    val coll = uiState.collections.firstOrNull { it.id == selId }
                    val feedTracksById = uiState.feedConfig.cachedEpisodes.mapValues { (fid, eps) ->
                        val sub = feedSubscriptionsById[fid]
                        eps.map { it.toTrack(sub?.label.orEmpty(), sub?.sourceType ?: FeedSourceType.PODCAST_RSS) }
                    }
                    coll != null && CollectionRepository.resolveTracks(
                        allTracks = all,
                        collection = coll,
                        trashedIds = uiState.trashedIds,
                        blacklistedIds = uiState.blacklistedIds,
                        evalContext = uiState.ruleEvalContext,
                        feedTracksByFeedId = feedTracksById,
                    ).any { it.id == track.id }
                } == true
            if (inCurrentTab) selId else CollectionRepository.ALL_ID
        } else {
            selId
        }
        pendingPlaylistSourceId = source
        pendingTrackForPlaylist = track
    }

    fun shareAudioTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val hasRemote = tracks.any {
            it.contentUri.startsWith("http://", true) || it.contentUri.startsWith("https://", true)
        }
        val intent = if (hasRemote) {
            val textBody = tracks.joinToString("\n\n") { t ->
                val artistPart = t.artist?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                "${t.title}$artistPart\n${t.contentUri}"
            }
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, tracks.first().title)
                putExtra(Intent.EXTRA_TEXT, textBody)
            }
        } else if (tracks.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, Uri.parse(tracks[0].contentUri))
                putExtra(Intent.EXTRA_SUBJECT, tracks[0].title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList(tracks.map { Uri.parse(it.contentUri) })
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "audio/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(Intent.createChooser(intent, s.shareTracksTitle(tracks.size)))
    }

    val currentTrackScrollKey = remember(
        uiState.selectedCollectionId,
        uiState.folderViewEnabled,
        uiState.openFolderName,
    ) {
        LibraryPrefs.trackScrollKey(
            uiState.selectedCollectionId,
            uiState.folderViewEnabled,
            uiState.openFolderName,
        )
    }
    val currentFolderScrollKey = remember(uiState.selectedCollectionId) {
        LibraryPrefs.folderScrollKey(uiState.selectedCollectionId)
    }
    var trackRestoredKey by remember { mutableStateOf<String?>(null) }
    var folderRestoredKey by remember { mutableStateOf<String?>(null) }

    val visibleCount = uiState.visibleTracks?.size ?: 0
    val showingFolderList = uiState.folderViewEnabled && uiState.openFolderName == null

    // Restore track list scroll position once nav state & list items are ready
    LaunchedEffect(
        uiState.navRestored,
        uiState.activeScreen,
        currentTrackScrollKey,
        visibleCount,
        showingFolderList,
    ) {
        if (!uiState.navRestored || uiState.activeScreen != SavedNavState.SCREEN_LIBRARY || showingFolderList || visibleCount == 0) {
            return@LaunchedEffect
        }
        if (trackRestoredKey == currentTrackScrollKey) return@LaunchedEffect
        if (uiState.query.isBlank()) {
            val saved = viewModel.getSavedScrollPosition(currentTrackScrollKey)
            val idx = saved.index.coerceIn(0, visibleCount - 1)
            val off = saved.offset.coerceAtLeast(0)
            libraryListState.scrollToItem(idx, off)
        }
        trackRestoredKey = currentTrackScrollKey
    }

    // Restore folder list scroll position
    LaunchedEffect(
        uiState.navRestored,
        currentFolderScrollKey,
        uiState.folderItems.size,
        showingFolderList,
    ) {
        if (!uiState.navRestored || !showingFolderList || uiState.folderItems.isEmpty()) return@LaunchedEffect
        if (folderRestoredKey == currentFolderScrollKey) return@LaunchedEffect
        if (uiState.query.isBlank()) {
            val saved = viewModel.getSavedScrollPosition(currentFolderScrollKey)
            val idx = saved.index.coerceIn(0, uiState.folderItems.lastIndex)
            val off = saved.offset.coerceAtLeast(0)
            folderListState.scrollToItem(idx, off)
        }
        folderRestoredKey = currentFolderScrollKey
    }

    // Save track list scroll continuously (debounced while scrolling, flushed when stopped)
    LaunchedEffect(
        libraryListState,
        currentTrackScrollKey,
        trackRestoredKey,
        showingFolderList,
        visibleCount,
        uiState.query,
    ) {
        if (trackRestoredKey != currentTrackScrollKey || showingFolderList || visibleCount == 0 || uiState.query.isNotBlank()) {
            return@LaunchedEffect
        }
        snapshotFlow {
            Triple(
                libraryListState.isScrollInProgress,
                libraryListState.firstVisibleItemIndex,
                libraryListState.firstVisibleItemScrollOffset,
            )
        }.collectLatest { (inProgress, idx, off) ->
            if (inProgress) {
                delay(250L)
            }
            viewModel.saveScrollPosition(currentTrackScrollKey, idx, off, flushImmediately = !inProgress)
        }
    }

    // Save folder list scroll continuously
    LaunchedEffect(
        folderListState,
        currentFolderScrollKey,
        folderRestoredKey,
        showingFolderList,
        uiState.folderItems.size,
        uiState.query,
    ) {
        if (folderRestoredKey != currentFolderScrollKey || !showingFolderList || uiState.folderItems.isEmpty() || uiState.query.isNotBlank()) {
            return@LaunchedEffect
        }
        snapshotFlow {
            Triple(
                folderListState.isScrollInProgress,
                folderListState.firstVisibleItemIndex,
                folderListState.firstVisibleItemScrollOffset,
            )
        }.collectLatest { (inProgress, idx, off) ->
            if (inProgress) {
                delay(250L)
            }
            viewModel.saveScrollPosition(currentFolderScrollKey, idx, off, flushImmediately = !inProgress)
        }
    }

    // Flush scroll positions synchronously to DataStore before backgrounding / force-close
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestTrackKey by rememberUpdatedState(currentTrackScrollKey)
    val latestFolderKey by rememberUpdatedState(currentFolderScrollKey)
    val latestTrackRestored by rememberUpdatedState(trackRestoredKey)
    val latestFolderRestored by rememberUpdatedState(folderRestoredKey)
    val latestShowingFolderList by rememberUpdatedState(showingFolderList)
    val latestQuery by rememberUpdatedState(uiState.query)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (latestQuery.isBlank()) {
                    if (!latestShowingFolderList && latestTrackRestored == latestTrackKey) {
                        viewModel.saveScrollPosition(
                            latestTrackKey,
                            libraryListState.firstVisibleItemIndex,
                            libraryListState.firstVisibleItemScrollOffset,
                            flushImmediately = true,
                        )
                    } else if (latestShowingFolderList && latestFolderRestored == latestFolderKey) {
                        viewModel.saveScrollPosition(
                            latestFolderKey,
                            folderListState.firstVisibleItemIndex,
                            folderListState.firstVisibleItemScrollOffset,
                            flushImmediately = true,
                        )
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Capture cold-launch seed track so initial restored scroll isn't overridden, while later
    // track changes (including during NowPlaying/Lyrics, Shuffle, or Delete-and-Advance) always scroll.
    LaunchedEffect(uiState.navRestored, uiState.playback.trackId) {
        if (!uiState.navRestored || initialPlaybackSeedHandled) return@LaunchedEffect
        val tid = uiState.playback.trackId ?: return@LaunchedEffect
        initialPlaybackSeedHandled = true
        val hasSavedPos = viewModel.getSavedScrollPosition(currentTrackScrollKey).let {
            it.index > 0 || it.offset > 0
        }
        if (!uiState.playback.isPlaying || hasSavedPos) {
            lastAutoScrolledTid = tid
            val activeFld = uiState.activeTrack?.folder
            if (!activeFld.isNullOrEmpty() &&
                uiState.folderItems.any { it.name == activeFld && tid in it.trackIds }
            ) {
                lastAutoScrolledFolder = "${uiState.selectedCollectionId}:$activeFld"
            }
        }
    }

    val activeTrackIndex = remember(uiState.visibleTracks, uiState.playback.trackId) {
        val tid = uiState.playback.trackId ?: return@remember -1
        uiState.visibleTracks?.indexOfFirst { it.id == tid } ?: -1
    }

    // Auto-scroll to newly changed playing track when Library track list is visible and laid out
    LaunchedEffect(
        uiState.navRestored,
        uiState.activeScreen,
        uiState.playback.trackId,
        activeTrackIndex,
        currentTrackScrollKey,
        trackRestoredKey,
        showingFolderList,
    ) {
        if (!uiState.navRestored) return@LaunchedEffect
        if (uiState.activeScreen != SavedNavState.SCREEN_LIBRARY) return@LaunchedEffect
        if (showingFolderList) return@LaunchedEffect
        if (trackRestoredKey != currentTrackScrollKey) return@LaunchedEffect
        val tid = uiState.playback.trackId ?: return@LaunchedEffect
        if (lastAutoScrolledTid == tid) return@LaunchedEffect
        val idx = activeTrackIndex
        if (idx < 0) return@LaunchedEffect

        // Wait until LazyColumn has measured items in the current screen before inspecting/scrolling
        snapshotFlow {
            libraryListState.layoutInfo.totalItemsCount > idx &&
                libraryListState.layoutInfo.visibleItemsInfo.isNotEmpty()
        }.first { it }

        val info = libraryListState.layoutInfo
        val item = info.visibleItemsInfo.find { it.index == idx }
        if (item == null) {
            libraryListState.animateScrollToItem(idx)
        } else {
            val top = info.viewportStartOffset
            val bottom = info.viewportEndOffset
            if (item.offset < top) {
                libraryListState.animateScrollToItem(idx)
            } else if (item.offset + item.size > bottom) {
                val targetOff = -(bottom - top - item.size).coerceAtLeast(0)
                libraryListState.animateScrollToItem(idx, targetOff)
            }
        }

        // Guard against variable wrapped row heights causing slight off-screen landing after long jumps
        val after = libraryListState.layoutInfo
        val afterItem = after.visibleItemsInfo.find { it.index == idx }
        if (afterItem == null) {
            libraryListState.scrollToItem(idx)
        } else if (afterItem.offset < after.viewportStartOffset) {
            libraryListState.animateScrollToItem(idx)
        } else if (afterItem.offset + afterItem.size > after.viewportEndOffset) {
            val targetOff = -(after.viewportEndOffset - after.viewportStartOffset - afterItem.size).coerceAtLeast(0)
            libraryListState.animateScrollToItem(idx, targetOff)
        }

        // Only mark tid as scrolled after the scroll finishes without cancellation
        lastAutoScrolledTid = tid
    }

    val activeTrackId = uiState.playback.trackId
    val activeFolderName = uiState.activeTrack?.folder?.takeIf { it.isNotEmpty() }
    val activeFolderIndex = remember(uiState.folderItems, activeFolderName, activeTrackId) {
        if (activeFolderName == null || activeTrackId == null) -1
        else uiState.folderItems.indexOfFirst {
            it.name == activeFolderName && activeTrackId in it.trackIds
        }
    }

    LaunchedEffect(
        uiState.navRestored,
        uiState.activeScreen,
        uiState.selectedCollectionId,
        activeTrackId,
        activeFolderName,
        activeFolderIndex,
        currentFolderScrollKey,
        folderRestoredKey,
        showingFolderList,
    ) {
        if (!uiState.navRestored) return@LaunchedEffect
        if (uiState.activeScreen != SavedNavState.SCREEN_LIBRARY) return@LaunchedEffect
        if (!showingFolderList) return@LaunchedEffect
        if (folderRestoredKey != currentFolderScrollKey) return@LaunchedEffect
        val fld = activeFolderName ?: return@LaunchedEffect
        val tid = activeTrackId ?: return@LaunchedEffect
        val fldKey = "${uiState.selectedCollectionId}:$fld:$tid"
        if (lastAutoScrolledFolder == fldKey) return@LaunchedEffect
        val idx = activeFolderIndex
        if (idx < 0) return@LaunchedEffect

        snapshotFlow {
            folderListState.layoutInfo.totalItemsCount > idx &&
                folderListState.layoutInfo.visibleItemsInfo.isNotEmpty()
        }.first { it }

        val info = folderListState.layoutInfo
        val item = info.visibleItemsInfo.find { it.index == idx }
        if (item == null) {
            folderListState.animateScrollToItem(idx)
        } else {
            val top = info.viewportStartOffset
            val bottom = info.viewportEndOffset
            if (item.offset < top) {
                folderListState.animateScrollToItem(idx)
            } else if (item.offset + item.size > bottom) {
                val targetOff = -(bottom - top - item.size).coerceAtLeast(0)
                folderListState.animateScrollToItem(idx, targetOff)
            }
        }
        lastAutoScrolledFolder = fldKey
    }

    // Guard against stale restored player/lyrics screen if library has no resumable track
    LaunchedEffect(uiState.navRestored, uiState.scanning, controller, uiState.playback.trackId, uiState.activeScreen) {
        if (!uiState.navRestored || uiState.scanning || controller == null) return@LaunchedEffect
        if (uiState.activeScreen != SavedNavState.SCREEN_LIBRARY && uiState.playback.trackId == null && controller.mediaItemCount == 0) {
            delay(550L)
            if (viewModel.uiState.value.playback.trackId == null && controller.mediaItemCount == 0) {
                viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
            }
        }
    }

    BackHandler(enabled = showSelfTest) { showSelfTest = false }
    BackHandler(enabled = !showSelfTest && uiState.activeScreen == SavedNavState.SCREEN_LYRICS) {
        if (returnToCarModeAfterLyrics) {
            returnToCarModeAfterLyrics = false
            viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
            showCarMode = true
        } else {
            val next = if (uiState.lyricsFromNowPlaying) SavedNavState.SCREEN_NOW_PLAYING
            else SavedNavState.SCREEN_LIBRARY
            viewModel.setActiveScreen(next, false)
        }
    }
    BackHandler(enabled = !showSelfTest && uiState.activeScreen == SavedNavState.SCREEN_NOW_PLAYING) {
        viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
    }

    val renameOnlyCollection = collectionToEdit?.takeIf {
        it.id == CollectionRepository.ALL_ID || it.id == CollectionRepository.TRASH_ID
    }
    renameOnlyCollection?.let { coll ->
        var renameLabel by remember(coll.id) { mutableStateOf(coll.displayLabel(s)) }
        AlertDialog(
            onDismissRequest = { collectionToEdit = null },
            title = { Text(s.editSmartListTitle, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameLabel,
                    onValueChange = { renameLabel = it },
                    singleLine = true,
                    label = { Text(s.listNameLabel) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameLabel.isNotBlank(),
                    onClick = {
                        viewModel.updateCollection(coll.id, renameLabel.trim(), CollectionRule.All, false)
                        collectionToEdit = null
                    },
                ) { Text(s.saveLabel) }
            },
            dismissButton = {
                TextButton(onClick = { collectionToEdit = null }) { Text(s.cancelLabel) }
            },
        )
    }

    if (showManageTabsDialog) {
        ManageTabsDialog(
            collections = uiState.collections,
            onReorder = { viewModel.reorderCollections(it) },
            onEditCollection = { coll ->
                if (coll.rule is CollectionRule.Feed) {
                    feedCollectionToEdit = coll
                } else {
                    collectionToEdit = coll
                }
            },
            onAddCollection = {
                prefillFeedUrl = null
                builderMode = PlaylistBuilderMode.LOCAL_SMART
            },
            onDismiss = {
                showManageTabsDialog = false
                manageTabsFocusId = null
            },
            initialFocusedId = manageTabsFocusId,
            feedSubscriptions = feedSubscriptionsById,
            syncingFeedIds = uiState.syncingFeedIds,
            onRefreshFeed = { fid -> viewModel.refreshFeed(fid) },
        )
    }

    if (showDisplayOptionsDialog) {
        ListDisplayOptionsDialog(
            prefs = uiState.listDisplayPrefs,
            onChange = { viewModel.setListDisplayPrefs(it) },
            onDismiss = { showDisplayOptionsDialog = false },
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentLanguage = uiState.language,
            onSelect = { lang ->
                viewModel.setLanguage(lang)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false },
        )
    }

    CompositionLocalProvider(LocalPlaybackRepository provides viewModel.playbackRepository) {
        Box(Modifier.fillMaxSize()) {
        val activeId = uiState.playback.trackId
        when {
            showSelfTest -> SelfTestScreen(onBack = { showSelfTest = false })
            showCarMode -> CarModeScreen(
                collections = uiState.collections,
                favorites = uiState.favorites,
                activeArt = uiState.activeArt,
                selectedCollectionId = uiState.selectedCollectionId,
                connectedDeviceLabel = carModeDeviceLabel ?: detectedDevices.firstOrNull { it.isConnected }?.name,
                onToggleFavorite = { tid -> viewModel.toggleFavorite(tid) },
                onSelectAndPlayCollection = { coll -> viewModel.playCollectionInCarMode(coll) },
                onExitCarMode = {
                    returnToCarModeAfterLyrics = false
                    showCarMode = false
                },
                activeTrack = uiState.activeTrack,
                onDeleteTrack = { t ->
                    val hasRemaining = viewModel.trashTrack(t.id)
                    Toast.makeText(context, s.movedToTrashToast(t.title), Toast.LENGTH_SHORT).show()
                    if (!hasRemaining) {
                        returnToCarModeAfterLyrics = false
                        showCarMode = false
                    }
                },
                onShareTrack = { t -> shareAudioTracks(listOf(t)) },
                onOpenLyrics = {
                    returnToCarModeAfterLyrics = true
                    showCarMode = false
                    viewModel.dismissLyricsAlert()
                    viewModel.setActiveScreen(SavedNavState.SCREEN_LYRICS, lyricsFromNowPlaying = false)
                },
                onAddToPlaylist = { t -> openPlaylistPicker(t, fromPlayer = true) },
            )
            showAutoPlayHub -> AutoPlayHubScreen(
                config = autoPlayConfig,
                detectedDevices = detectedDevices,
                collections = uiState.collections,
                allTracks = combinedTracks,
                hasBtConnectPermission = hasBtPermission,
                canScheduleExactAlarms = canExactAlarm,
                onRequestBtPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        btPermLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                },
                onOpenExactAlarmSettings = {
                    AlarmScheduler.openExactAlarmSettingsIntent(context)?.let {
                        context.startActivity(it)
                    }
                },
                onSetMasterEnabled = { viewModel.setAutoPlayMasterEnabled(it) },
                onSaveDeviceRule = { viewModel.saveDeviceRule(it) },
                onDeleteDeviceRule = { viewModel.deleteDeviceRule(it) },
                onToggleDeviceRule = { r, en -> viewModel.toggleDeviceRule(r, en) },
                onSaveAlarm = { viewModel.saveAlarm(it) },
                onDeleteAlarm = { viewModel.deleteAlarm(it) },
                onToggleAlarm = { id, en -> viewModel.toggleAlarm(id, en) },
                onTestAlarmNow = { viewModel.testAlarmNow(it) },
                onSaveSensorRule = { viewModel.saveSensorRule(it) },
                onUpdateGlobal = { viewModel.updateAutoPlayGlobal(it) },
                onClearLogs = { viewModel.clearAutoPlayLogs() },
                onOpenCarMode = {
                    carModeDeviceLabel = null
                    showCarMode = true
                },
                onBack = { showAutoPlayHub = false },
            )
            uiState.activeScreen == SavedNavState.SCREEN_NOW_PLAYING -> {
                NowPlayingScreen(
                    controller = controller,
                    onClose = { viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false) },
                    onLyricsClick = {
                        viewModel.dismissLyricsAlert()
                        viewModel.setActiveScreen(SavedNavState.SCREEN_LYRICS, lyricsFromNowPlaying = true)
                    },
                    allTracks = combinedTracks,
                    favorites = uiState.favorites,
                    onToggleFavorite = { tid -> viewModel.toggleFavorite(tid) },
                    onDeleteRequest = { t ->
                        val hasRemaining = viewModel.trashTrack(t.id)
                        Toast.makeText(context, s.movedToTrashToast(t.title), Toast.LENGTH_SHORT).show()
                        if (!hasRemaining) {
                            viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
                        }
                    },
                    activeArt = uiState.activeArt,
                    bookmarks = activeId?.let { uiState.bookmarks[it] }.orEmpty(),
                    onAddBookmark = { tid, pos, lbl -> viewModel.addBookmark(tid, pos, lbl) },
                    onRemoveBookmark = { tid, bid -> viewModel.removeBookmark(tid, bid) },
                    onAddToPlaylist = { t -> openPlaylistPicker(t, fromPlayer = true) },
                    onShareRequest = { t -> shareAudioTracks(listOf(t)) },
                )
            }
            uiState.activeScreen == SavedNavState.SCREEN_LYRICS -> {
                LyricsDisplayScreen(
                    controller = controller,
                    onBack = {
                        if (returnToCarModeAfterLyrics) {
                            returnToCarModeAfterLyrics = false
                            viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
                            showCarMode = true
                        } else {
                            val target = if (uiState.lyricsFromNowPlaying) {
                                SavedNavState.SCREEN_NOW_PLAYING
                            } else {
                                SavedNavState.SCREEN_LIBRARY
                            }
                            viewModel.setActiveScreen(target, false)
                        }
                    },
                    allTracks = combinedTracks,
                    favorites = uiState.favorites,
                    onToggleFavorite = { tid -> viewModel.toggleFavorite(tid) },
                    onDeleteRequest = { t ->
                        val hasRemaining = viewModel.trashTrack(t.id)
                        Toast.makeText(context, s.movedToTrashToast(t.title), Toast.LENGTH_SHORT).show()
                        if (!hasRemaining) {
                            returnToCarModeAfterLyrics = false
                            viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
                        }
                    },
                    bookmarks = activeId?.let { uiState.bookmarks[it] }.orEmpty(),
                    onAddBookmark = { tid, pos, lbl -> viewModel.addBookmark(tid, pos, lbl) },
                    onRemoveBookmark = { tid, bid -> viewModel.removeBookmark(tid, bid) },
                    onAddToPlaylist = { t -> openPlaylistPicker(t, fromPlayer = true) },
                    onShareRequest = { t -> shareAudioTracks(listOf(t)) },
                )
            }
            else -> LibraryScreen(
                uiState = uiState,
                listState = libraryListState,
                folderListState = folderListState,
                controller = controller,
                snackbarHostState = snackbarHostState,
                onSortChange = { viewModel.setSortMode(it) },
                onToggleSortDirection = { viewModel.toggleSortDirection() },
                onQueryChange = { viewModel.setQuery(it) },
                onToggleFolderView = { viewModel.setFolderView(it) },
                onOpenFolder = { folder ->
                    if (uiState.query.isBlank()) {
                        if (!showingFolderList && trackRestoredKey == currentTrackScrollKey) {
                            viewModel.saveScrollPosition(
                                currentTrackScrollKey,
                                libraryListState.firstVisibleItemIndex,
                                libraryListState.firstVisibleItemScrollOffset,
                                flushImmediately = true,
                            )
                        } else if (showingFolderList && folderRestoredKey == currentFolderScrollKey) {
                            viewModel.saveScrollPosition(
                                currentFolderScrollKey,
                                folderListState.firstVisibleItemIndex,
                                folderListState.firstVisibleItemScrollOffset,
                                flushImmediately = true,
                            )
                        }
                    }
                    viewModel.openFolder(folder)
                },
                onShuffleClick = { viewModel.toggleShuffle() },
                onTrackClick = { viewModel.onTrackClick(it) },
                onOpenDisplayOptions = { showDisplayOptionsDialog = true },
                onOpenManageTabs = {
                    manageTabsFocusId = null
                    showManageTabsDialog = true
                },
                onOpenLanguagePicker = { showLanguageDialog = true },
                onLyricsClick = {
                    viewModel.dismissLyricsAlert()
                    viewModel.setActiveScreen(SavedNavState.SCREEN_LYRICS, lyricsFromNowPlaying = false)
                },
                onDismissLyricsAlert = { viewModel.dismissLyricsAlert() },
                onSelfTestClick = { showSelfTest = true },
                onNowPlayingExpand = {
                    viewModel.setActiveScreen(SavedNavState.SCREEN_NOW_PLAYING, lyricsFromNowPlaying = false)
                },
                onSelectCollection = { coll ->
                    if (uiState.query.isBlank()) {
                        if (!showingFolderList && trackRestoredKey == currentTrackScrollKey) {
                            viewModel.saveScrollPosition(
                                currentTrackScrollKey,
                                libraryListState.firstVisibleItemIndex,
                                libraryListState.firstVisibleItemScrollOffset,
                                flushImmediately = true,
                            )
                        } else if (showingFolderList && folderRestoredKey == currentFolderScrollKey) {
                            viewModel.saveScrollPosition(
                                currentFolderScrollKey,
                                folderListState.firstVisibleItemIndex,
                                folderListState.firstVisibleItemScrollOffset,
                                flushImmediately = true,
                            )
                        }
                    }
                    viewModel.selectCollection(coll.id)
                },
                onAddCollection = {
                    prefillFeedUrl = null
                    builderMode = PlaylistBuilderMode.LOCAL_SMART
                },
                onLongPressCollection = { coll ->
                    if (coll.rule is CollectionRule.Feed) {
                        feedCollectionToEdit = coll
                    } else {
                        collectionToEdit = coll
                    }
                },
                onDeleteRequest = { t ->
                    viewModel.trashTrack(t.id)
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = s.movedToTrashToast(t.title),
                            actionLabel = s.undoLabel,
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.restoreTrack(t.id)
                        }
                    }
                },
                onPermanentDeleteRequest = { t ->
                    if (t.id < 0L || t.contentUri.startsWith("http://", true) || t.contentUri.startsWith("https://", true)) {
                        viewModel.restoreTrack(t.id)
                        viewModel.trashTrack(t.id)
                    } else {
                        context.startActivity(Intent(context, DeleteActivity::class.java).apply {
                            putExtra(DeleteActivity.EXTRA_URI, t.contentUri)
                            putExtra(DeleteActivity.EXTRA_TITLE, t.title)
                            putExtra(EXTRA_DELETED_TRACK_ID, t.id)
                        })
                    }
                },
                onRestoreRequest = { t ->
                    viewModel.restoreTrack(t.id)
                    Toast.makeText(context, s.restoredToast, Toast.LENGTH_SHORT).show()
                },
                onRestoreAll = {
                    viewModel.restoreAllTrash()
                    Toast.makeText(context, s.allRestoredToast, Toast.LENGTH_SHORT).show()
                },
                onEmptyTrash = {
                    val trashedTracks = uiState.tracks
                        ?.filter { it.id in uiState.trashedIds }
                        .orEmpty()
                    if (trashedTracks.isEmpty()) {
                        viewModel.emptyTrash()
                        Toast.makeText(context, s.trashEmptiedToast, Toast.LENGTH_SHORT).show()
                    } else {
                        context.startActivity(Intent(context, DeleteActivity::class.java).apply {
                            putStringArrayListExtra(
                                DeleteActivity.EXTRA_URIS,
                                ArrayList(trashedTracks.map { it.contentUri }),
                            )
                            putExtra(
                                DeleteActivity.EXTRA_TRACK_IDS,
                                trashedTracks.map { it.id }.toLongArray(),
                            )
                            putExtra(DeleteActivity.EXTRA_BATCH_DONE_MSG, s.trashEmptiedToast)
                        })
                    }
                },
                onBulkTrash = { ids ->
                    viewModel.trashTracks(ids)
                    Toast.makeText(context, s.movedBulkToTrashToast(ids.size), Toast.LENGTH_SHORT).show()
                },
                onToggleFavorite = { t -> viewModel.toggleFavorite(t.id) },
                onFavoriteLongClick = { t -> openPlaylistPicker(t, fromPlayer = false) },
                onActiveTrackFavoriteClick = { t -> viewModel.toggleFavorite(t.id) },
                onActiveTrackFavoriteLongClick = { t -> openPlaylistPicker(t, fromPlayer = true) },
                onShareTracks = { tracks -> shareAudioTracks(tracks) },
                autoPlayArmed = autoPlayConfig.hasAnyArmedAutomation(),
                onOpenAutoPlayHub = { showAutoPlayHub = true },
                onOpenCarMode = {
                    carModeDeviceLabel = null
                    showCarMode = true
                },
                onOpenPlaylistBuilder = { mode ->
                    prefillFeedUrl = null
                    builderMode = mode
                },
                onPlaySearchTracks = { list, clicked ->
                    viewModel.playbackRepository.playOrToggleTrack(list, clicked)
                },
                onSubscribeDirectoryEntry = { entry ->
                    viewModel.saveFeedPlaylist(
                        label = "${entry.emoji} ${entry.title}",
                        sourceType = entry.sourceType,
                        urls = entry.urls,
                        artworkUrl = entry.artworkUrl,
                        description = entry.description.ifBlank { entry.author },
                    )
                },
                onOpenFeedCollectionById = { colId -> viewModel.selectCollection(colId) },
                onRefreshFeed = { fid -> viewModel.refreshFeed(fid) },
                onEditFeedCollection = { coll -> feedCollectionToEdit = coll },
            )
        }

        pendingTrackForPlaylist?.let { pending ->
            AddToPlaylistSheet(
                tracks = listOf(pending),
                workScope = scope,
                allTracks = combinedTracks,
                trashedIds = uiState.trashedIds,
                sourceCollectionId = pendingPlaylistSourceId,
            ) {
                pendingTrackForPlaylist = null
                pendingPlaylistSourceId = null
            }
        }

        builderMode?.let { mode ->
            UnifiedPlaylistBuilderSheet(
                initialMode = mode,
                initialFeedUrl = prefillFeedUrl,
                allTracks = uiState.tracks,
                trashedIds = uiState.trashedIds,
                availableFolders = uiState.folders,
                evalContext = uiState.ruleEvalContext,
                feedConfig = uiState.feedConfig,
                isSyncingAny = uiState.syncingFeedIds.isNotEmpty(),
                onSetGlobalSyncHours = { hrs -> viewModel.setGlobalFeedSyncInterval(hrs) },
                onRefreshAllFeeds = { viewModel.refreshAllFeeds() },
                onCreateLocalCollection = { label, rule, exclude ->
                    viewModel.createCollection(label, rule, exclude)
                    builderMode = null
                    prefillFeedUrl = null
                },
                onSaveOnlineFeed = { label, sourceType, urls, syncHours, preloaded ->
                    viewModel.saveFeedPlaylist(
                        label = label,
                        sourceType = sourceType,
                        urls = urls,
                        autoSyncHours = syncHours,
                        preloadedResult = preloaded,
                    )
                    builderMode = null
                    prefillFeedUrl = null
                },
                onSubscribeEntry = { entry ->
                    viewModel.saveFeedPlaylist(
                        label = "${entry.emoji} ${entry.title}",
                        sourceType = entry.sourceType,
                        urls = entry.urls,
                        artworkUrl = entry.artworkUrl,
                        description = entry.description.ifBlank { entry.author },
                    )
                    builderMode = null
                    prefillFeedUrl = null
                },
                onOpenExistingFeedTab = { colId ->
                    viewModel.selectCollection(colId)
                    builderMode = null
                    prefillFeedUrl = null
                },
                onDismiss = {
                    builderMode = null
                    prefillFeedUrl = null
                },
            )
        }

        feedCollectionToEdit?.let { editColl ->
            val editFeedId = (editColl.rule as? CollectionRule.Feed)?.feedId
            val editSub = editFeedId?.let { feedSubscriptionsById[it] }
            FeedEditorDialog(
                initialCollectionId = editColl.id,
                initialSubscription = editSub,
                prefillUrl = null,
                globalSyncHours = uiState.feedConfig.globalSyncIntervalHours,
                onDismiss = { feedCollectionToEdit = null },
                onSave = { colId, fid, label, sourceType, urls, syncHours, preloaded ->
                    viewModel.saveFeedPlaylist(
                        existingCollectionId = colId,
                        existingFeedId = fid,
                        label = label,
                        sourceType = sourceType,
                        urls = urls,
                        autoSyncHours = syncHours,
                        preloadedResult = preloaded,
                    )
                    feedCollectionToEdit = null
                },
                onDelete = {
                    viewModel.deleteCollection(editColl.id)
                    feedCollectionToEdit = null
                },
            )
        }

        val ruleEditorCollection = collectionToEdit?.takeUnless {
            it.id == CollectionRepository.ALL_ID ||
                it.id == CollectionRepository.TRASH_ID ||
                it.rule is CollectionRule.Feed
        }
        ruleEditorCollection?.let { coll ->
            CollectionRuleEditor(
                title = s.editSmartListTitle,
                initialLabel = coll.label,
                initialRule = coll.rule,
                initialExclude = coll.excludeFromOthers,
                allTracks = uiState.tracks,
                trashedIds = uiState.trashedIds,
                availableFolders = uiState.folders,
                evalContext = uiState.ruleEvalContext,
                confirmLabel = s.saveLabel,
                onDismiss = { collectionToEdit = null },
                onSave = { label, rule, exclude ->
                    viewModel.updateCollection(coll.id, label, rule, exclude)
                    collectionToEdit = null
                },
                onDelete = if (!coll.isSystem) {
                    {
                        viewModel.deleteCollection(coll.id)
                        collectionToEdit = null
                    }
                } else null,
                pinnedCount = coll.pinnedTrackIds.size,
                excludedCount = coll.excludedTrackIds.size,
                onResetOverrides = {
                    viewModel.clearCollectionOverrides(coll.id)
                    collectionToEdit = coll.copy(pinnedTrackIds = emptySet(), excludedTrackIds = emptySet())
                },
            )
        }
        }
    }
}
