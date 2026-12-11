package ir.mariaplayer.playback

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.data.Track
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.LocalStrings
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen(
    controller: MediaController?,
    onClose: () -> Unit,
    onLyricsClick: () -> Unit,
    allTracks: List<Track>? = null,
    favorites: Set<Long> = emptySet(),
    onToggleFavorite: (Long) -> Unit = {},
    onDeleteRequest: (Track) -> Unit = {},
    activeArt: Bitmap? = null,
    bookmarks: List<TrackBookmark> = emptyList(),
    onAddBookmark: (Long, Long, String) -> Unit = { _, _, _ -> },
    onRemoveBookmark: (Long, Long) -> Unit = { _, _ -> },
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onShareRequest: ((Track) -> Unit)? = null,
) {
    val onBg = MaterialTheme.colorScheme.onBackground
    val onMuted = MaterialTheme.colorScheme.onSurfaceVariant

    if (controller == null) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = onBg,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }
    val repo = LocalPlaybackRepository.current ?: run { onClose(); return }
    val state by repo.state.collectAsState()
    val s = LocalStrings.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val currentTrack: Track? = state.trackId?.let { id -> allTracks?.firstOrNull { it.id == id } }
    val isFav: Boolean = currentTrack?.id?.let { it in favorites } == true

    var fallbackArt by remember(state.trackId) {
        mutableStateOf(state.trackId?.let { AlbumArtCache.peek(it) })
    }
    LaunchedEffect(state.trackId) {
        val id = state.trackId
        if (id == null) {
            fallbackArt = null
            return@LaunchedEffect
        }
        if (fallbackArt == null) {
            val uri = controller.currentMediaItem?.localConfiguration?.uri?.toString()
            if (uri != null) {
                fallbackArt = AlbumArtCache.get(context, id, uri)
            }
        }
    }
    val bmp = activeArt ?: fallbackArt

    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var bookmarkDialogOpen by remember { mutableStateOf(false) }
    var dragDownDelta by remember { mutableFloatStateOf(0f) }

    if (bookmarkDialogOpen && currentTrack != null) {
        BookmarksDialog(
            trackId = currentTrack.id,
            positionMs = state.positionMs,
            bookmarks = bookmarks,
            onAddBookmark = onAddBookmark,
            onRemoveBookmark = onRemoveBookmark,
            onSeekTo = { repo.seekTo(it) },
            onDismiss = { bookmarkDialogOpen = false },
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = onBg,
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            Color.Transparent,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f),
                        )
                    )
                ),
        ) {
            val isLandscape = maxWidth > maxHeight && maxWidth >= 540.dp

            val headerBar: @Composable (Modifier) -> Unit = { barMod ->
                Row(
                    barMod
                        .fillMaxWidth()
                        .pointerInput(onClose) {
                            detectVerticalDragGestures(
                                onDragStart = { dragDownDelta = 0f },
                                onVerticalDrag = { _, dy -> dragDownDelta += dy },
                                onDragEnd = {
                                    if (dragDownDelta > 90f) onClose()
                                    dragDownDelta = 0f
                                },
                                onDragCancel = { dragDownDelta = 0f },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("now_playing_close"),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_arrow_down),
                            contentDescription = s.closeLabel,
                            tint = onBg,
                        )
                    }
                    Text(
                        s.nowPlayingTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = onBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (currentTrack != null && onShareRequest != null) {
                        IconButton(
                            onClick = { onShareRequest(currentTrack) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_share"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_share),
                                contentDescription = s.shareDesc,
                                tint = onBg.copy(alpha = 0.85f),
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
                                .testTag("now_playing_favorite"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(
                                    if (isFav) R.drawable.ic_favorite_filled
                                    else R.drawable.ic_favorite_border
                                ),
                                contentDescription = if (isFav) s.swipeDislikeLabel else s.swipeFavoriteLabel,
                                tint = if (isFav) MaterialTheme.colorScheme.primary
                                else onBg.copy(alpha = 0.85f),
                            )
                        }
                        IconButton(
                            onClick = { onDeleteRequest(currentTrack) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_trash"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_delete),
                                contentDescription = s.trashButton,
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.88f),
                            )
                        }
                    }
                }
            }

            val artworkCard: @Composable (Modifier) -> Unit = { cardMod ->
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 14.dp,
                    modifier = cardMod,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
                                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.74f),
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    state.title.take(1).uppercase().ifBlank { "♪" },
                                    fontSize = if (isLandscape) 52.sp else 68.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            val controlsColumn: @Composable (Boolean) -> Unit = { compact ->
                SeekBarWithMarkers(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    abStartMs = state.abStartMs,
                    abEndMs = state.abEndMs,
                    bookmarks = bookmarks,
                    onSeek = { repo.seekTo(it) },
                )

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            formatClockTime(state.positionMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontSize = 12.sp,
                            color = onMuted,
                        )
                        if (state.abStartMs != null) {
                            val abLabel = if (state.abEndMs != null) {
                                "A-B: ${formatClockTime(state.abStartMs!!)} ↔ ${formatClockTime(state.abEndMs!!)}"
                            } else {
                                s.abSetA(formatClockTime(state.abStartMs!!))
                            }
                            Text(
                                abLabel,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            formatClockTime(state.durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontSize = 12.sp,
                            color = onMuted,
                        )
                    }

                    Spacer(Modifier.height(if (compact) 4.dp else 14.dp))

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { repo.skipPrevious() },
                            enabled = state.hasPrev,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_prev"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_previous),
                                contentDescription = "Previous track",
                                tint = onBg.copy(alpha = if (state.hasPrev) 1f else 0.3f),
                                modifier = Modifier.size(if (compact) 24.dp else 30.dp),
                            )
                        }
                        SeekStepButton(
                            seconds = -15,
                            sizeDp = if (compact) 40.dp else 50.dp,
                            onClick = { repo.seekRelative(-15_000L) },
                            contentDescription = "Rewind 15 seconds",
                            modifier = Modifier.testTag("now_playing_rew15"),
                        )

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 8.dp,
                            onClick = { repo.togglePlayPause() },
                            modifier = Modifier
                                .size(if (compact) 52.dp else 68.dp)
                                .testTag("now_playing_play_pause"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(
                                        if (state.isPlaying) R.drawable.ic_pause
                                        else R.drawable.ic_play_arrow
                                    ),
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(if (compact) 28.dp else 36.dp),
                                )
                            }
                        }

                        SeekStepButton(
                            seconds = 30,
                            sizeDp = if (compact) 40.dp else 50.dp,
                            onClick = { repo.seekRelative(30_000L) },
                            contentDescription = "Forward 30 seconds",
                            modifier = Modifier.testTag("now_playing_fwd30"),
                        )
                        IconButton(
                            onClick = { repo.skipNext() },
                            enabled = state.hasNext,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("now_playing_next"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_next),
                                contentDescription = "Next track",
                                tint = onBg.copy(alpha = if (state.hasNext) 1f else 0.3f),
                                modifier = Modifier.size(if (compact) 24.dp else 30.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(if (compact) 4.dp else 12.dp))

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ModeTogglePill(
                            iconRes = R.drawable.ic_shuffle,
                            label = s.shuffleDesc,
                            active = state.shuffleEnabled,
                            compact = compact,
                            onClick = { repo.toggleShuffle(allTracks ?: emptyList()) },
                            modifier = Modifier.testTag("now_playing_shuffle"),
                        )

                        val repIcon = if (state.repeatMode == Player.REPEAT_MODE_ONE) {
                            R.drawable.ic_repeat_one
                        } else {
                            R.drawable.ic_repeat
                        }
                        val repActive = state.repeatMode != Player.REPEAT_MODE_OFF
                        val repLabel = when (state.repeatMode) {
                            Player.REPEAT_MODE_ONE -> "Repeat 1"
                            Player.REPEAT_MODE_ALL -> "Repeat All"
                            else -> "Repeat"
                        }
                        ModeTogglePill(
                            iconRes = repIcon,
                            label = repLabel,
                            active = repActive,
                            compact = compact,
                            onClick = { repo.cycleRepeatMode() },
                            modifier = Modifier.testTag("now_playing_repeat"),
                        )
                    }
                }

                Spacer(Modifier.height(if (compact) 6.dp else 16.dp))

                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PlayerActionTile(
                            iconRes = R.drawable.ic_lyrics,
                            label = s.lyricsButton,
                            active = false,
                            compact = compact,
                            onClick = onLyricsClick,
                            modifier = Modifier.weight(1f).testTag("now_playing_lyrics"),
                        )

                        Box(Modifier.weight(1f)) {
                            val speedStr = String.format(Locale.US, "%.2gx", state.playbackSpeed)
                            PlayerActionTile(
                                iconRes = R.drawable.ic_speed,
                                label = s.speedLabel(speedStr),
                                active = kotlin.math.abs(state.playbackSpeed - 1.0f) > 0.02f,
                                compact = compact,
                                onClick = { speedMenuOpen = true },
                                modifier = Modifier.fillMaxWidth().testTag("now_playing_speed"),
                            )
                            DropdownMenu(
                                expanded = speedMenuOpen,
                                onDismissRequest = { speedMenuOpen = false },
                            ) {
                                listOf(0.75f, 0.9f, 1.0f, 1.15f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                                    DropdownMenuItem(
                                        text = { Text(String.format(Locale.US, "%.2gx", sp)) },
                                        onClick = {
                                            repo.setPlaybackSpeed(sp)
                                            speedMenuOpen = false
                                        },
                                    )
                                }
                            }
                        }

                        Box(Modifier.weight(1f)) {
                            val sleepActive = state.sleepRemainingMs != null || state.sleepEndOfTrack
                            val sleepLabel = when {
                                state.sleepEndOfTrack -> s.sleepEndOfTrack
                                state.sleepRemainingMs != null -> {
                                    val mins = ((state.sleepRemainingMs!! + 59_000L) / 60_000L).coerceAtLeast(1)
                                    s.sleepMinutesShort(mins.toInt())
                                }
                                else -> s.sleepTimerButton
                            }
                            PlayerActionTile(
                                iconRes = R.drawable.ic_sleep_timer,
                                label = sleepLabel,
                                active = sleepActive,
                                compact = compact,
                                onClick = { sleepMenuOpen = true },
                                modifier = Modifier.fillMaxWidth().testTag("now_playing_sleep"),
                            )
                            DropdownMenu(
                                expanded = sleepMenuOpen,
                                onDismissRequest = { sleepMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(s.sleepOff) },
                                    onClick = { repo.setSleepTimerMinutes(null); sleepMenuOpen = false },
                                )
                                DropdownMenuItem(
                                    text = { Text(s.sleepEndOfTrack) },
                                    onClick = { repo.setSleepEndOfTrack(true); sleepMenuOpen = false },
                                )
                                listOf(10, 20, 30, 45, 60).forEach { min ->
                                    DropdownMenuItem(
                                        text = { Text(s.sleepMinutes(min)) },
                                        onClick = { repo.setSleepTimerMinutes(min); sleepMenuOpen = false },
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val abActive = state.abStartMs != null
                        PlayerActionTile(
                            iconRes = R.drawable.ic_ab_loop,
                            label = when {
                                state.abEndMs != null -> s.abLoopActive
                                state.abStartMs != null -> s.abSetBPrompt
                                else -> s.abLoopButton
                            },
                            active = abActive,
                            compact = compact,
                            onClick = { repo.toggleAbLoopPoint() },
                            modifier = Modifier.weight(1f).testTag("now_playing_ab"),
                        )

                        PlayerActionTile(
                            iconRes = R.drawable.ic_bookmark,
                            label = if (bookmarks.isEmpty()) s.bookmarksButton
                            else "${s.bookmarksButton} (${bookmarks.size})",
                            active = bookmarks.isNotEmpty(),
                            enabled = currentTrack != null,
                            compact = compact,
                            onClick = { bookmarkDialogOpen = true },
                            modifier = Modifier.weight(1f).testTag("now_playing_bookmarks"),
                        )

                        PlayerActionTile(
                            iconRes = R.drawable.ic_delete,
                            label = s.trashButton,
                            active = false,
                            destructive = true,
                            enabled = currentTrack != null,
                            compact = compact,
                            onClick = { currentTrack?.let(onDeleteRequest) },
                            modifier = Modifier.weight(1f).testTag("now_playing_trash_tile"),
                        )
                    }
                }
            }

            if (isLandscape) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    headerBar(Modifier)

                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BoxWithConstraints(
                            Modifier
                                .weight(0.86f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val artSize = min(
                                maxWidth * 0.78f,
                                (maxHeight - 88.dp).coerceAtLeast(96.dp),
                            ).coerceAtMost(236.dp)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        Modifier
                                            .size(artSize + 24.dp)
                                            .background(
                                                Brush.radialGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                                        Color.Transparent,
                                                    )
                                                )
                                            )
                                    )
                                    artworkCard(Modifier.size(artSize))
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    state.title.ifBlank { "—" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    color = onBg,
                                )
                                if (state.artist.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        state.artist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = onMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }

                        Column(
                            Modifier
                                .weight(1.14f)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            controlsColumn(true)
                        }
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .widthIn(max = 560.dp)
                        .align(Alignment.Center)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    headerBar(Modifier)

                    Spacer(Modifier.height(10.dp))

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.80f)
                                .widthIn(max = 310.dp)
                                .aspectRatio(1f)
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                            Color.Transparent,
                                        )
                                    )
                                )
                        )
                        artworkCard(
                            Modifier
                                .fillMaxWidth(0.72f)
                                .widthIn(max = 276.dp)
                                .aspectRatio(1f)
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    Text(
                        state.title.ifBlank { "—" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        softWrap = true,
                        textAlign = TextAlign.Center,
                        color = onBg,
                    )
                    if (state.artist.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = onMuted,
                            softWrap = true,
                            textAlign = TextAlign.Center,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    controlsColumn(false)

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun ModeTogglePill(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
        modifier = modifier.minimumInteractiveComponentSize(),
    ) {
        Row(
            Modifier.padding(
                horizontal = if (compact) 12.dp else 14.dp,
                vertical = if (compact) 6.dp else 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlayerActionTile(
    @DrawableRes iconRes: Int,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val container = when {
        active -> MaterialTheme.colorScheme.primaryContainer
        destructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val border = when {
        active -> MaterialTheme.colorScheme.primary
        destructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        active -> MaterialTheme.colorScheme.onPrimaryContainer
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(1.dp, border),
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = if (compact) 48.dp else 58.dp),
    ) {
        Column(
            Modifier.padding(
                horizontal = 6.dp,
                vertical = if (compact) 4.dp else 8.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp),
            )
            Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
            Text(
                text = label,
                color = fg,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
