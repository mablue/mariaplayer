package ir.mariaplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import ir.mariaplayer.FolderInfo
import ir.mariaplayer.MariaUiState
import ir.mariaplayer.R
import ir.mariaplayer.comparatorFor
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.playback.LocalPlaybackRepository
import ir.mariaplayer.playback.NowPlayingBar
import ir.mariaplayer.playback.NowPlayingSidePanel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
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
    onLongPressCollection: (Collection) -> Unit,
    onDeleteRequest: (Track) -> Unit,
    onPermanentDeleteRequest: (Track) -> Unit,
    onRestoreRequest: (Track) -> Unit,
    onRestoreAll: () -> Unit,
    onEmptyTrash: () -> Unit,
    onBulkTrash: (List<Long>) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onFavoriteLongClick: (Track) -> Unit,
    onActiveTrackFavoriteClick: (Track) -> Unit,
    onActiveTrackFavoriteLongClick: (Track) -> Unit,
    onShareTracks: (List<Track>) -> Unit,
    autoPlayArmed: Boolean = false,
    onOpenAutoPlayHub: () -> Unit = {},
    onOpenCarMode: () -> Unit = {},
) {
    val s = LocalStrings.current
    val keyboardController = LocalSoftwareKeyboardController.current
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

    val scope = rememberCoroutineScope()
    val visible = uiState.visibleTracks
    val isTrashTab = uiState.selectedCollectionId == CollectionRepository.TRASH_ID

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
                sourceCollectionId = uiState.selectedCollectionId,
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

    BoxWithConstraints(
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
        val isLandscape = maxWidth > maxHeight && maxWidth >= 540.dp
        val repoState = LocalPlaybackRepository.current?.state?.collectAsState()?.value
        val hasActivePlayer = controller != null && !repoState?.title.isNullOrEmpty()
        val appBarHeight = if (isLandscape) 52.dp else TopAppBarDefaults.TopAppBarExpandedHeight

        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                if (selectionMode) {
                    TopAppBar(
                        expandedHeight = appBarHeight,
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
                            if (visible != null && visible.isNotEmpty()) {
                                val allSelected = selectedIds.size >= visible.size
                                IconButton(
                                    onClick = {
                                        selectedIds = if (allSelected) {
                                            emptySet()
                                        } else {
                                            visible.mapTo(HashSet()) { it.id }
                                        }
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_check),
                                        s.selectAllLabel,
                                        tint = if (allSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showBulkDeleteDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize(),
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
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_playlist),
                                    s.moveToPlaylistTitle,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    val selected = visible?.filter { it.id in selectedIds } ?: emptyList()
                                    if (selected.isNotEmpty()) {
                                        onShareTracks(selected)
                                        selectionMode = false
                                        selectedIds = emptySet()
                                    }
                                },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_share),
                                    s.shareDesc,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                } else {
                    TopAppBar(
                        expandedHeight = appBarHeight,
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
                                        keyboardController?.hide()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("close_search_button"),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_arrow_back),
                                        s.closeSearchDesc,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = { showAbout = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("about_logo_button"),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Image(
                                            painter = painterResource(R.drawable.ic_launcher_foreground),
                                            contentDescription = s.aboutMenu,
                                            modifier = Modifier.size(32.dp),
                                        )
                                    }
                                }
                            }
                        },
                        title = {
                            if (searchActive) {
                                Surface(
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                                keyboardActions = KeyboardActions(
                                                    onSearch = { keyboardController?.hide() }
                                                ),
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
                                                modifier = Modifier.minimumInteractiveComponentSize(),
                                            ) {
                                                Icon(
                                                    painterResource(R.drawable.ic_close),
                                                    contentDescription = s.clearSearchLabel,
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
                                        style = MaterialTheme.typography.titleMedium,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            if (!searchActive) {
                                val iconSz = Modifier.size(20.dp)
                                if (!uiState.scanning && !isTrashTab) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .width(40.dp)
                                            .clip(CircleShape)
                                            .clickable { onToggleFolderView(!uiState.folderViewEnabled) }
                                            .testTag("folder_view_toggle"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (uiState.folderViewEnabled) {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    } else {
                                                        Color.Transparent
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painterResource(R.drawable.ic_folder),
                                                contentDescription = s.folderViewToggleDesc,
                                                tint = if (uiState.folderViewEnabled) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                                modifier = iconSz,
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .width(40.dp)
                                        .clip(CircleShape)
                                        .clickable { searchActive = true }
                                        .testTag("search_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_search),
                                        s.searchDesc,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = iconSz,
                                    )
                                }

                                Box {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .width(40.dp)
                                            .clip(CircleShape)
                                            .clickable { sortMenuOpen = true }
                                            .testTag("sort_button"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_sort),
                                            s.sortDesc,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = iconSz,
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

                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .width(40.dp)
                                        .clip(CircleShape)
                                        .clickable(onClick = onShuffleClick)
                                        .testTag("shuffle_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (uiState.playback.shuffleEnabled) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    Color.Transparent
                                                }
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_shuffle),
                                            contentDescription = s.shuffleDesc,
                                            tint = if (uiState.playback.shuffleEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = iconSz,
                                        )
                                    }
                                }

                                Box {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .width(40.dp)
                                            .clip(CircleShape)
                                            .clickable { toolsMenuOpen = true }
                                            .testTag("tools_button"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painterResource(R.drawable.ic_settings),
                                            s.toolsDesc,
                                            tint = if (autoPlayArmed) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = iconSz,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = toolsMenuOpen,
                                        onDismissRequest = { toolsMenuOpen = false },
                                    ) {
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    painterResource(R.drawable.ic_bolt),
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            },
                                            text = {
                                                Text(
                                                    text = s.autoPlay.menuAutoPlayTitle,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            },
                                            onClick = {
                                                toolsMenuOpen = false
                                                onOpenAutoPlayHub()
                                            },
                                            modifier = Modifier.testTag("menu_autoplay_hub"),
                                        )
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    painterResource(R.drawable.ic_directions_car),
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            },
                                            text = { Text(s.autoPlay.menuCarModeTitle) },
                                            onClick = {
                                                toolsMenuOpen = false
                                                onOpenCarMode()
                                            },
                                            modifier = Modifier.testTag("menu_car_mode"),
                                        )
                                        HorizontalDivider()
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
                        },
                    )
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!isLandscape) {
                    val activeTrack = uiState.activeTrack
                    NowPlayingBar(
                        controller = controller,
                        onLyricsClick = onLyricsClick,
                        onExpand = onNowPlayingExpand,
                        activeArt = uiState.activeArt,
                        isFavorite = activeTrack?.id?.let { it in uiState.favorites } == true,
                        onFavoriteClick = activeTrack?.let { t -> { onActiveTrackFavoriteClick(t) } },
                        onFavoriteLongClick = activeTrack?.let { t -> { onActiveTrackFavoriteLongClick(t) } },
                        onShareClick = activeTrack?.let { t -> { onShareTracks(listOf(t)) } },
                        onDeleteClick = activeTrack?.let { t -> { onDeleteRequest(t) } },
                    )
                }
            },
        ) { inner ->
            val trashBannerBlock: @Composable () -> Unit = {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            s.trashBannerHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                            softWrap = true,
                        )
                        TextButton(onClick = onRestoreAll) {
                            Text(s.restoreAllLabel, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { showEmptyTrashDialog = true }) {
                            Text(
                                s.emptyTrashAction,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            val renderCollectionPage: @Composable (Collection, Boolean) -> Unit = { pageColl, isCurrentPage ->
                val pageIsTrash = pageColl.id == CollectionRepository.TRASH_ID
                val pageOpenFolder = if (isCurrentPage) uiState.openFolderName else null
                val pageFolderView = uiState.folderViewEnabled && !pageIsTrash

                val previewPool = remember(
                    isCurrentPage,
                    pageColl,
                    uiState.tracks,
                    uiState.collections,
                    uiState.trashedIds,
                    uiState.blacklistedIds,
                    uiState.ruleEvalContext,
                ) {
                    if (isCurrentPage) null else {
                        val all = uiState.tracks ?: return@remember null
                        val excludedAll = CollectionRepository.computeExcludedIds(
                            all, uiState.collections, uiState.trashedIds, uiState.blacklistedIds, uiState.ruleEvalContext,
                        )
                        val ownExcl = when {
                            pageColl.id == CollectionRepository.ALL_ID -> emptySet()
                            pageColl.excludeFromOthers -> {
                                val ownIds = CollectionRepository.resolveTracks(
                                    all, pageColl, uiState.trashedIds, uiState.blacklistedIds, emptySet(), uiState.ruleEvalContext,
                                ).mapTo(HashSet()) { it.id }
                                excludedAll - ownIds
                            }
                            else -> excludedAll
                        }
                        CollectionRepository.resolveTracks(
                            all, pageColl, uiState.trashedIds, uiState.blacklistedIds, ownExcl, uiState.ruleEvalContext,
                        )
                    }
                }

                val pageFolders: List<FolderInfo> = if (isCurrentPage) {
                    uiState.folderItems
                } else {
                    remember(previewPool, uiState.query) {
                        val pool = previewPool ?: return@remember emptyList()
                        val q = uiState.query.trim().lowercase()
                        pool.asSequence()
                            .filter { t ->
                                t.folder.isNotEmpty() && (
                                    q.isEmpty() ||
                                        t.title.lowercase().contains(q) ||
                                        t.artist?.lowercase()?.contains(q) == true ||
                                        t.album?.lowercase()?.contains(q) == true ||
                                        t.filename.lowercase().contains(q) ||
                                        t.folder.lowercase().contains(q)
                                    )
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
                }

                val pageTracks: List<Track>? = if (isCurrentPage) {
                    uiState.visibleTracks
                } else {
                    remember(previewPool, uiState.query, uiState.sortMode, uiState.sortAscending) {
                        val pool = previewPool ?: return@remember null
                        val q = uiState.query.trim().lowercase()
                        val cmp = comparatorFor(uiState.sortMode, uiState.sortAscending)
                        pool.asSequence()
                            .filter { t ->
                                q.isEmpty() ||
                                    t.title.lowercase().contains(q) ||
                                    t.artist?.lowercase()?.contains(q) == true ||
                                    t.album?.lowercase()?.contains(q) == true ||
                                    t.filename.lowercase().contains(q) ||
                                    t.folder.lowercase().contains(q)
                            }
                            .sortedWith(cmp)
                            .toList()
                    }
                }

                val pageTrackListState = if (isCurrentPage) listState else rememberLazyListState()
                val pageFolderListState = if (isCurrentPage) folderListState else rememberLazyListState()

                Box(Modifier.fillMaxSize()) {
                    when {
                        uiState.scanning -> ScanningStateView(s.scanningLibrary)
                        pageFolderView && pageOpenFolder == null -> {
                            if (pageFolders.isEmpty()) {
                                EmptyStateView(
                                    iconRes = if (uiState.query.isNotBlank()) R.drawable.ic_search else R.drawable.ic_folder,
                                    message = if (uiState.query.isNotBlank()) {
                                        s.noSearchResults(uiState.query)
                                    } else {
                                        s.noMatchingTracks
                                    },
                                    actionLabel = if (uiState.query.isNotBlank()) s.clearSearchLabel else null,
                                    onAction = if (uiState.query.isNotBlank()) {
                                        {
                                            localQuery = ""
                                            onQueryChange("")
                                        }
                                    } else null,
                                )
                            } else {
                                LazyColumn(
                                    state = pageFolderListState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 10.dp,
                                        end = 10.dp,
                                        top = 6.dp,
                                        bottom = 18.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    items(pageFolders, key = { it.name }) { folder ->
                                        val activeTrack = uiState.activeTrack
                                        val isActiveFolder = activeTrack != null &&
                                            activeTrack.folder.isNotEmpty() &&
                                            activeTrack.folder == folder.name &&
                                            activeTrack.id in folder.trackIds
                                        val folderIsPlaying = isActiveFolder && uiState.playback.isPlaying
                                        val folderBg by animateColorAsState(
                                            targetValue = if (isActiveFolder) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.68f)
                                            },
                                            label = "folderCardBg",
                                        )
                                        val folderBorder by animateColorAsState(
                                            targetValue = if (isActiveFolder) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
                                            },
                                            label = "folderCardBorder",
                                        )
                                        GlassCard(
                                            onClick = { onOpenFolder(folder.name) },
                                            containerColor = folderBg,
                                            borderColor = folderBorder,
                                            borderWidth = if (isActiveFolder) 1.3.dp else 0.6.dp,
                                            modifier = Modifier.testTag("folder_row_${folder.name}"),
                                        ) {
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(
                                                    Modifier.size(48.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Box(
                                                        Modifier
                                                            .size(46.dp)
                                                            .clip(MaterialTheme.shapes.medium)
                                                            .background(
                                                                if (isActiveFolder) {
                                                                    MaterialTheme.colorScheme.primary
                                                                } else {
                                                                    MaterialTheme.colorScheme.primaryContainer
                                                                }
                                                            ),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            painterResource(R.drawable.ic_folder),
                                                            contentDescription = null,
                                                            tint = if (isActiveFolder) {
                                                                MaterialTheme.colorScheme.onPrimary
                                                            } else {
                                                                MaterialTheme.colorScheme.onPrimaryContainer
                                                            },
                                                            modifier = Modifier.size(22.dp),
                                                        )
                                                    }
                                                    if (isActiveFolder) {
                                                        Box(
                                                            Modifier
                                                                .align(Alignment.BottomEnd)
                                                                .size(20.dp)
                                                                .clip(CircleShape)
                                                                .background(MaterialTheme.colorScheme.tertiary)
                                                                .border(
                                                                    1.5.dp,
                                                                    MaterialTheme.colorScheme.surface,
                                                                    CircleShape,
                                                                ),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Icon(
                                                                painterResource(
                                                                    if (folderIsPlaying) R.drawable.ic_pause
                                                                    else R.drawable.ic_play_arrow
                                                                ),
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onTertiary,
                                                                modifier = Modifier.size(12.dp),
                                                            )
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        folder.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = if (isActiveFolder) FontWeight.Bold else FontWeight.SemiBold,
                                                        color = if (isActiveFolder) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurface
                                                        },
                                                        softWrap = true,
                                                    )
                                                    Spacer(Modifier.height(2.dp))
                                                    Text(
                                                        "${s.tracksUnit(folder.trackCount)} · ${formatDuration(folder.totalDurationMs)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (isActiveFolder) {
                                                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        softWrap = true,
                                                    )
                                                    val folderActiveTitle = if (isActiveFolder) activeTrack?.title else null
                                                    if (folderActiveTitle != null) {
                                                        Spacer(Modifier.height(3.dp))
                                                        Text(
                                                            "♪ $folderActiveTitle",
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            softWrap = true,
                                                        )
                                                    }
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                if (isActiveFolder) {
                                                    Box(
                                                        Modifier
                                                            .size(34.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.primary),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            painterResource(
                                                                if (folderIsPlaying) R.drawable.ic_pause
                                                                else R.drawable.ic_play_arrow
                                                            ),
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onPrimary,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                } else {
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
                        }
                        pageTracks.isNullOrEmpty() -> {
                            val isFavTab = pageColl.id == CollectionRepository.FAVORITES_ID
                            val msg = when {
                                uiState.tracks.isNullOrEmpty() -> s.noAudioFound
                                uiState.query.isNotBlank() -> s.noSearchResults(uiState.query)
                                isFavTab -> s.noFavoritesYet
                                pageIsTrash -> s.trashEmpty
                                pageOpenFolder != null -> s.noTracksInFolder(pageOpenFolder)
                                else -> s.noMatchingTracks
                            }
                            val emptyIcon = when {
                                uiState.query.isNotBlank() -> R.drawable.ic_search
                                isFavTab -> R.drawable.ic_favorite_border
                                pageIsTrash -> R.drawable.ic_delete
                                pageOpenFolder != null -> R.drawable.ic_folder
                                else -> R.drawable.ic_playlist
                            }
                            Column(Modifier.fillMaxSize()) {
                                if (pageFolderView && pageOpenFolder != null) {
                                    OpenFolderHeader(
                                        folderName = pageOpenFolder,
                                        trackCount = 0,
                                        onBack = { onOpenFolder(null) },
                                    )
                                }
                                EmptyStateView(
                                    iconRes = emptyIcon,
                                    message = msg,
                                    actionLabel = if (uiState.query.isNotBlank()) s.clearSearchLabel else null,
                                    onAction = if (uiState.query.isNotBlank()) {
                                        {
                                            localQuery = ""
                                            onQueryChange("")
                                        }
                                    } else null,
                                )
                            }
                        }
                        else -> {
                            Column(Modifier.fillMaxSize()) {
                                if (pageFolderView && pageOpenFolder != null) {
                                    OpenFolderHeader(
                                        folderName = pageOpenFolder,
                                        trackCount = pageTracks.size,
                                        onBack = { onOpenFolder(null) },
                                    )
                                }

                                Box(Modifier.fillMaxWidth().weight(1f)) {
                                    val sections = remember(pageTracks, uiState.sortMode) {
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
                                            pageTracks.forEachIndexed { idx, t ->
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
                                        state = pageTrackListState,
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 10.dp,
                                            end = if (sections.isEmpty()) 10.dp else 28.dp,
                                            top = 6.dp,
                                            bottom = 18.dp,
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        items(pageTracks, key = { it.id }) { t ->
                                            val isActive = t.id == uiState.playback.trackId
                                            val durationText = remember(t.durationMs, disp.showDuration) {
                                                if (disp.showDuration && t.durationMs > 0L) formatDuration(t.durationMs) else null
                                            }
                                            val subtitle = remember(t, disp) {
                                                buildList {
                                                    if (disp.showArtist && !t.artist.isNullOrBlank()) add(t.artist)
                                                    if (disp.showAlbum && !t.album.isNullOrBlank()) add(t.album)
                                                    if (disp.showFolder && t.folder.isNotBlank()) add(t.folder)
                                                    if (disp.showFilename && t.filename.isNotBlank()) add(t.filename)
                                                    if (disp.showSize && t.sizeBytes > 0L) add(formatFileSize(t.sizeBytes))
                                                }.joinToString(" · ")
                                            }
                                            GlassTrackRow(
                                                title = t.title,
                                                subtitle = subtitle,
                                                isFavorite = t.id in uiState.favorites,
                                                onFavClick = { onToggleFavorite(t) },
                                                onFavLongClick = { onFavoriteLongClick(t) },
                                                onDeleteClick = {
                                                    if (pageIsTrash) onPermanentDeleteRequest(t) else onDeleteRequest(t)
                                                },
                                                deleteIsPermanent = pageIsTrash,
                                                restoreMode = pageIsTrash,
                                                onRestoreClick = { onRestoreRequest(t) },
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
                                                selectionMode = selectionMode,
                                                track = t,
                                                showAlbumArt = disp.showAlbumArt,
                                                savedPositionMs = uiState.savedPositions[t.id] ?: 0L,
                                                durationText = durationText,
                                                wrapText = disp.wrapText,
                                            )
                                        }
                                    }

                                    AlphabetIndex(
                                        sections = sections,
                                        onLetterSelected = { index -> scope.launch { pageTrackListState.scrollToItem(index) } },
                                        onLetterChange = { bubbleLetter = it },
                                        modifier = Modifier.align(Alignment.CenterEnd),
                                    )

                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = bubbleLetter != null,
                                        enter = fadeIn() + scaleIn(initialScale = 0.8f),
                                        exit = fadeOut() + scaleOut(targetScale = 0.8f),
                                        modifier = Modifier.align(Alignment.Center),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shadowElevation = 10.dp,
                                            border = BorderStroke(
                                                1.5.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                            ),
                                            modifier = Modifier.size(74.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    bubbleLetter.orEmpty(),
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
                    }
                }
            }

            val selectedCollIdx = remember(uiState.collections, uiState.selectedCollectionId) {
                uiState.collections.indexOfFirst { it.id == uiState.selectedCollectionId }.coerceAtLeast(0)
            }
            val pagerState = rememberPagerState(
                initialPage = selectedCollIdx,
                pageCount = { uiState.collections.size.coerceAtLeast(1) },
            )
            var syncedCollectionId by remember { mutableStateOf(uiState.selectedCollectionId) }
            var pagerInitialized by remember { mutableStateOf(false) }

            LaunchedEffect(uiState.selectedCollectionId, uiState.collections) {
                if (uiState.collections.isEmpty()) return@LaunchedEffect
                val targetIdx = uiState.collections.indexOfFirst { it.id == uiState.selectedCollectionId }
                if (targetIdx < 0) return@LaunchedEffect
                if (!pagerInitialized || uiState.selectedCollectionId != syncedCollectionId) {
                    syncedCollectionId = uiState.selectedCollectionId
                    if (!pagerInitialized || !uiState.navRestored) {
                        pagerState.scrollToPage(targetIdx)
                    } else if (pagerState.currentPage != targetIdx) {
                        pagerState.animateScrollToPage(targetIdx)
                    }
                    pagerInitialized = true
                }
            }

            LaunchedEffect(pagerState, uiState.collections) {
                snapshotFlow { pagerState.settledPage }.collect { page ->
                    val coll = uiState.collections.getOrNull(page) ?: return@collect
                    if (coll.id != syncedCollectionId) {
                        syncedCollectionId = coll.id
                        onSelectCollection(coll)
                    }
                }
            }

            val listContentBlock: @Composable (Modifier) -> Unit = { listContainerModifier ->
                Box(listContainerModifier.fillMaxWidth()) {
                    if (uiState.collections.isEmpty()) {
                        val fallbackColl = Collection(
                            id = uiState.selectedCollectionId,
                            label = s.allTabLabel,
                            rule = ir.mariaplayer.data.CollectionRule.All,
                        )
                        renderCollectionPage(fallbackColl, true)
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            userScrollEnabled = !selectionMode,
                            key = { page -> uiState.collections.getOrNull(page)?.id ?: page },
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val pageColl = uiState.collections.getOrNull(page)
                            if (pageColl != null) {
                                renderCollectionPage(pageColl, pageColl.id == uiState.selectedCollectionId)
                            }
                        }
                    }

                    val hasAlphaIndex = uiState.sortMode !in setOf(
                        SortMode.RECENT, SortMode.DURATION, SortMode.SIZE
                    ) && (!uiState.folderViewEnabled || uiState.openFolderName != null) && !visible.isNullOrEmpty()
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.lyricsAlert != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = if (hasAlphaIndex) 34.dp else 14.dp, bottom = 12.dp),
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

            if (isLandscape) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(inner),
                ) {
                    if (hasActivePlayer) {
                        Column(Modifier.weight(1.35f).fillMaxHeight()) {
                            CollectionBar(
                                collections = uiState.collections,
                                selectedId = uiState.selectedCollectionId,
                                onSelect = onSelectCollection,
                                onAdd = onAddCollection,
                                onLongPress = onLongPressCollection,
                                onManageTabs = onOpenManageTabs,
                                counts = uiState.collectionCounts,
                            )
                            if (isTrashTab && !visible.isNullOrEmpty()) {
                                trashBannerBlock()
                            }
                            listContentBlock(Modifier.weight(1f))
                        }

                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        )

                        val activeTrack = uiState.activeTrack
                        NowPlayingSidePanel(
                            controller = controller,
                            onLyricsClick = onLyricsClick,
                            onExpand = onNowPlayingExpand,
                            activeArt = uiState.activeArt,
                            isFavorite = activeTrack?.id?.let { it in uiState.favorites } == true,
                            onFavoriteClick = activeTrack?.let { t -> { onActiveTrackFavoriteClick(t) } },
                            onFavoriteLongClick = activeTrack?.let { t -> { onActiveTrackFavoriteLongClick(t) } },
                            onShareClick = activeTrack?.let { t -> { onShareTracks(listOf(t)) } },
                            onDeleteClick = activeTrack?.let { t -> { onDeleteRequest(t) } },
                            modifier = Modifier.weight(0.90f).fillMaxHeight(),
                        )
                    } else {
                        CollectionSidePanel(
                            collections = uiState.collections,
                            selectedId = uiState.selectedCollectionId,
                            onSelect = onSelectCollection,
                            onAdd = onAddCollection,
                            onLongPress = onLongPressCollection,
                            onManageTabs = onOpenManageTabs,
                            counts = uiState.collectionCounts,
                            modifier = Modifier
                                .weight(0.66f)
                                .widthIn(min = 190.dp, max = 260.dp)
                                .fillMaxHeight(),
                        )

                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        )

                        Column(Modifier.weight(1.34f).fillMaxHeight()) {
                            if (isTrashTab && !visible.isNullOrEmpty()) {
                                trashBannerBlock()
                            }
                            listContentBlock(Modifier.weight(1f))
                        }
                    }
                }
            } else {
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
                        onLongPress = onLongPressCollection,
                        onManageTabs = onOpenManageTabs,
                        counts = uiState.collectionCounts,
                    )

                    if (isTrashTab && !visible.isNullOrEmpty()) {
                        trashBannerBlock()
                    }

                    listContentBlock(Modifier.weight(1f))
                }
            }
        }
    }
}
