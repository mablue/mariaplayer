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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryPrefs
import ir.mariaplayer.data.ListDisplayPrefs
import ir.mariaplayer.data.SavedNavState
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.playback.ACTION_TRACK_DELETED
import ir.mariaplayer.playback.EXTRA_DELETED_TRACK_ID
import ir.mariaplayer.playback.EXTRA_DELETED_TRACK_IDS
import ir.mariaplayer.playback.EXTRA_DELETED_URI
import ir.mariaplayer.playback.EXTRA_DELETED_URIS
import ir.mariaplayer.playback.LocalPlaybackRepository
import ir.mariaplayer.playback.NowPlayingBar
import ir.mariaplayer.playback.NowPlayingScreen
import ir.mariaplayer.playback.rememberPlayerController
import ir.mariaplayer.ui.AboutDialog
import ir.mariaplayer.ui.AddToPlaylistSheet
import ir.mariaplayer.ui.CollectionBar
import ir.mariaplayer.ui.CollectionRuleEditor
import ir.mariaplayer.ui.GlassCard
import ir.mariaplayer.ui.GlassTrackRow
import ir.mariaplayer.ui.LyricsDisplayScreen
import ir.mariaplayer.ui.ManageTabsDialog
import ir.mariaplayer.ui.MariaPlayerTheme
import ir.mariaplayer.ui.PermissionScreen
import ir.mariaplayer.ui.SelfTestScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale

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
            MariaPlayerTheme(darkTheme = isDark) {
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

    if (!uiState.hasAudioPermission) {
        PermissionScreen(onGranted = { viewModel.onPermissionGranted() })
        return
    }

    val controller = rememberPlayerController()
    DisposableEffect(controller) {
        viewModel.bindController(controller)
        onDispose { viewModel.bindController(null) }
    }
    LaunchedEffect(controller, uiState.tracks) {
        viewModel.seedInitialQueueWhenTracksReady(controller)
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
    var initialPlaybackSeedHandled by remember { mutableStateOf(false) }
    var showSelfTest by rememberSaveable { mutableStateOf(false) }
    var pendingTrackForPlaylist by remember { mutableStateOf<Track?>(null) }
    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var collectionToEdit by remember { mutableStateOf<Collection?>(null) }
    var showManageTabsDialog by remember { mutableStateOf(false) }
    var showDisplayOptionsDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }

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
        currentTrackScrollKey,
        visibleCount,
        showingFolderList,
    ) {
        if (!uiState.navRestored || showingFolderList || visibleCount == 0) return@LaunchedEffect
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

    // Auto-scroll to newly changed playing track, but NEVER override initial restored scroll position
    LaunchedEffect(uiState.navRestored, uiState.playback.trackId, uiState.visibleTracks, trackRestoredKey) {
        if (!uiState.navRestored) return@LaunchedEffect
        if (uiState.folderViewEnabled && uiState.openFolderName == null) return@LaunchedEffect
        if (trackRestoredKey != currentTrackScrollKey) return@LaunchedEffect
        val tid = uiState.playback.trackId ?: return@LaunchedEffect
        if (!initialPlaybackSeedHandled) {
            initialPlaybackSeedHandled = true
            val hasSavedPos = viewModel.getSavedScrollPosition(currentTrackScrollKey).let {
                it.index > 0 || it.offset > 0
            }
            if (!uiState.playback.isPlaying || hasSavedPos) {
                lastAutoScrolledTid = tid
                return@LaunchedEffect
            }
        }
        if (lastAutoScrolledTid == tid) return@LaunchedEffect
        val list = uiState.visibleTracks ?: return@LaunchedEffect
        val idx = list.indexOfFirst { it.id == tid }
        if (idx < 0) return@LaunchedEffect
        lastAutoScrolledTid = tid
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
                libraryListState.animateScrollToItem(idx, -(bottom - top - item.size))
            }
        }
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
        val next = if (uiState.lyricsFromNowPlaying) SavedNavState.SCREEN_NOW_PLAYING
        else SavedNavState.SCREEN_LIBRARY
        viewModel.setActiveScreen(next, false)
    }
    BackHandler(enabled = !showSelfTest && uiState.activeScreen == SavedNavState.SCREEN_NOW_PLAYING) {
        viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
    }

    if (showNewCollectionDialog) {
        CollectionRuleEditor(
            title = s.newSmartListTitle,
            initialLabel = "",
            initialRule = CollectionRule.Manual(emptyList()),
            initialExclude = false,
            allTracks = uiState.tracks,
            confirmLabel = s.createLabel,
            onDismiss = { showNewCollectionDialog = false },
            onSave = { label, rule, exclude ->
                viewModel.createCollection(label, rule, exclude)
                showNewCollectionDialog = false
            },
        )
    }

    collectionToEdit?.let { coll ->
        if (coll.id == CollectionRepository.ALL_ID || coll.id == CollectionRepository.TRASH_ID) {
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
        } else {
            CollectionRuleEditor(
                title = s.editSmartListTitle,
                initialLabel = coll.label,
                initialRule = coll.rule,
                initialExclude = coll.excludeFromOthers,
                allTracks = uiState.tracks,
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

    if (showManageTabsDialog) {
        ManageTabsDialog(
            collections = uiState.collections,
            onReorder = { viewModel.reorderCollections(it) },
            onEditCollection = { collectionToEdit = it },
            onAddCollection = { showNewCollectionDialog = true },
            onDismiss = { showManageTabsDialog = false },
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
        val activeId = uiState.playback.trackId
        when {
            showSelfTest -> SelfTestScreen(onBack = { showSelfTest = false })
            uiState.activeScreen == SavedNavState.SCREEN_NOW_PLAYING -> {
                NowPlayingScreen(
                    controller = controller,
                    onClose = { viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false) },
                    onLyricsClick = {
                        viewModel.dismissLyricsAlert()
                        viewModel.setActiveScreen(SavedNavState.SCREEN_LYRICS, lyricsFromNowPlaying = true)
                    },
                    allTracks = uiState.tracks,
                    favorites = uiState.favorites,
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onDeleteRequest = { t ->
                        viewModel.trashTrack(t.id)
                        Toast.makeText(context, s.movedToTrashToast(t.title), Toast.LENGTH_SHORT).show()
                        viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
                    },
                    activeArt = uiState.activeArt,
                    bookmarks = activeId?.let { uiState.bookmarks[it] }.orEmpty(),
                    onAddBookmark = { tid, pos, lbl -> viewModel.addBookmark(tid, pos, lbl) },
                    onRemoveBookmark = { tid, bid -> viewModel.removeBookmark(tid, bid) },
                    onAddToPlaylist = { t -> pendingTrackForPlaylist = t },
                )
            }
            uiState.activeScreen == SavedNavState.SCREEN_LYRICS -> {
                LyricsDisplayScreen(
                    controller = controller,
                    onBack = {
                        val target = if (uiState.lyricsFromNowPlaying) {
                            SavedNavState.SCREEN_NOW_PLAYING
                        } else {
                            SavedNavState.SCREEN_LIBRARY
                        }
                        viewModel.setActiveScreen(target, false)
                    },
                    allTracks = uiState.tracks,
                    favorites = uiState.favorites,
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onDeleteRequest = { t ->
                        viewModel.trashTrack(t.id)
                        Toast.makeText(context, s.movedToTrashToast(t.title), Toast.LENGTH_SHORT).show()
                        if (controller?.hasNextMediaItem() == true) {
                            controller.seekToNextMediaItem()
                        } else {
                            viewModel.setActiveScreen(SavedNavState.SCREEN_LIBRARY, false)
                        }
                    },
                    bookmarks = activeId?.let { uiState.bookmarks[it] }.orEmpty(),
                    onAddBookmark = { tid, pos, lbl -> viewModel.addBookmark(tid, pos, lbl) },
                    onRemoveBookmark = { tid, bid -> viewModel.removeBookmark(tid, bid) },
                    onAddToPlaylist = { t -> pendingTrackForPlaylist = t },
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
                onPlayAllVisible = { viewModel.playAllVisible() },
                onToggleFavorite = { viewModel.toggleFavorite(it) },
                onShuffleClick = { viewModel.toggleShuffle() },
                onTrackClick = { viewModel.onTrackClick(it) },
                onOpenDisplayOptions = { showDisplayOptionsDialog = true },
                onOpenManageTabs = { showManageTabsDialog = true },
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
                onAddCollection = { showNewCollectionDialog = true },
                onEditCollection = { collectionToEdit = it },
                onRemoveFromCollection = { collId, ids ->
                    val tabName = uiState.collections.firstOrNull { it.id == collId }
                        ?.displayLabel(s).orEmpty()
                    viewModel.removeTracksFromCollection(collId, ids)
                    Toast.makeText(
                        context,
                        s.removedFromListToast(ids.size, tabName),
                        Toast.LENGTH_SHORT,
                    ).show()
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
                    context.startActivity(Intent(context, DeleteActivity::class.java).apply {
                        putExtra(DeleteActivity.EXTRA_URI, t.contentUri)
                        putExtra(DeleteActivity.EXTRA_TITLE, t.title)
                        putExtra(EXTRA_DELETED_TRACK_ID, t.id)
                    })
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
            )
        }

        pendingTrackForPlaylist?.let { pending ->
            AddToPlaylistSheet(
                tracks = listOf(pending),
                workScope = scope,
                allTracks = uiState.tracks,
                trashedIds = uiState.trashedIds,
            ) { pendingTrackForPlaylist = null }
        }
    }
}

@Composable
private fun ListDisplayOptionsDialog(
    prefs: ListDisplayPrefs,
    onChange: (ListDisplayPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.displayOptionsTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DisplayToggleRow(s.displayAlbumArt, prefs.showAlbumArt) {
                    onChange(prefs.copy(showAlbumArt = it))
                }
                DisplayToggleRow(s.displayArtist, prefs.showArtist) {
                    onChange(prefs.copy(showArtist = it))
                }
                DisplayToggleRow(s.displayAlbum, prefs.showAlbum) {
                    onChange(prefs.copy(showAlbum = it))
                }
                DisplayToggleRow(s.displayFolder, prefs.showFolder) {
                    onChange(prefs.copy(showFolder = it))
                }
                DisplayToggleRow(s.displayDuration, prefs.showDuration) {
                    onChange(prefs.copy(showDuration = it))
                }
                DisplayToggleRow(s.displayFilename, prefs.showFilename) {
                    onChange(prefs.copy(showFilename = it))
                }
                DisplayToggleRow(s.displaySize, prefs.showSize) {
                    onChange(prefs.copy(showSize = it))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.closeLabel) }
        },
    )
}

@Composable
private fun DisplayToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LanguagePickerDialog(
    currentLanguage: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.languageMenu, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                AppLanguage.entries.forEach { lang ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(lang) }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = lang == currentLanguage,
                            onClick = { onSelect(lang) },
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            lang.nativeName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (lang == currentLanguage) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(s.closeLabel) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreen(
    uiState: MariaUiState,
    listState: LazyListState,
    folderListState: LazyListState,
    controller: MediaController?,
    snackbarHostState: SnackbarHostState,
    onSortChange: (SortMode) -> Unit,
    onToggleSortDirection: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleFolderView: (Boolean) -> Unit,
    onOpenFolder: (String?) -> Unit,
    onPlayAllVisible: () -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onShuffleClick: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onOpenDisplayOptions: () -> Unit,
    onOpenManageTabs: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onLyricsClick: () -> Unit,
    onDismissLyricsAlert: () -> Unit,
    onSelfTestClick: () -> Unit,
    onNowPlayingExpand: () -> Unit,
    onSelectCollection: (Collection) -> Unit,
    onAddCollection: () -> Unit,
    onEditCollection: (Collection) -> Unit,
    onRemoveFromCollection: (String, Set<Long>) -> Unit,
    onDeleteRequest: (Track) -> Unit,
    onPermanentDeleteRequest: (Track) -> Unit,
    onRestoreRequest: (Track) -> Unit,
    onRestoreAll: () -> Unit,
    onEmptyTrash: () -> Unit,
    onBulkTrash: (List<Long>) -> Unit,
) {
    val s = LocalStrings.current
    var sortMenuOpen by remember { mutableStateOf(false) }
    var toolsMenuOpen by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showBulkDeleteDialog by remember { mutableStateOf(false) }
    var showEmptyTrashDialog by remember { mutableStateOf(false) }
    var showBulkAddDialog by remember { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var localQuery by rememberSaveable { mutableStateOf(uiState.query) }
    var showAbout by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val visible = uiState.visibleTracks
    val isTrashTab = uiState.selectedCollectionId == CollectionRepository.TRASH_ID
    val canRemoveFromTab = uiState.selectedCollectionId != CollectionRepository.ALL_ID &&
        uiState.selectedCollectionId != CollectionRepository.TRASH_ID

    val trashedCount = remember(uiState.tracks, uiState.trashedIds) {
        uiState.tracks?.count { it.id in uiState.trashedIds } ?: uiState.trashedIds.size
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashDialog = false },
            title = { Text(s.emptyTrashTitle) },
            text = { Text(s.emptyTrashBody(trashedCount)) },
            confirmButton = {
                TextButton(onClick = {
                    showEmptyTrashDialog = false
                    onEmptyTrash()
                }) { Text(s.emptyTrashAction, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyTrashDialog = false }) { Text(s.cancelLabel) }
            },
        )
    }

    if (showBulkDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteDialog = false },
            title = { Text(s.bulkTrashTitle(selectedIds.size)) },
            text = { Text(s.bulkTrashBody) },
            confirmButton = {
                TextButton(onClick = {
                    val ids = visible?.filter { it.id in selectedIds }?.map { it.id } ?: emptyList()
                    onBulkTrash(ids)
                    selectionMode = false
                    selectedIds = emptySet()
                    showBulkDeleteDialog = false
                }) { Text(s.moveAction) }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteDialog = false }) { Text(s.cancelLabel) }
            },
        )
    }

    if (showBulkAddDialog) {
        val selectedTracks = visible?.filter { it.id in selectedIds } ?: emptyList()
        if (selectedTracks.isNotEmpty()) {
            AddToPlaylistSheet(
                tracks = selectedTracks,
                workScope = scope,
                allTracks = uiState.tracks,
                trashedIds = uiState.trashedIds,
            ) {
                showBulkAddDialog = false
                selectionMode = false
                selectedIds = emptySet()
            }
        } else {
            showBulkAddDialog = false
        }
    }

    if (showAbout) {
        AboutDialog { showAbout = false }
    }

    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(searchActive) {
        if (searchActive) searchFocusRequester.requestFocus()
    }

    BackHandler(enabled = searchActive) {
        searchActive = false
        localQuery = ""
        onQueryChange("")
    }

    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    BackHandler(enabled = uiState.folderViewEnabled && uiState.openFolderName != null) {
        onOpenFolder(null)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        Color.Transparent,
                        Color.Transparent,
                    )
                )
            ),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                if (selectionMode) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        title = {
                            Text(
                                s.selectedCount(selectedIds.size),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = {
                                selectionMode = false
                                selectedIds = emptySet()
                            }) {
                                Icon(
                                    painterResource(R.drawable.ic_close),
                                    s.cancelLabel,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                        actions = {
                            if (canRemoveFromTab && selectedIds.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        onRemoveFromCollection(uiState.selectedCollectionId, selectedIds)
                                        selectionMode = false
                                        selectedIds = emptySet()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.testTag("selection_remove_from_tab"),
                                ) {
                                    Text(
                                        s.removeFromListAction,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showBulkDeleteDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_delete),
                                    s.deleteLabel,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = { showBulkAddDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_playlist),
                                    s.addToPlaylistTitle,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    val selected = visible?.filter { it.id in selectedIds } ?: emptyList()
                                    if (selected.isNotEmpty()) {
                                        val uris = ArrayList(selected.map { Uri.parse(it.contentUri) })
                                        val share = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                            type = "audio/*"
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, s.shareTracksTitle(selected.size)))
                                        selectionMode = false
                                        selectedIds = emptySet()
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize().size(40.dp),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_share),
                                    "Share",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        navigationIcon = {
                            if (searchActive) {
                                IconButton(
                                    onClick = {
                                        searchActive = false
                                        localQuery = ""
                                        onQueryChange("")
                                    },
                                    modifier = Modifier.testTag("close_search_button"),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        s.closeSearchDesc,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { showAbout = true },
                                    modifier = Modifier.testTag("about_logo_button"),
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.ic_launcher_foreground),
                                        contentDescription = s.aboutMenu,
                                        modifier = Modifier.size(34.dp),
                                    )
                                }
                            }
                        },
                        title = {
                            if (searchActive) {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(end = 10.dp)
                                        .height(44.dp),
                                ) {
                                    Row(
                                        Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_search),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            if (localQuery.isEmpty()) {
                                                Text(
                                                    s.searchHint,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            BasicTextField(
                                                value = localQuery,
                                                onValueChange = { next ->
                                                    localQuery = next
                                                    onQueryChange(next)
                                                },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(searchFocusRequester)
                                                    .testTag("search_input"),
                                            )
                                        }
                                        if (localQuery.isNotEmpty()) {
                                            IconButton(
                                                onClick = {
                                                    localQuery = ""
                                                    onQueryChange("")
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize().size(32.dp),
                                            ) {
                                                Icon(
                                                    painterResource(R.drawable.ic_close),
                                                    contentDescription = s.closeSearchDesc,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column {
                                    Text(
                                        s.appName,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                    val sub = if (uiState.folderViewEnabled && uiState.openFolderName == null) {
                                        s.foldersHeader(uiState.folderItems.size)
                                    } else {
                                        s.tracksCount(visible?.size ?: 0)
                                    }
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        },
                        actions = {
                            if (!searchActive) {
                                val sz = Modifier.minimumInteractiveComponentSize().size(38.dp)
                                val isz = Modifier.size(20.dp)
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isTrashTab && !visible.isNullOrEmpty()) {
                                        IconButton(onClick = onRestoreAll, modifier = sz) {
                                            Icon(
                                                painterResource(R.drawable.ic_restore),
                                                s.undoLabel,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = isz,
                                            )
                                        }
                                        IconButton(onClick = { showEmptyTrashDialog = true }, modifier = sz) {
                                            Icon(
                                                painterResource(R.drawable.ic_delete),
                                                s.emptyTrashAction,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = isz,
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { searchActive = true },
                                        modifier = sz.testTag("search_button"),
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_search),
                                            s.searchDesc,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = isz,
                                        )
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { sortMenuOpen = true },
                                            modifier = sz.testTag("sort_button"),
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.ic_sort),
                                                s.sortDesc,
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = isz,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = sortMenuOpen,
                                            onDismissRequest = { sortMenuOpen = false },
                                            modifier = Modifier.heightIn(max = 460.dp),
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    val dirLabel = if (uiState.sortAscending) s.sortAscShort else s.sortDescShort
                                                    Text(
                                                        "$dirLabel · ${s.sortReverseLabel}",
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                },
                                                onClick = {
                                                    onToggleSortDirection()
                                                    sortMenuOpen = false
                                                },
                                            )
                                            HorizontalDivider()
                                            SortMode.entries.forEach { m ->
                                                val isActive = m == uiState.sortMode
                                                val mark = if (isActive) {
                                                    if (uiState.sortAscending) "✓ ↑ " else "✓ ↓ "
                                                } else "     "
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            mark + m.localizedLabel(s),
                                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                                        )
                                                    },
                                                    onClick = {
                                                        onSortChange(m)
                                                        sortMenuOpen = false
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = { onToggleFolderView(!uiState.folderViewEnabled) },
                                        modifier = sz.testTag("folder_view_toggle"),
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_folder),
                                            contentDescription = s.folderViewToggleDesc,
                                            tint = if (uiState.folderViewEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = isz,
                                        )
                                    }

                                    IconButton(
                                        onClick = onShuffleClick,
                                        modifier = sz.testTag("shuffle_button"),
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_shuffle),
                                            contentDescription = s.shuffleDesc,
                                            tint = if (uiState.playback.shuffleEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = isz,
                                        )
                                    }

                                    Box {
                                        IconButton(
                                            onClick = { toolsMenuOpen = true },
                                            modifier = sz.testTag("tools_button"),
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.ic_settings),
                                                s.toolsDesc,
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = isz,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = toolsMenuOpen,
                                            onDismissRequest = { toolsMenuOpen = false },
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(s.displayOptionsMenu) },
                                                onClick = {
                                                    toolsMenuOpen = false
                                                    onOpenDisplayOptions()
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(s.manageTabsTitle) },
                                                onClick = {
                                                    toolsMenuOpen = false
                                                    onOpenManageTabs()
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(s.languageMenu) },
                                                onClick = {
                                                    toolsMenuOpen = false
                                                    onOpenLanguagePicker()
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(s.selfTestMenu) },
                                                onClick = {
                                                    onSelfTestClick()
                                                    toolsMenuOpen = false
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = { Text(s.aboutMenu) },
                                                onClick = {
                                                    showAbout = true
                                                    toolsMenuOpen = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NowPlayingBar(
                    controller = controller,
                    onLyricsClick = onLyricsClick,
                    onExpand = onNowPlayingExpand,
                    activeArt = uiState.activeArt,
                )
            },
        ) { inner ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(inner)
                    .widthIn(max = 720.dp)
                    .align(Alignment.Center),
            ) {
                CollectionBar(
                    collections = uiState.collections,
                    selectedId = uiState.selectedCollectionId,
                    onSelect = onSelectCollection,
                    onAdd = onAddCollection,
                    onLongPress = onEditCollection,
                    onManageTabs = onOpenManageTabs,
                    counts = uiState.collectionCounts,
                )

                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when {
                        uiState.scanning -> CenterText(s.scanningLibrary)
                        uiState.folderViewEnabled && uiState.openFolderName == null -> {
                            val folders = uiState.folderItems
                            if (folders.isEmpty()) {
                                val msg = if (uiState.query.isNotBlank()) {
                                    s.noSearchResults(uiState.query)
                                } else {
                                    s.noMatchingTracks
                                }
                                CenterText(msg)
                            } else {
                                LazyColumn(
                                    state = folderListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 12.dp,
                                        end = 12.dp,
                                        top = 8.dp,
                                        bottom = 18.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(folders, key = { it.name }) { folder ->
                                        GlassCard(
                                            onClick = { onOpenFolder(folder.name) },
                                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                            modifier = Modifier.testTag("folder_row_${folder.name}"),
                                        ) {
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    Modifier
                                                        .size(44.dp)
                                                        .clip(MaterialTheme.shapes.medium)
                                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        painterResource(R.drawable.ic_folder),
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        folder.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        "${s.tracksUnit(folder.trackCount)} · ${formatDuration(folder.totalDurationMs)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                    )
                                                }
                                                Icon(
                                                    painterResource(R.drawable.ic_play_arrow),
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        visible.isNullOrEmpty() -> {
                            val isFavTab = uiState.selectedCollectionId == CollectionRepository.FAVORITES_ID
                            val msg = when {
                                uiState.tracks.isNullOrEmpty() -> s.noAudioFound
                                uiState.query.isNotBlank() -> s.noSearchResults(uiState.query)
                                isFavTab -> s.noFavoritesYet
                                isTrashTab -> s.trashEmpty
                                uiState.openFolderName != null -> s.noTracksInFolder(uiState.openFolderName)
                                else -> s.noMatchingTracks
                            }
                            Column(Modifier.fillMaxSize()) {
                                if (uiState.folderViewEnabled && uiState.openFolderName != null) {
                                    OpenFolderHeader(
                                        folderName = uiState.openFolderName,
                                        trackCount = 0,
                                        onBack = { onOpenFolder(null) },
                                        onPlayAll = onPlayAllVisible,
                                    )
                                }
                                CenterText(msg)
                            }
                        }
                        else -> {
                            Column(Modifier.fillMaxSize()) {
                                if (uiState.folderViewEnabled && uiState.openFolderName != null) {
                                    OpenFolderHeader(
                                        folderName = uiState.openFolderName,
                                        trackCount = visible.size,
                                        onBack = { onOpenFolder(null) },
                                        onPlayAll = onPlayAllVisible,
                                    )
                                }

                                Box(Modifier.fillMaxWidth().weight(1f)) {
                                    val sections = remember(visible, uiState.sortMode) {
                                        if (uiState.sortMode in setOf(
                                                SortMode.RECENT, SortMode.DURATION, SortMode.SIZE
                                            )
                                        ) {
                                            emptyList()
                                        } else {
                                            val keyOf: (Track) -> Char = when (uiState.sortMode) {
                                                SortMode.TITLE -> { t -> t.title.firstOrNull()?.uppercaseChar() ?: '#' }
                                                SortMode.ARTIST -> { t -> (t.artist ?: "").firstOrNull()?.uppercaseChar() ?: '#' }
                                                SortMode.ALBUM -> { t -> (t.album ?: "").firstOrNull()?.uppercaseChar() ?: '#' }
                                                SortMode.FILENAME -> { t -> t.filename.ifBlank { t.title }.firstOrNull()?.uppercaseChar() ?: '#' }
                                                SortMode.FOLDER -> { t -> t.folder.firstOrNull()?.uppercaseChar() ?: '#' }
                                                else -> { _ -> '#' }
                                            }
                                            val firsts = LinkedHashMap<Char, Int>()
                                            visible.forEachIndexed { idx, t ->
                                                val c = keyOf(t)
                                                if (!firsts.containsKey(c)) firsts[c] = idx
                                            }
                                            firsts.entries
                                                .sortedWith(compareBy({ if (it.key == '#') 0 else 1 }, { it.key }))
                                                .map { it.key.toString() to it.value }
                                        }
                                    }
                                    var bubbleLetter by remember { mutableStateOf<String?>(null) }
                                    val disp = uiState.listDisplayPrefs

                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 12.dp,
                                            end = if (sections.isEmpty()) 12.dp else 20.dp,
                                            top = 6.dp,
                                            bottom = 18.dp,
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(visible, key = { it.id }) { t ->
                                            val isActive = t.id == uiState.playback.trackId
                                            val subtitle = remember(t, disp) {
                                                buildList {
                                                    if (disp.showArtist && !t.artist.isNullOrBlank()) add(t.artist)
                                                    if (disp.showAlbum && !t.album.isNullOrBlank()) add(t.album)
                                                    if (disp.showFolder && t.folder.isNotBlank()) add(t.folder)
                                                    if (disp.showFilename && t.filename.isNotBlank()) add(t.filename)
                                                    if (disp.showDuration && t.durationMs > 0L) add(formatDuration(t.durationMs))
                                                    if (disp.showSize && t.sizeBytes > 0L) add(formatFileSize(t.sizeBytes))
                                                }.joinToString(" · ")
                                            }
                                            GlassTrackRow(
                                                title = t.title,
                                                subtitle = subtitle,
                                                isFavorite = t.id in uiState.favorites,
                                                onFavClick = { onToggleFavorite(t.id) },
                                                onDeleteClick = {
                                                    if (isTrashTab) onPermanentDeleteRequest(t) else onDeleteRequest(t)
                                                },
                                                deleteIsPermanent = isTrashTab,
                                                restoreMode = isTrashTab,
                                                onRestoreClick = { onRestoreRequest(t) },
                                                onRemoveFromTabClick = if (canRemoveFromTab &&
                                                    uiState.selectedCollectionId != CollectionRepository.FAVORITES_ID
                                                ) {
                                                    { onRemoveFromCollection(uiState.selectedCollectionId, setOf(t.id)) }
                                                } else null,
                                                onClick = {
                                                    if (selectionMode) {
                                                        val next = if (t.id in selectedIds) selectedIds - t.id else selectedIds + t.id
                                                        selectedIds = next
                                                        if (next.isEmpty()) selectionMode = false
                                                    } else {
                                                        onTrackClick(t)
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedIds = setOf(t.id)
                                                    } else {
                                                        val next = if (t.id in selectedIds) selectedIds - t.id else selectedIds + t.id
                                                        selectedIds = next
                                                        if (next.isEmpty()) selectionMode = false
                                                    }
                                                },
                                                isActive = isActive,
                                                isPlaying = isActive && uiState.playback.isPlaying,
                                                isSelected = t.id in selectedIds,
                                                track = t,
                                                showAlbumArt = disp.showAlbumArt,
                                                savedPositionMs = uiState.savedPositions[t.id] ?: 0L,
                                            )
                                        }
                                    }

                                    AlphabetIndex(
                                        sections = sections,
                                        onLetterSelected = { index -> scope.launch { listState.scrollToItem(index) } },
                                        onLetterChange = { bubbleLetter = it },
                                        modifier = Modifier.align(Alignment.CenterEnd),
                                    )

                                    bubbleLetter?.let { letter ->
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.Center)
                                                .size(72.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                    CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                letter,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                fontSize = 32.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Subtle, non-intrusive fading corner pill when background lyrics probe finds lyrics
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.lyricsAlert != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                            ),
                            shadowElevation = 6.dp,
                            tonalElevation = 4.dp,
                            onClick = onLyricsClick,
                            modifier = Modifier.testTag("lyrics_found_pill"),
                        ) {
                            Row(
                                Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_lyrics),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    s.lyricsFoundPill,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = onDismissLyricsAlert,
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = s.closeLabel,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenFolderHeader(
    folderName: String,
    trackCount: Int,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
) {
    val s = LocalStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack, modifier = Modifier.testTag("folder_back_button")) {
                Text("← ${s.backToFolders}")
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    folderName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    s.tracksUnit(trackCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (trackCount > 0) {
                TextButton(onClick = onPlayAll, modifier = Modifier.testTag("folder_play_all")) {
                    Text(s.folderPlayAll, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CenterText(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}

@Composable
private fun AlphabetIndex(
    sections: List<Pair<String, Int>>,
    onLetterSelected: (Int) -> Unit,
    onLetterChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (sections.isEmpty()) return
    val currentSelected by rememberUpdatedState(onLetterSelected)
    val currentChange by rememberUpdatedState(onLetterChange)
    Box(
        modifier = modifier
            .width(20.dp)
            .fillMaxHeight()
            .pointerInput(sections) {
                val itemHeightPx = size.height.toFloat() / sections.size.coerceAtLeast(1)
                fun pick(y: Float): Int =
                    (y / itemHeightPx).toInt().coerceIn(0, sections.lastIndex)
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        var idx = pick(down.position.y)
                        currentChange(sections[idx].first)
                        currentSelected(sections[idx].second)
                        while (true) {
                            val event = awaitPointerEvent()
                            event.changes.forEach { change ->
                                if (change.pressed) {
                                    idx = pick(change.position.y)
                                    currentChange(sections[idx].first)
                                    currentSelected(sections[idx].second)
                                    change.consume()
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                        currentChange(null)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            sections.forEach { (letter, _) ->
                Text(
                    text = letter,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(vertical = 1.dp),
                )
            }
        }
    }
}
