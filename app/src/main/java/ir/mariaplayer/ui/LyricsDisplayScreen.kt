package ir.mariaplayer.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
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
import ir.mariaplayer.playback.PlaybackRepository
import ir.mariaplayer.playback.PlaybackSnapshot
import ir.mariaplayer.playback.SeekBarWithMarkers
import ir.mariaplayer.playback.SeekStepButton
import ir.mariaplayer.playback.formatClockTime
import ir.mariaplayer.translate.OnlineTranslator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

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
            // Fullscreen lyrics mode: single large lyrics viewport edge-to-edge while controls
            // float at the edges (left/right vertical side rails in landscape; top/bottom in portrait)
            // and auto-hide cleanly for uninterrupted reading.
            Box(Modifier.fillMaxSize()) {
                lyricsContentBlock(Modifier.fillMaxSize().displayCutoutPadding())

                if (isLandscape) {
                    val origDir = LocalLayoutDirection.current
                    androidx.compose.animation.AnimatedVisibility(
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
                                androidx.compose.animation.AnimatedVisibility(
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

                                androidx.compose.animation.AnimatedVisibility(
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

                                androidx.compose.animation.AnimatedVisibility(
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
                    androidx.compose.animation.AnimatedVisibility(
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
                        androidx.compose.animation.AnimatedVisibility(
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

private fun sourceLabel(src: String): String = when (src) {
    "lrclib" -> "LRCLIB"
    "lrclib-search" -> "LRCLIB search"
    "netease" -> "NetEase"
    "lyrist" -> "Lyrist"
    "textyl" -> "Textyl"
    "genius" -> "Genius"
    "lyrics.ovh" -> "lyrics.ovh"
    else -> src
}

private fun stripLrc(s: String): String =
    s.replace(Regex("\\[\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?]"), "")
        .replace(Regex("\\n+"), "\n")
        .trim()

@Composable
private fun LoadingBody(label: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
            Text(
                label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun EditForm(
    editTitle: String,
    editArtist: String,
    filename: String,
    folder: String,
    onTitleChange: (String) -> Unit,
    onArtistChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPaste: () -> Unit,
) {
    val s = LocalStrings.current
    val keyboardController = LocalSoftwareKeyboardController.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compactHeight = maxHeight < 420.dp
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = if (compactHeight) 16.dp else 24.dp,
                    vertical = if (compactHeight) 8.dp else 20.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!compactHeight) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.size(56.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lyrics),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    s.lyricsScreenTitle,
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                s.lyricsEditHint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(if (compactHeight) 10.dp else 20.dp))
            OutlinedTextField(
                value = editTitle,
                onValueChange = onTitleChange,
                label = { Text(s.lyricsTitleLabel) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().testTag("lyrics_title_input"),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = editArtist,
                onValueChange = onArtistChange,
                label = { Text(s.lyricsArtistLabel) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        keyboardController?.hide()
                        if (editTitle.isNotBlank()) onSearch()
                    }
                ),
                modifier = Modifier.fillMaxWidth().testTag("lyrics_artist_input"),
            )
            if (filename.isNotBlank() || folder.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                if (filename.isNotBlank()) {
                    FieldBlock(s.lyricsFileLabel, filename)
                    if (folder.isNotBlank()) Spacer(Modifier.height(6.dp))
                }
                if (folder.isNotBlank()) FieldBlock(s.lyricsFolderLabel, folder)
            }
            Spacer(Modifier.height(if (compactHeight) 14.dp else 24.dp))
            if (compactHeight) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            keyboardController?.hide()
                            onPaste()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("lyrics_paste_open"),
                    ) {
                        Text(
                            s.lyricsPasteShort,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            keyboardController?.hide()
                            onSearch()
                        },
                        enabled = editTitle.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                            .testTag("lyrics_search_submit"),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            s.lyricsSearchBtn,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Button(
                    onClick = {
                        keyboardController?.hide()
                        onSearch()
                    },
                    enabled = editTitle.isNotBlank(),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("lyrics_search_submit"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        s.lyricsSearchBtn,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        keyboardController?.hide()
                        onPaste()
                    },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("lyrics_paste_open"),
                ) {
                    Text(
                        s.lyricsPasteBtn,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun FieldBlock(label: String, value: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ResultsListBody(
    results: List<LyricsResult>,
    onSelect: (LyricsResult) -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalStrings.current
    val bySource = results.groupingBy { it.source }.eachCount()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = s.lyricsBackBtn,
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    s.lyricsResultsCount(results.size),
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    bySource.entries.joinToString(" · ") {
                        "${sourceLabel(it.key)} ${it.value}"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            itemsIndexed(results) { _, r ->
                ResultCard(r, onClick = { onSelect(r) })
                Spacer(Modifier.height(8.dp))
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ResultCard(r: LyricsResult, onClick: () -> Unit) {
    val s = LocalStrings.current
    val isSynced = !r.syncedLyrics.isNullOrBlank()
    val preview = (r.plainLyrics ?: stripLrc(r.syncedLyrics ?: ""))
        .replace("\n", " ")
        .trim()
        .take(120)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        sourceLabel(r.source),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSynced) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        if (isSynced) "♪ ${s.lyricsSyncedBadge}" else s.lyricsPlainBadge,
                        color = if (isSynced) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (r.durationSec != null) {
                    Text(
                        formatMs(r.durationSec * 1000L),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                r.title.ifBlank { "—" },
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                softWrap = true,
            )
            if (r.artist.isNotBlank()) {
                Text(
                    r.artist,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    softWrap = true,
                )
            }
            if (preview.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    preview + if (preview.length >= 120) "…" else "",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PreviewBody(
    result: LyricsResult,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalStrings.current
    val isSynced = !result.syncedLyrics.isNullOrBlank()
    val fullText = (result.syncedLyrics ?: result.plainLyrics ?: "")
        .replace(Regex("\\[\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?]"), "")
        .trim()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = s.lyricsBackBtn,
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    result.title.ifBlank { "—" },
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    softWrap = true,
                )
                Text(
                    "${sourceLabel(result.source)} · " +
                        (if (isSynced) s.lyricsSyncedBadge else s.lyricsPlainBadge) +
                        (if (result.artist.isNotBlank()) " · ${result.artist}" else ""),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    softWrap = true,
                )
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                fullText,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 16.sp,
                lineHeight = 25.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
        }

        Surface(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onBack,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(s.lyricsBackBtn)
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("lyrics_use_this"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        s.lyricsUseThisBtn,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedBody(
    lines: List<LrcLine>,
    translations: List<String>?,
    positionMs: Long,
    prefs: DisplayPrefs,
    isLandscape: Boolean,
    chromeVisible: Boolean,
    landscapeSideReserve: Dp,
    onRevealChrome: () -> Unit,
    onToggleChrome: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val rawActive = LrcParser.activeIndex(lines, positionMs)
    val active = if (rawActive < 0) 0 else rawActive
    val animatedSidePad by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> landscapeSideReserve
            isLandscape -> 18.dp
            else -> 0.dp
        },
        label = "syncedSidePad",
    )
    val animatedVerticalPad by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> 56.dp
            else -> 0.dp
        },
        label = "syncedVertPad",
    )
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleChrome,
            ),
    ) {
        val vp = (if (isLandscape) maxHeight * 0.34f else maxHeight * 0.44f) + animatedVerticalPad * 0.35f
        LaunchedEffect(active, maxHeight) {
            runCatching { listState.animateScrollToItem(active) }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = animatedSidePad,
                end = if (isLandscape && chromeVisible) 66.dp else animatedSidePad,
                top = vp,
                bottom = vp,
            ),
        ) {
            itemsIndexed(lines) { idx, line ->
                val dist = abs(idx - active)
                SyncedLine(
                    text = line.text,
                    translation = if (prefs.showTranslation) translations?.getOrNull(idx) else null,
                    isActive = idx == active,
                    distance = dist,
                    prefs = prefs,
                    onClick = {
                        if (chromeVisible) {
                            onSeek(line.timeMs)
                        } else {
                            onRevealChrome()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SyncedLine(
    text: String,
    translation: String?,
    isActive: Boolean,
    distance: Int,
    prefs: DisplayPrefs,
    onClick: () -> Unit,
) {
    val alpha = when {
        isActive -> 1f
        distance == 1 -> 0.65f
        distance == 2 -> 0.40f
        else -> 0.22f
    }
    val fontSize = if (isActive) prefs.activeFontSize else prefs.fontSize
    val isLightBg = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val activeColor = if (prefs.colorActive == 0xFFFFFDF8L) {
        if (isLightBg) MaterialTheme.colorScheme.primary else Color(0xFFFFFDF8L)
    } else {
        Color(prefs.colorActive)
    }
    val targetLineColor = if (isActive) activeColor else MaterialTheme.colorScheme.onBackground.copy(alpha = alpha)
    val lineColor by animateColorAsState(targetValue = targetLineColor, label = "lyricsLineColor")
    val lineScale by animateFloatAsState(targetValue = if (isActive) 1.03f else 1f, label = "lyricsLineScale")

    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .graphicsLayer {
                scaleX = lineScale
                scaleY = lineScale
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text.ifBlank { "♪" },
            color = lineColor,
            fontSize = fontSize.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            lineHeight = (fontSize * 1.25f).sp,
        )
        if (isActive && !translation.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                translation,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = (fontSize * 0.62f).sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center,
                lineHeight = (fontSize * 0.85f).sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun PlainBody(
    text: String,
    translations: List<String>?,
    prefs: DisplayPrefs,
    isLandscape: Boolean,
    chromeVisible: Boolean,
    landscapeSideReserve: Dp,
    onToggleChrome: () -> Unit,
) {
    val lines = remember(text) { text.lines() }
    val showTr = prefs.showTranslation && translations != null && translations.size == lines.size
    val sideStart by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> landscapeSideReserve + 8.dp
            isLandscape -> 24.dp
            else -> 24.dp
        },
        label = "plainSideStart",
    )
    val sideEnd by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> 72.dp
            else -> 24.dp
        },
        label = "plainSideEnd",
    )
    val topBotPad by animateDpAsState(
        targetValue = when {
            isLandscape && chromeVisible -> 56.dp
            isLandscape -> 20.dp
            else -> 64.dp
        },
        label = "plainVertPad",
    )
    Column(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleChrome,
            )
            .verticalScroll(rememberScrollState())
            .padding(
                start = sideStart,
                end = sideEnd,
                top = topBotPad,
                bottom = topBotPad,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!showTr) {
            Text(
                text,
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 18.sp,
                lineHeight = 28.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            lines.forEachIndexed { idx, line ->
                if (line.isBlank()) {
                    Spacer(Modifier.height(12.dp))
                } else {
                    Text(
                        line,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        lineHeight = 26.sp,
                        textAlign = TextAlign.Center,
                    )
                    val tr = translations?.getOrNull(idx)
                    if (!tr.isNullOrBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tr,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
        Spacer(Modifier.height(48.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotFoundBody(
    onEdit: () -> Unit,
    onPaste: () -> Unit,
    onGoogle: () -> Unit,
) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lyrics),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                s.lyricsNotFoundTitle,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                s.lyricsNotFoundHint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onEdit, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsEditBtn)
                }
                FilledTonalButton(onClick = onPaste, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsPasteShort)
                }
                OutlinedButton(onClick = onGoogle, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsGoogleBtn)
                }
            }
        }
    }
}

@Composable
private fun PasteSheetBody(onCancel: () -> Unit, onSave: (String) -> Unit) {
    val s = LocalStrings.current
    var text by remember { mutableStateOf("") }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            s.lyricsPasteTitle,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            s.lyricsPasteNote,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(s.lyricsTextLabel) },
            minLines = 8,
            maxLines = 20,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(s.cancelLabel)
            }
            Button(
                onClick = { onSave(text) },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Text(s.lyricsSaveBtn, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ErrorBody(msg: String, onRetry: () -> Unit, onEdit: () -> Unit) {
    val s = LocalStrings.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "${s.lyricsErrorPrefix}$msg",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onRetry, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsRetryBtn)
                }
                OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(16.dp)) {
                    Text(s.lyricsEditBtn)
                }
            }
        }
    }
}

@Composable
private fun LyricsControlsBar(
    controller: MediaController,
    repository: PlaybackRepository?,
    snap: PlaybackSnapshot?,
    allTracks: List<Track>,
    currentTrack: Track?,
    bookmarks: List<TrackBookmark>,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    compact: Boolean = false,
    onAddToPlaylist: ((Track) -> Unit)?,
    onShareRequest: ((Track) -> Unit)?,
    onOpenBookmarks: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit = {},
) {
    val s = LocalStrings.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(speedMenuOpen, sleepMenuOpen) {
        onMenuExpandedChange(speedMenuOpen || sleepMenuOpen)
    }

    val shuffleOn = snap?.shuffleEnabled ?: controller.shuffleModeEnabled
    val repeatMode = snap?.repeatMode ?: controller.repeatMode
    val speed = snap?.playbackSpeed ?: controller.playbackParameters.speed
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs
    val sleepRemainingMs = snap?.sleepRemainingMs
    val sleepEndOfTrack = snap?.sleepEndOfTrack ?: false

    val quickActionsRow: @Composable (Modifier) -> Unit = { rowMod ->
        Row(
            rowMod,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LyricsQuickAction(
                iconRes = R.drawable.ic_share,
                contentDescription = s.shareDesc,
                badge = null,
                active = false,
                enabled = currentTrack != null && onShareRequest != null,
                onClick = { if (currentTrack != null) onShareRequest?.invoke(currentTrack) },
                modifier = Modifier.weight(1f).testTag("lyrics_share_btn"),
            )
            LyricsQuickAction(
                iconRes = R.drawable.ic_shuffle,
                contentDescription = s.shuffleDesc,
                badge = null,
                active = shuffleOn,
                onClick = { repository?.toggleShuffle(allTracks) },
                modifier = Modifier.weight(1f).testTag("lyrics_shuffle_btn"),
            )
            LyricsQuickAction(
                iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) {
                    R.drawable.ic_repeat_one
                } else {
                    R.drawable.ic_repeat
                },
                contentDescription = "Repeat mode",
                badge = null,
                active = repeatMode != Player.REPEAT_MODE_OFF,
                onClick = { repository?.cycleRepeatMode() },
                modifier = Modifier.weight(1f).testTag("lyrics_repeat_btn"),
            )

            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val speedActive = abs(speed - 1.0f) > 0.02f
                LyricsQuickAction(
                    iconRes = R.drawable.ic_speed,
                    contentDescription = s.speedLabel(String.format(Locale.US, "%.2gx", speed)),
                    badge = if (speedActive) String.format(Locale.US, "%.2gx", speed) else null,
                    active = speedActive,
                    onClick = { speedMenuOpen = true },
                    modifier = Modifier.fillMaxWidth().testTag("lyrics_speed_btn"),
                )
                DropdownMenu(
                    expanded = speedMenuOpen,
                    onDismissRequest = { speedMenuOpen = false },
                ) {
                    listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                        DropdownMenuItem(
                            text = { Text(String.format(Locale.US, "%.2gx", sp)) },
                            onClick = {
                                repository?.setPlaybackSpeed(sp)
                                speedMenuOpen = false
                            },
                        )
                    }
                }
            }

            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val sleepActive = sleepRemainingMs != null || sleepEndOfTrack
                val sleepBadge = when {
                    sleepEndOfTrack -> "1♪"
                    sleepRemainingMs != null -> {
                        val mins = ((sleepRemainingMs + 59_000L) / 60_000L).coerceAtLeast(1)
                        s.sleepMinutesShort(mins.toInt())
                    }
                    else -> null
                }
                LyricsQuickAction(
                    iconRes = R.drawable.ic_sleep_timer,
                    contentDescription = s.sleepTimerButton,
                    badge = sleepBadge,
                    active = sleepActive,
                    onClick = { sleepMenuOpen = true },
                    modifier = Modifier.fillMaxWidth().testTag("lyrics_sleep_btn"),
                )
                DropdownMenu(
                    expanded = sleepMenuOpen,
                    onDismissRequest = { sleepMenuOpen = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(s.sleepOff) },
                        onClick = { repository?.setSleepTimerMinutes(null); sleepMenuOpen = false },
                    )
                    DropdownMenuItem(
                        text = { Text(s.sleepEndOfTrack) },
                        onClick = { repository?.setSleepEndOfTrack(true); sleepMenuOpen = false },
                    )
                    listOf(10, 20, 30, 45, 60).forEach { min ->
                        DropdownMenuItem(
                            text = { Text(s.sleepMinutes(min)) },
                            onClick = { repository?.setSleepTimerMinutes(min); sleepMenuOpen = false },
                        )
                    }
                }
            }

            LyricsQuickAction(
                iconRes = R.drawable.ic_ab_loop,
                contentDescription = s.abLoopButton,
                badge = when {
                    abEndMs != null -> "A↔B"
                    abStartMs != null -> "A"
                    else -> null
                },
                active = abStartMs != null,
                onClick = { repository?.toggleAbLoopPoint() },
                modifier = Modifier.weight(1f).testTag("lyrics_ab_btn"),
            )

            LyricsQuickAction(
                iconRes = R.drawable.ic_bookmark,
                contentDescription = s.bookmarksButton,
                badge = if (bookmarks.isNotEmpty()) "${bookmarks.size}" else null,
                active = bookmarks.isNotEmpty(),
                enabled = currentTrack != null,
                onClick = onOpenBookmarks,
                modifier = Modifier.weight(1f).testTag("lyrics_bookmarks_btn"),
            )
        }
    }

    val transportRow: @Composable (Modifier) -> Unit = { rowMod ->
        Row(
            rowMod,
            horizontalArrangement = if (compact) Arrangement.spacedBy(4.dp) else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { runCatching { controller.seekToPreviousMediaItem() } },
                enabled = controller.hasPreviousMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_prev"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_previous),
                    "Previous",
                    tint = onSurface.copy(alpha = if (controller.hasPreviousMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                )
            }

            SeekStepButton(
                seconds = -15,
                sizeDp = if (compact) 46.dp else 50.dp,
                onClick = {
                    runCatching {
                        val newPos = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Rewind 15s",
                modifier = Modifier.testTag("lyrics_rew15"),
            )

            Box(
                Modifier
                    .size(if (compact) 48.dp else 58.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { if (playing) controller.pause() else controller.play() }
                    .testTag("lyrics_play_pause"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                    if (playing) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(if (compact) 28.dp else 34.dp),
                )
            }

            SeekStepButton(
                seconds = 30,
                sizeDp = if (compact) 46.dp else 50.dp,
                onClick = {
                    runCatching {
                        val raw = controller.currentPosition + 30_000L
                        val newPos = if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Forward 30s",
                modifier = Modifier.testTag("lyrics_fwd30"),
            )

            IconButton(
                onClick = { runCatching { controller.seekToNextMediaItem() } },
                enabled = controller.hasNextMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_next"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_next),
                    "Next",
                    tint = onSurface.copy(alpha = if (controller.hasNextMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(if (compact) 26.dp else 30.dp),
                )
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = 12.dp,
                vertical = if (compact) 6.dp else 10.dp,
            ),
        shape = RoundedCornerShape(if (compact) 22.dp else 26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 2.dp,
    ) {
        if (compact) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                val wideLandscape = maxWidth >= 600.dp
                Column(Modifier.fillMaxWidth()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                formatClockTime(positionMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                            Box(Modifier.weight(1f)) {
                                SeekBarWithMarkers(
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    abStartMs = abStartMs,
                                    abEndMs = abEndMs,
                                    bookmarks = bookmarks,
                                    onSeek = { controller.seekTo(it) },
                                )
                            }
                            if (abStartMs != null) {
                                val abLabel = if (abEndMs != null) {
                                    "A↔B"
                                } else {
                                    "A:${formatClockTime(abStartMs)}"
                                }
                                Text(
                                    abLabel,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                formatClockTime(durationMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (wideLandscape) {
                            Spacer(Modifier.height(2.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                transportRow(Modifier)
                                Box(
                                    Modifier
                                        .width(1.dp)
                                        .height(28.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                                )
                                quickActionsRow(Modifier.weight(1f))
                            }
                        } else {
                            quickActionsRow(Modifier.fillMaxWidth())
                            Spacer(Modifier.height(2.dp))
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                transportRow(Modifier)
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                // Quick-action strip: all player tools visible without horizontal scroll
                quickActionsRow(Modifier.fillMaxWidth())

                Spacer(Modifier.height(4.dp))

                SeekBarWithMarkers(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    abStartMs = abStartMs,
                    abEndMs = abEndMs,
                    bookmarks = bookmarks,
                    onSeek = { controller.seekTo(it) },
                )

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            formatClockTime(positionMs),
                            color = muted,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        )
                        if (abStartMs != null) {
                            val abLabel = if (abEndMs != null) {
                                "A-B: ${formatClockTime(abStartMs)} ↔ ${formatClockTime(abEndMs)}"
                            } else {
                                s.abSetA(formatClockTime(abStartMs))
                            }
                            Text(
                                abLabel,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            formatClockTime(durationMs),
                            color = muted,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    transportRow(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun LyricsQuickAction(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    badge: String?,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                else Color.Transparent
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        if (!badge.isNullOrBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(
                text = badge,
                color = tint,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

@Composable
private fun LyricsLeftQuickRail(
    controller: MediaController,
    repository: PlaybackRepository?,
    snap: PlaybackSnapshot?,
    allTracks: List<Track>,
    currentTrack: Track?,
    bookmarks: List<TrackBookmark>,
    twoColumn: Boolean = false,
    onShareRequest: ((Track) -> Unit)?,
    onOpenBookmarks: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
) {
    val s = LocalStrings.current
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(speedMenuOpen, sleepMenuOpen) {
        onMenuExpandedChange(speedMenuOpen || sleepMenuOpen)
    }

    val shuffleOn = snap?.shuffleEnabled ?: controller.shuffleModeEnabled
    val repeatMode = snap?.repeatMode ?: controller.repeatMode
    val speed = snap?.playbackSpeed ?: controller.playbackParameters.speed
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs
    val sleepRemainingMs = snap?.sleepRemainingMs
    val sleepEndOfTrack = snap?.sleepEndOfTrack ?: false

    val shareBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_share,
            contentDescription = s.shareDesc,
            badge = null,
            active = false,
            enabled = currentTrack != null && onShareRequest != null,
            onClick = { if (currentTrack != null) onShareRequest?.invoke(currentTrack) },
            modifier = mod.testTag("lyrics_share_btn"),
        )
    }
    val shuffleBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_shuffle,
            contentDescription = s.shuffleDesc,
            badge = null,
            active = shuffleOn,
            onClick = { repository?.toggleShuffle(allTracks) },
            modifier = mod.testTag("lyrics_shuffle_btn"),
        )
    }
    val repeatBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) {
                R.drawable.ic_repeat_one
            } else {
                R.drawable.ic_repeat
            },
            contentDescription = "Repeat mode",
            badge = null,
            active = repeatMode != Player.REPEAT_MODE_OFF,
            onClick = { repository?.cycleRepeatMode() },
            modifier = mod.testTag("lyrics_repeat_btn"),
        )
    }
    val speedBtn: @Composable (Modifier) -> Unit = { mod ->
        Box(mod, contentAlignment = Alignment.Center) {
            val speedActive = abs(speed - 1.0f) > 0.02f
            LyricsQuickAction(
                iconRes = R.drawable.ic_speed,
                contentDescription = s.speedLabel(String.format(Locale.US, "%.2gx", speed)),
                badge = if (speedActive) String.format(Locale.US, "%.2gx", speed) else null,
                active = speedActive,
                onClick = { speedMenuOpen = true },
                modifier = Modifier.fillMaxWidth().testTag("lyrics_speed_btn"),
            )
            DropdownMenu(
                expanded = speedMenuOpen,
                onDismissRequest = { speedMenuOpen = false },
            ) {
                listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                    DropdownMenuItem(
                        text = { Text(String.format(Locale.US, "%.2gx", sp)) },
                        onClick = {
                            repository?.setPlaybackSpeed(sp)
                            speedMenuOpen = false
                        },
                    )
                }
            }
        }
    }
    val sleepBtn: @Composable (Modifier) -> Unit = { mod ->
        Box(mod, contentAlignment = Alignment.Center) {
            val sleepActive = sleepRemainingMs != null || sleepEndOfTrack
            val sleepBadge = when {
                sleepEndOfTrack -> "1♪"
                sleepRemainingMs != null -> {
                    val mins = ((sleepRemainingMs + 59_000L) / 60_000L).coerceAtLeast(1)
                    s.sleepMinutesShort(mins.toInt())
                }
                else -> null
            }
            LyricsQuickAction(
                iconRes = R.drawable.ic_sleep_timer,
                contentDescription = s.sleepTimerButton,
                badge = sleepBadge,
                active = sleepActive,
                onClick = { sleepMenuOpen = true },
                modifier = Modifier.fillMaxWidth().testTag("lyrics_sleep_btn"),
            )
            DropdownMenu(
                expanded = sleepMenuOpen,
                onDismissRequest = { sleepMenuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(s.sleepOff) },
                    onClick = { repository?.setSleepTimerMinutes(null); sleepMenuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text(s.sleepEndOfTrack) },
                    onClick = { repository?.setSleepEndOfTrack(true); sleepMenuOpen = false },
                )
                listOf(10, 20, 30, 45, 60).forEach { min ->
                    DropdownMenuItem(
                        text = { Text(s.sleepMinutes(min)) },
                        onClick = { repository?.setSleepTimerMinutes(min); sleepMenuOpen = false },
                    )
                }
            }
        }
    }
    val abBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_ab_loop,
            contentDescription = s.abLoopButton,
            badge = when {
                abEndMs != null -> "A↔B"
                abStartMs != null -> "A"
                else -> null
            },
            active = abStartMs != null,
            onClick = { repository?.toggleAbLoopPoint() },
            modifier = mod.testTag("lyrics_ab_btn"),
        )
    }
    val bookmarkBtn: @Composable (Modifier) -> Unit = { mod ->
        LyricsQuickAction(
            iconRes = R.drawable.ic_bookmark,
            contentDescription = s.bookmarksButton,
            badge = if (bookmarks.isNotEmpty()) "${bookmarks.size}" else null,
            active = bookmarks.isNotEmpty(),
            enabled = currentTrack != null,
            onClick = onOpenBookmarks,
            modifier = mod.testTag("lyrics_bookmarks_btn"),
        )
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 2.dp,
    ) {
        if (twoColumn) {
            Column(
                modifier = Modifier
                    .width(98.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(Modifier.fillMaxWidth()) {
                    shareBtn(Modifier.weight(1f))
                    shuffleBtn(Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    repeatBtn(Modifier.weight(1f))
                    speedBtn(Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    sleepBtn(Modifier.weight(1f))
                    abBtn(Modifier.weight(1f))
                }
                bookmarkBtn(Modifier.fillMaxWidth())
            }
        } else {
            Column(
                modifier = Modifier
                    .width(50.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 6.dp, horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                shareBtn(Modifier.fillMaxWidth())
                shuffleBtn(Modifier.fillMaxWidth())
                repeatBtn(Modifier.fillMaxWidth())
                speedBtn(Modifier.fillMaxWidth())
                sleepBtn(Modifier.fillMaxWidth())
                abBtn(Modifier.fillMaxWidth())
                bookmarkBtn(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun LyricsLandscapeSideControls(
    controller: MediaController,
    repository: PlaybackRepository?,
    snap: PlaybackSnapshot?,
    allTracks: List<Track>,
    currentTrack: Track?,
    bookmarks: List<TrackBookmark>,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    onShareRequest: ((Track) -> Unit)?,
    onOpenBookmarks: () -> Unit,
    onMenuExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(speedMenuOpen, sleepMenuOpen) {
        onMenuExpandedChange(speedMenuOpen || sleepMenuOpen)
    }

    val shuffleOn = snap?.shuffleEnabled ?: controller.shuffleModeEnabled
    val repeatMode = snap?.repeatMode ?: controller.repeatMode
    val speed = snap?.playbackSpeed ?: controller.playbackParameters.speed
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs
    val sleepRemainingMs = snap?.sleepRemainingMs
    val sleepEndOfTrack = snap?.sleepEndOfTrack ?: false

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            tonalElevation = 2.dp,
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        SeekBarWithMarkers(
                            positionMs = positionMs,
                            durationMs = durationMs,
                            abStartMs = abStartMs,
                            abEndMs = abEndMs,
                            bookmarks = bookmarks,
                            onSeek = { controller.seekTo(it) },
                        )
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                formatClockTime(positionMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                            if (abStartMs != null) {
                                Text(
                                    if (abEndMs != null) "A↔B" else "A:${formatClockTime(abStartMs)}",
                                    color = MaterialTheme.colorScheme.tertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                formatClockTime(durationMs),
                                color = muted,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(enabled = controller.hasPreviousMediaItem()) {
                                    runCatching { controller.seekToPreviousMediaItem() }
                                }
                                .testTag("lyrics_prev"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_previous),
                                "Previous",
                                tint = onSurface.copy(alpha = if (controller.hasPreviousMediaItem()) 1f else 0.3f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SeekStepButton(
                                seconds = -15,
                                sizeDp = 36.dp,
                                onClick = {
                                    runCatching {
                                        val newPos = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                                        controller.seekTo(newPos)
                                    }
                                },
                                contentDescription = "Rewind 15s",
                                modifier = Modifier.testTag("lyrics_rew15"),
                            )
                        }
                        Box(Modifier.weight(1.15f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable { if (playing) controller.pause() else controller.play() }
                                    .testTag("lyrics_play_pause"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                                    if (playing) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SeekStepButton(
                                seconds = 30,
                                sizeDp = 36.dp,
                                onClick = {
                                    runCatching {
                                        val raw = controller.currentPosition + 30_000L
                                        val newPos = if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
                                        controller.seekTo(newPos)
                                    }
                                },
                                contentDescription = "Forward 30s",
                                modifier = Modifier.testTag("lyrics_fwd30"),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable(enabled = controller.hasNextMediaItem()) {
                                    runCatching { controller.seekToNextMediaItem() }
                                }
                                .testTag("lyrics_next"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_next),
                                "Next",
                                tint = onSurface.copy(alpha = if (controller.hasNextMediaItem()) 1f else 0.3f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth()) {
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_share,
                            contentDescription = s.shareDesc,
                            badge = null,
                            active = false,
                            enabled = currentTrack != null && onShareRequest != null,
                            onClick = { if (currentTrack != null) onShareRequest?.invoke(currentTrack) },
                            modifier = Modifier.weight(1f).testTag("lyrics_share_btn"),
                        )
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_shuffle,
                            contentDescription = s.shuffleDesc,
                            badge = null,
                            active = shuffleOn,
                            onClick = { repository?.toggleShuffle(allTracks) },
                            modifier = Modifier.weight(1f).testTag("lyrics_shuffle_btn"),
                        )
                        LyricsQuickAction(
                            iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) {
                                R.drawable.ic_repeat_one
                            } else {
                                R.drawable.ic_repeat
                            },
                            contentDescription = "Repeat mode",
                            badge = null,
                            active = repeatMode != Player.REPEAT_MODE_OFF,
                            onClick = { repository?.cycleRepeatMode() },
                            modifier = Modifier.weight(1f).testTag("lyrics_repeat_btn"),
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            val speedActive = abs(speed - 1.0f) > 0.02f
                            LyricsQuickAction(
                                iconRes = R.drawable.ic_speed,
                                contentDescription = s.speedLabel(String.format(Locale.US, "%.2gx", speed)),
                                badge = if (speedActive) String.format(Locale.US, "%.2gx", speed) else null,
                                active = speedActive,
                                onClick = { speedMenuOpen = true },
                                modifier = Modifier.fillMaxWidth().testTag("lyrics_speed_btn"),
                            )
                            DropdownMenu(
                                expanded = speedMenuOpen,
                                onDismissRequest = { speedMenuOpen = false },
                            ) {
                                listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                                    DropdownMenuItem(
                                        text = { Text(String.format(Locale.US, "%.2gx", sp)) },
                                        onClick = {
                                            repository?.setPlaybackSpeed(sp)
                                            speedMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            val sleepActive = sleepRemainingMs != null || sleepEndOfTrack
                            val sleepBadge = when {
                                sleepEndOfTrack -> "1♪"
                                sleepRemainingMs != null -> {
                                    val mins = ((sleepRemainingMs + 59_000L) / 60_000L).coerceAtLeast(1)
                                    s.sleepMinutesShort(mins.toInt())
                                }
                                else -> null
                            }
                            LyricsQuickAction(
                                iconRes = R.drawable.ic_sleep_timer,
                                contentDescription = s.sleepTimerButton,
                                badge = sleepBadge,
                                active = sleepActive,
                                onClick = { sleepMenuOpen = true },
                                modifier = Modifier.fillMaxWidth().testTag("lyrics_sleep_btn"),
                            )
                            DropdownMenu(
                                expanded = sleepMenuOpen,
                                onDismissRequest = { sleepMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(s.sleepOff) },
                                    onClick = { repository?.setSleepTimerMinutes(null); sleepMenuOpen = false },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.sleepEndOfTrack) },
                                    onClick = { repository?.setSleepEndOfTrack(true); sleepMenuOpen = false },
                                )
                                listOf(10, 20, 30, 45, 60).forEach { min ->
                                    DropdownMenuItem(
                                        text = { Text(s.sleepMinutes(min)) },
                                        onClick = { repository?.setSleepTimerMinutes(min); sleepMenuOpen = false },
                                    )
                                }
                            }
                        }
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_ab_loop,
                            contentDescription = s.abLoopButton,
                            badge = when {
                                abEndMs != null -> "A↔B"
                                abStartMs != null -> "A"
                                else -> null
                            },
                            active = abStartMs != null,
                            onClick = { repository?.toggleAbLoopPoint() },
                            modifier = Modifier.weight(1f).testTag("lyrics_ab_btn"),
                        )
                        LyricsQuickAction(
                            iconRes = R.drawable.ic_bookmark,
                            contentDescription = s.bookmarksButton,
                            badge = if (bookmarks.isNotEmpty()) "${bookmarks.size}" else null,
                            active = bookmarks.isNotEmpty(),
                            enabled = currentTrack != null,
                            onClick = onOpenBookmarks,
                            modifier = Modifier.weight(1f).testTag("lyrics_bookmarks_btn"),
                        )
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsRightTransportRail(
    controller: MediaController,
    durationMs: Long,
    playing: Boolean,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .width(54.dp)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp, horizontal = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = { runCatching { controller.seekToNextMediaItem() } },
                enabled = controller.hasNextMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_next"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_next),
                    "Next",
                    tint = onSurface.copy(alpha = if (controller.hasNextMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(26.dp),
                )
            }
            SeekStepButton(
                seconds = 30,
                sizeDp = 42.dp,
                onClick = {
                    runCatching {
                        val raw = controller.currentPosition + 30_000L
                        val newPos = if (durationMs > 0) raw.coerceAtMost(durationMs) else raw
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Forward 30s",
                modifier = Modifier.testTag("lyrics_fwd30"),
            )
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable { if (playing) controller.pause() else controller.play() }
                    .testTag("lyrics_play_pause"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                    if (playing) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp),
                )
            }
            SeekStepButton(
                seconds = -15,
                sizeDp = 42.dp,
                onClick = {
                    runCatching {
                        val newPos = (controller.currentPosition - 15_000L).coerceAtLeast(0L)
                        controller.seekTo(newPos)
                    }
                },
                contentDescription = "Rewind 15s",
                modifier = Modifier.testTag("lyrics_rew15"),
            )
            IconButton(
                onClick = { runCatching { controller.seekToPreviousMediaItem() } },
                enabled = controller.hasPreviousMediaItem(),
                modifier = Modifier.minimumInteractiveComponentSize().testTag("lyrics_prev"),
            ) {
                Icon(
                    painterResource(R.drawable.ic_skip_previous),
                    "Previous",
                    tint = onSurface.copy(alpha = if (controller.hasPreviousMediaItem()) 1f else 0.3f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun LyricsSlimSeekPill(
    controller: MediaController,
    snap: PlaybackSnapshot?,
    bookmarks: List<TrackBookmark>,
    positionMs: Long,
    durationMs: Long,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val abStartMs = snap?.abStartMs
    val abEndMs = snap?.abEndMs

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.60f)),
        tonalElevation = 2.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                formatClockTime(positionMs),
                color = muted,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
            Box(Modifier.weight(1f)) {
                SeekBarWithMarkers(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    abStartMs = abStartMs,
                    abEndMs = abEndMs,
                    bookmarks = bookmarks,
                    onSeek = { controller.seekTo(it) },
                )
            }
            if (abStartMs != null) {
                val abLabel = if (abEndMs != null) {
                    "A↔B"
                } else {
                    "A:${formatClockTime(abStartMs)}"
                }
                Text(
                    abLabel,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                formatClockTime(durationMs),
                color = muted,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DisplaySettingsSheet(
    prefs: DisplayPrefs,
    onChange: (DisplayPrefs) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val isLightBg = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val previewActiveColor = if (prefs.colorActive == 0xFFFFFDF8L) {
        if (isLightBg) MaterialTheme.colorScheme.primary else Color(0xFFFFFDF8L)
    } else {
        Color(prefs.colorActive)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            Text(s.lyricsPreviewLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "♪  Lyrics preview",
                        color = previewActiveColor,
                        fontSize = prefs.activeFontSize.coerceAtMost(36).sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Next line in queue",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        fontSize = prefs.fontSize.coerceAtMost(28).sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(s.lyricsSettingsSize, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                s.lyricsInactiveSizeLabel(prefs.fontSize),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = prefs.fontSize.toFloat(),
                onValueChange = { onChange(prefs.copy(fontSize = it.toInt().coerceIn(14, 40))) },
                valueRange = 14f..40f,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                s.lyricsActiveSizeLabel(prefs.activeFontSize),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = prefs.activeFontSize.toFloat(),
                onValueChange = { onChange(prefs.copy(activeFontSize = it.toInt().coerceIn(20, 64))) },
                valueRange = 20f..64f,
            )
            Spacer(Modifier.height(14.dp))
            Text(s.lyricsSettingsActiveColor, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(
                    listOf(
                        0xFFFFFDF8L,
                        0xFFF2DCEBL,
                        0xFF7928F5L,
                        0xFF2196F3L,
                        0xFF4CAF50L,
                        0xFFFFC107L,
                        0xFFFF5722L,
                        0xFFE91E63L,
                        0xFF00BCD4L,
                        0xFF9C27B0L,
                        0xFF8BC34AL,
                        0xFF607D8BL,
                    )
                ) { argb ->
                    val swatchColor = if (argb == 0xFFFFFDF8L) MaterialTheme.colorScheme.primary else Color(argb)
                    val selected = prefs.colorActive == argb
                    val checkTint = if (swatchColor.luminance() > 0.5f) Color.Black else Color.White
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onChange(prefs.copy(colorActive = argb)) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .then(
                                    if (selected) Modifier.border(
                                        width = 2.5.dp,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        shape = CircleShape,
                                    ) else Modifier
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = checkTint,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(s.lyricsSettingsTranslate, style = MaterialTheme.typography.titleMedium)
                    Text(
                        s.lyricsSettingsTranslateHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.showTranslation,
                    onCheckedChange = { onChange(prefs.copy(showTranslation = it)) },
                )
            }
            if (prefs.showTranslation) {
                Spacer(Modifier.height(10.dp))
                Text(s.lyricsSettingsTargetLang, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            "fa" to "فارسی", "en" to "English",
                            "ar" to "العربية", "tr" to "Türkçe",
                            "ru" to "Русский", "de" to "Deutsch",
                            "fr" to "Français", "es" to "Español",
                        )
                    ) { (code, label) ->
                        FilterChip(
                            selected = prefs.translationLang == code,
                            onClick = { onChange(prefs.copy(translationLang = code)) },
                            label = { Text(label) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun formatMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
