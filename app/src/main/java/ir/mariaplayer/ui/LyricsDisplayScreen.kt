package ir.mariaplayer.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.session.MediaController
import ir.mariaplayer.R
import ir.mariaplayer.data.Track
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.lyrics.LrcLine
import ir.mariaplayer.lyrics.LrcParser
import ir.mariaplayer.lyrics.LyricsCache
import ir.mariaplayer.lyrics.LyricsFetcher
import ir.mariaplayer.lyrics.LyricsProbeCache
import ir.mariaplayer.lyrics.LyricsResult
import ir.mariaplayer.playback.BookmarksDialog
import ir.mariaplayer.playback.LocalPlaybackRepository
import ir.mariaplayer.translate.OnlineTranslator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder

private sealed interface DispState {
    data object Editing : DispState
    data object Loading : DispState
    data class Results(val results: List<LyricsResult>) : DispState
    data class Preview(val result: LyricsResult, val all: List<LyricsResult>) : DispState
    data class Synced(val lines: List<LrcLine>) : DispState
    data class Plain(val text: String) : DispState
    data object NotFound : DispState
    data class Error(val msg: String) : DispState
    data object PasteSheet : DispState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LyricsDisplayScreen(
    controller: MediaController?,
    onBack: () -> Unit,
    allTracks: List<Track>? = null,
    favorites: Set<Long> = emptySet(),
    onToggleFavorite: (Long) -> Unit = {},
    onDeleteRequest: (Track) -> Unit = {},
    bookmarks: List<TrackBookmark> = emptyList(),
    onAddBookmark: (Long, Long, String) -> Unit = { _, _, _ -> },
    onRemoveBookmark: (Long, Long) -> Unit = { _, _ -> },
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onShareRequest: ((Track) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val strings = LocalStrings.current
    val repository = LocalPlaybackRepository.current
    val snapState = repository?.state?.collectAsState()
    val snap = snapState?.value

    val item = controller?.currentMediaItem
    val trackId = snap?.trackId ?: item?.mediaId?.toLongOrNull()
    val mediaId = trackId?.toString() ?: item?.mediaId
    val currentTrack: Track? = trackId?.let { id -> allTracks?.firstOrNull { it.id == id } }
    val isFav = currentTrack?.id?.let { it in favorites } == true
    val rawTitle = currentTrack?.title ?: snap?.title?.takeIf { it.isNotBlank() }
        ?: item?.mediaMetadata?.title?.toString().orEmpty()
    val rawArtist = currentTrack?.artist ?: snap?.artist?.takeIf { it.isNotBlank() }
        ?: item?.mediaMetadata?.artist?.toString().orEmpty()
    val filename = currentTrack?.filename
        ?: item?.mediaMetadata?.extras?.getString("filename").orEmpty()
    val folder = currentTrack?.folder
        ?: item?.mediaMetadata?.extras?.getString("folder").orEmpty()
    val durationMs = snap?.durationMs?.takeIf { it > 0 }
        ?: controller?.duration?.takeIf { it > 0 } ?: 0L

    var prefs by remember { mutableStateOf(DisplayPrefs()) }
    var settingsOpen by remember { mutableStateOf(false) }
    var bookmarkDialogOpen by remember { mutableStateOf(false) }
    var state by remember(mediaId) { mutableStateOf<DispState>(DispState.Editing) }
    var editingFrom by remember(mediaId) { mutableStateOf<DispState?>(null) }
    var trigger by remember(mediaId) { mutableIntStateOf(0) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(controller?.isPlaying ?: false) }
    var translations by remember(mediaId) { mutableStateOf<List<String>?>(null) }
    var translating by remember(mediaId) { mutableStateOf(false) }
    var translationFailed by remember(mediaId) { mutableStateOf(false) }
    var translationTrigger by remember(mediaId) { mutableIntStateOf(0) }

    val fnParsed = remember(filename) { parseFilename(filename) }
    var editTitle by remember(mediaId) {
        mutableStateOf(rawTitle.ifBlank { fnParsed?.second ?: "" })
    }
    var editArtist by remember(mediaId) {
        mutableStateOf(rawArtist.ifBlank { fnParsed?.first ?: "" })
    }

    LaunchedEffect(Unit) { prefs = LyricsDisplayPrefs.read(context) }

    LaunchedEffect(mediaId, trackId) {
        val id = trackId ?: run {
            state = DispState.Editing
            return@LaunchedEffect
        }
        val c = LyricsCache.read(context, id)
        state = when {
            !c.synced.isNullOrBlank() -> {
                val lines = LrcParser.parse(c.synced!!)
                if (lines.isNotEmpty()) DispState.Synced(lines) else DispState.Editing
            }
            !c.plain.isNullOrBlank() -> DispState.Plain(c.plain!!)
            else -> {
                val probed = LyricsProbeCache.get(id)
                when {
                    probed == null || probed.isEmpty() -> DispState.Editing
                    probed.size == 1 -> DispState.Preview(probed[0], probed)
                    else -> DispState.Results(probed)
                }
            }
        }
    }

    LaunchedEffect(mediaId, trigger) {
        if (trigger == 0) return@LaunchedEffect
        state = DispState.Loading
        try {
            val results = LyricsFetcher().fetchAll(
                editTitle, editArtist, (durationMs / 1000).toInt(),
            )
            if (trackId != null && results.isNotEmpty()) {
                LyricsProbeCache.put(trackId, results)
            }
            state = when {
                results.isEmpty() -> DispState.NotFound
                results.size == 1 -> DispState.Preview(results[0], results)
                else -> DispState.Results(results)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            state = DispState.Error(e.message ?: "search failed")
        }
    }

    LaunchedEffect(state, prefs.showTranslation, prefs.translationLang, trackId, translationTrigger) {
        if (!prefs.showTranslation) {
            translations = null
            translating = false
            translationFailed = false
            return@LaunchedEffect
        }
        val texts: List<String> = when (val s = state) {
            is DispState.Synced -> s.lines.map { it.text }
            is DispState.Plain -> s.text.lines()
            else -> {
                translating = false
                translationFailed = false
                return@LaunchedEffect
            }
        }
        if (texts.isEmpty()) {
            translations = null
            translating = false
            translationFailed = false
            return@LaunchedEffect
        }
        val id = trackId ?: return@LaunchedEffect

        val cached = LyricsCache.readTranslation(context, id, prefs.translationLang)
        if (cached != null && cached.size == texts.size) {
            translations = cached
            translating = false
            translationFailed = false
            return@LaunchedEffect
        }

        translations = null
        translating = true
        translationFailed = false
        try {
            val result = OnlineTranslator.translateBatch(texts, prefs.translationLang)
            if (result != null && result.size == texts.size) {
                translations = result
                translationFailed = false
                LyricsCache.writeTranslation(context, id, prefs.translationLang, result)
            } else {
                translations = null
                translationFailed = true
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) {
            translations = null
            translationFailed = true
        } finally {
            translating = false
        }
    }

    if (snap != null) {
        LaunchedEffect(snap.positionMs, snap.isPlaying) {
            positionMs = snap.positionMs
            playing = snap.isPlaying
        }
    }

    if (bookmarkDialogOpen && currentTrack != null) {
        BookmarksDialog(
            trackId = currentTrack.id,
            positionMs = positionMs,
            bookmarks = bookmarks,
            onAddBookmark = onAddBookmark,
            onRemoveBookmark = onRemoveBookmark,
            onSeekTo = { ms -> controller?.seekTo(ms) },
            onDismiss = { bookmarkDialogOpen = false },
        )
    }

    val bg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val onMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val isLyricsView = state is DispState.Synced || state is DispState.Plain
    var chromeVisible by remember(mediaId) { mutableStateOf(true) }
    var chromeInteractionTick by remember { mutableIntStateOf(0) }
    var controlsMenuOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(bg)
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
        val isLandscape = maxWidth > maxHeight
        val useTwoColLeftRail = isLandscape && maxHeight < 460.dp
        val landscapeLeftReserve = if (useTwoColLeftRail) 114.dp else 68.dp

        LaunchedEffect(
            isLyricsView,
            chromeVisible,
            chromeInteractionTick,
            isLandscape,
            settingsOpen,
            bookmarkDialogOpen,
            controlsMenuOpen,
        ) {
            if (!isLyricsView) {
                chromeVisible = true
                return@LaunchedEffect
            }
            if (settingsOpen || bookmarkDialogOpen || controlsMenuOpen) {
                chromeVisible = true
                return@LaunchedEffect
            }
            if (chromeVisible) {
                delay(if (isLandscape) 2400L else 3600L)
                chromeVisible = false
            }
        }

        val view = LocalView.current
        val immersiveHidden = isLyricsView && !chromeVisible
        DisposableEffect(immersiveHidden, view) {
            val window = context.findActivity()?.window
            val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
            if (immersiveHidden && insetsController != null) {
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController?.show(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                insetsController?.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        val topBarBlock: @Composable (Modifier) -> Unit = { barMod ->
            Row(
                barMod
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                chromeInteractionTick++
                            }
                        }
                    }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isSubBack = (editingFrom != null && state is DispState.Editing) ||
                    (state !is DispState.Editing && state !is DispState.Synced &&
                        state !is DispState.Plain && state !is DispState.NotFound &&
                        state !is DispState.Error)
                IconButton(
                    onClick = {
                        val restore = editingFrom
                        if (restore != null && state is DispState.Editing) {
                            state = restore
                            editingFrom = null
                        } else if (state is DispState.Editing || state is DispState.Synced ||
                            state is DispState.Plain || state is DispState.NotFound ||
                            state is DispState.Error) {
                            onBack()
                        } else {
                            state = DispState.Editing
                        }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_back_btn"),
                ) {
                    Icon(
                        painter = painterResource(
                            if (isSubBack) R.drawable.ic_arrow_back else R.drawable.ic_arrow_down
                        ),
                        contentDescription = strings.lyricsBackBtn,
                        tint = onBg,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        editTitle.ifBlank { rawTitle.ifBlank { "—" } },
                        color = onBg,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = if (isLandscape) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (editArtist.isNotBlank()) {
                        Text(
                            editArtist,
                            color = onMuted,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (currentTrack != null) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .combinedClickable(
                                role = Role.Button,
                                onClick = { onToggleFavorite(currentTrack.id) },
                                onLongClick = onAddToPlaylist?.let { cb ->
                                    {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        cb(currentTrack)
                                    }
                                },
                            )
                            .testTag("lyrics_favorite"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isFav) R.drawable.ic_favorite_filled
                                else R.drawable.ic_favorite_border
                            ),
                            contentDescription = if (isFav) strings.swipeDislikeLabel else strings.swipeFavoriteLabel,
                            tint = if (isFav) MaterialTheme.colorScheme.primary else onBg,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    IconButton(
                        onClick = { onDeleteRequest(currentTrack) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("lyrics_trash"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = strings.trashButton,
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (state !is DispState.Editing) {
                    IconButton(
                        onClick = {
                            if (state !is DispState.Editing) {
                                editingFrom = state
                                state = DispState.Editing
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("lyrics_edit_btn"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_edit),
                            contentDescription = strings.lyricsEditBtn,
                            tint = onBg,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
                IconButton(
                    onClick = { settingsOpen = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("lyrics_settings_btn"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = strings.toolsDesc,
                        tint = onBg,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }

        val lyricsContentBlock: @Composable (Modifier) -> Unit = { contentMod ->
            Box(contentMod.fillMaxWidth()) {
                when (val s = state) {
                    DispState.Editing -> EditForm(
                        editTitle = editTitle,
                        editArtist = editArtist,
                        filename = filename,
                        folder = folder,
                        onTitleChange = { editTitle = it },
                        onArtistChange = { editArtist = it },
                        onSearch = { trigger += 1 },
                        onPaste = { state = DispState.PasteSheet },
                    )
                    DispState.Loading -> LoadingBody(strings.lyricsSearching)
                    is DispState.Results -> ResultsListBody(
                        results = s.results,
                        onSelect = { sel -> state = DispState.Preview(sel, s.results) },
                        onBack = { state = DispState.Editing },
                    )
                    is DispState.Preview -> PreviewBody(
                        result = s.result,
                        onConfirm = {
                            val id = trackId
                            if (id != null) {
                                scope.launch {
                                    LyricsCache.writeLyrics(
                                        context, id,
                                        s.result.syncedLyrics, s.result.plainLyrics,
                                    )
                                    LyricsCache.clearTranslation(context, id)
                                    LyricsProbeCache.clear(id)
                                    state = when {
                                        !s.result.syncedLyrics.isNullOrBlank() -> {
                                            val lines = LrcParser.parse(s.result.syncedLyrics)
                                            when {
                                                lines.isNotEmpty() -> DispState.Synced(lines)
                                                !s.result.plainLyrics.isNullOrBlank() ->
                                                    DispState.Plain(s.result.plainLyrics)
                                                else -> DispState.NotFound
                                            }
                                        }
                                        !s.result.plainLyrics.isNullOrBlank() ->
                                            DispState.Plain(s.result.plainLyrics)
                                        else -> DispState.NotFound
                                    }
                                }
                            }
                        },
                        onBack = { state = DispState.Results(s.all) },
                    )
                    is DispState.Synced -> SyncedBody(
                        lines = s.lines,
                        translations = translations,
                        positionMs = positionMs,
                        prefs = prefs,
                        isLandscape = isLandscape,
                        chromeVisible = chromeVisible,
                        landscapeSideReserve = landscapeLeftReserve,
                        onRevealChrome = {
                            chromeVisible = true
                            chromeInteractionTick++
                        },
                        onToggleChrome = {
                            chromeVisible = !chromeVisible
                            chromeInteractionTick++
                        },
                        onSeek = { ms ->
                            controller?.seekTo(ms)
                            chromeInteractionTick++
                        },
                    )
                    is DispState.Plain -> PlainBody(
                        text = s.text,
                        translations = translations,
                        prefs = prefs,
                        isLandscape = isLandscape,
                        chromeVisible = chromeVisible,
                        landscapeSideReserve = landscapeLeftReserve,
                        onToggleChrome = {
                            chromeVisible = !chromeVisible
                            chromeInteractionTick++
                        },
                    )
                    DispState.NotFound -> NotFoundBody(
                        onEdit = { state = DispState.Editing },
                        onPaste = { state = DispState.PasteSheet },
                        onGoogle = {
                            val q = URLEncoder.encode("$editTitle $editArtist lyrics", "UTF-8")
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.google.com/search?q=$q"),
                                )
                            )
                        },
                    )
                    DispState.PasteSheet -> PasteSheetBody(
                        onCancel = { state = DispState.NotFound },
                        onSave = { text ->
                            val id = trackId
                            if (id != null && text.isNotBlank()) {
                                scope.launch {
                                    LyricsCache.writeLyrics(context, id, null, text)
                                    LyricsCache.clearTranslation(context, id)
                                    LyricsProbeCache.clear(id)
                                    state = DispState.Plain(text)
                                }
                            } else {
                                state = DispState.NotFound
                            }
                        },
                    )
                    is DispState.Error -> ErrorBody(
                        msg = s.msg,
                        onRetry = { trigger += 1 },
                        onEdit = { state = DispState.Editing },
                    )
                }

                if (prefs.showTranslation && isLyricsView) {
                    val pillTopOffset by animateDpAsState(
                        targetValue = if (chromeVisible) 66.dp else 10.dp,
                        label = "translationPillTop",
                    )
                    if (translating) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = pillTopOffset)
                                .testTag("lyrics_translating_pill"),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    strings.lyricsTranslating,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else if (translationFailed) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = pillTopOffset)
                                .clickable { translationTrigger += 1 }
                                .testTag("lyrics_translate_retry"),
                        ) {
                            Text(
                                "${strings.lyricsTranslateFailed} · ${strings.lyricsRetryBtn}",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }

        if (isLyricsView) {
            Box(Modifier.fillMaxSize()) {
                lyricsContentBlock(Modifier.fillMaxSize().displayCutoutPadding())

                if (isLandscape) {
                    val origDir = LocalLayoutDirection.current
                    AnimatedVisibility(
                        visible = chromeVisible,
                        enter = fadeIn() + slideInVertically { -it },
                        exit = fadeOut() + slideOutVertically { -it },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .displayCutoutPadding()
                            .padding(start = landscapeLeftReserve, end = 68.dp, top = 4.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            ),
                            tonalElevation = 2.dp,
                        ) {
                            topBarBlock(Modifier.padding(horizontal = 2.dp))
                        }
                    }

                    if (controller != null) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Box(Modifier.fillMaxSize()) {
                                AnimatedVisibility(
                                    visible = chromeVisible,
                                    enter = fadeIn() + slideInHorizontally { -it },
                                    exit = fadeOut() + slideOutHorizontally { -it },
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .displayCutoutPadding()
                                        .padding(start = 8.dp, top = 6.dp, bottom = 6.dp)
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                    chromeInteractionTick++
                                                }
                                            }
                                        },
                                ) {
                                    CompositionLocalProvider(LocalLayoutDirection provides origDir) {
                                        LyricsLeftQuickRail(
                                            controller = controller,
                                            repository = repository,
                                            snap = snap,
                                            allTracks = allTracks ?: emptyList(),
                                            currentTrack = currentTrack,
                                            bookmarks = bookmarks,
                                            twoColumn = useTwoColLeftRail,
                                            onShareRequest = onShareRequest,
                                            onOpenBookmarks = {
                                                chromeInteractionTick++
                                                bookmarkDialogOpen = true
                                            },
                                            onMenuExpandedChange = { controlsMenuOpen = it },
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = chromeVisible,
                                    enter = fadeIn() + slideInHorizontally { it },
                                    exit = fadeOut() + slideOutHorizontally { it },
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .displayCutoutPadding()
                                        .padding(end = 8.dp, top = 6.dp, bottom = 6.dp)
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                    chromeInteractionTick++
                                                }
                                            }
                                        },
                                ) {
                                    LyricsRightTransportRail(
                                        controller = controller,
                                        durationMs = durationMs,
                                        playing = playing,
                                    )
                                }

                                AnimatedVisibility(
                                    visible = chromeVisible,
                                    enter = fadeIn() + slideInVertically { it },
                                    exit = fadeOut() + slideOutVertically { it },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                        .displayCutoutPadding()
                                        .padding(start = landscapeLeftReserve, end = 68.dp, bottom = 4.dp)
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    awaitPointerEvent(PointerEventPass.Initial)
                                                    chromeInteractionTick++
                                                }
                                            }
                                        },
                                ) {
                                    LyricsSlimSeekPill(
                                        controller = controller,
                                        snap = snap,
                                        bookmarks = bookmarks,
                                        positionMs = positionMs,
                                        durationMs = durationMs,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    AnimatedVisibility(
                        visible = chromeVisible,
                        enter = fadeIn() + slideInVertically { -it },
                        exit = fadeOut() + slideOutVertically { -it },
                        modifier = Modifier.align(Alignment.TopCenter),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            bg.copy(alpha = 0.94f),
                                            bg.copy(alpha = 0.80f),
                                            Color.Transparent,
                                        )
                                    )
                                )
                                .statusBarsPadding()
                                .displayCutoutPadding()
                        ) {
                            topBarBlock(Modifier)
                        }
                    }

                    if (controller != null) {
                        AnimatedVisibility(
                            visible = chromeVisible,
                            enter = fadeIn() + slideInVertically { it },
                            exit = fadeOut() + slideOutVertically { it },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .displayCutoutPadding()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent(PointerEventPass.Initial)
                                                chromeInteractionTick++
                                            }
                                        }
                                    },
                            ) {
                                LyricsControlsBar(
                                    controller = controller,
                                    repository = repository,
                                    snap = snap,
                                    allTracks = allTracks ?: emptyList(),
                                    currentTrack = currentTrack,
                                    bookmarks = bookmarks,
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    playing = playing,
                                    compact = false,
                                    onAddToPlaylist = onAddToPlaylist,
                                    onShareRequest = onShareRequest,
                                    onOpenBookmarks = {
                                        chromeInteractionTick++
                                        bookmarkDialogOpen = true
                                    },
                                    onMenuExpandedChange = { controlsMenuOpen = it },
                                )
                            }
                        }
                    }
                }
            }
        } else if (isLandscape) {
            Column(
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .displayCutoutPadding()
                    .imePadding(),
            ) {
                topBarBlock(Modifier)
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    lyricsContentBlock(
                        Modifier
                            .weight(1.38f)
                            .fillMaxHeight()
                    )
                    if (controller != null) {
                        LyricsLandscapeSideControls(
                            controller = controller,
                            repository = repository,
                            snap = snap,
                            allTracks = allTracks ?: emptyList(),
                            currentTrack = currentTrack,
                            bookmarks = bookmarks,
                            positionMs = positionMs,
                            durationMs = durationMs,
                            playing = playing,
                            onShareRequest = onShareRequest,
                            onOpenBookmarks = { bookmarkDialogOpen = true },
                            onMenuExpandedChange = { controlsMenuOpen = it },
                            modifier = Modifier
                                .weight(0.82f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                topBarBlock(Modifier)
                lyricsContentBlock(Modifier.weight(1f))
                if (controller != null) {
                    LyricsControlsBar(
                        controller = controller,
                        repository = repository,
                        snap = snap,
                        allTracks = allTracks ?: emptyList(),
                        currentTrack = currentTrack,
                        bookmarks = bookmarks,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        playing = playing,
                        compact = false,
                        onAddToPlaylist = onAddToPlaylist,
                        onShareRequest = onShareRequest,
                        onOpenBookmarks = { bookmarkDialogOpen = true },
                        onMenuExpandedChange = { controlsMenuOpen = it },
                    )
                }
            }
        }
    }

    if (settingsOpen) {
        DisplaySettingsSheet(
            prefs = prefs,
            onChange = { p ->
                prefs = p
                scope.launch { LyricsDisplayPrefs.save(context, p) }
            },
            onDismiss = { settingsOpen = false },
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun parseFilename(filename: String): Pair<String, String>? {
    if (filename.isBlank()) return null
    val base = filename.substringBeforeLast('.').replace('_', ' ').trim()
    if (base.isBlank()) return null
    val stripped = Regex("^\\s*\\d{1,4}\\s*[.\\-)]\\s*").replace(base, "").trim()
    val seps = listOf(" - ", " – ", " — ", " | ")
    for (sep in seps) {
        val idx = stripped.indexOf(sep)
        if (idx > 0 && idx < stripped.length - sep.length) {
            val a = stripped.substring(0, idx).trim()
            val t = stripped.substring(idx + sep.length).trim()
            if (a.isNotBlank() && t.isNotBlank()) return a to t
        }
    }
    return null
}
