package ir.mariaplayer.playback

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.audio.AudioProfile
import ir.mariaplayer.audio.FlowMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.data.TrackBookmark
import ir.mariaplayer.i18n.LocalStrings
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NowPlayingScreen(
    controller: MediaController?,
    onClose: () -> Unit,
    onLyricsClick: () -> Unit,
    allTracks: List<Track>? = null,
    favorites: Set<Long> = emptySet(),
    onToggleFavorite: (Long) -> Unit = {},
    onDeleteRequest: (Track) -> Unit = {},
    activeProfile: AudioProfile? = null,
    activeArt: Bitmap? = null,
    bookmarks: List<TrackBookmark> = emptyList(),
    onAddBookmark: (Long, Long, String) -> Unit = { _, _, _ -> },
    onRemoveBookmark: (Long, Long) -> Unit = { _, _ -> },
    onAddToPlaylist: ((Track) -> Unit)? = null,
    onSimilarRadioClick: (() -> Unit)? = null,
) {
    if (controller == null) { onClose(); return }
    val repo = LocalPlaybackRepository.current ?: run { onClose(); return }
    val state by repo.state.collectAsState()
    val s = LocalStrings.current
    val context = LocalContext.current
    val currentTrack: Track? = state.trackId?.let { id -> allTracks?.firstOrNull { it.id == id } }
    val isFav: Boolean = currentTrack?.id?.let { it in favorites } == true

    val fallbackArt by produceState<Bitmap?>(
        initialValue = null,
        key1 = state.trackId,
    ) {
        value = null
        val id = state.trackId ?: return@produceState
        val peeked = AlbumArtCache.peek(id)
        if (peeked != null) {
            value = peeked
        } else {
            val uri = controller.currentMediaItem?.localConfiguration?.uri?.toString()
            if (uri != null) value = AlbumArtCache.get(context, id, uri)
        }
    }
    val bmp = activeArt ?: fallbackArt

    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var bookmarkDialogOpen by remember { mutableStateOf(false) }
    var newBookmarkLabel by remember { mutableStateOf("") }
    var focusMode by remember { mutableStateOf(false) }

    BackHandler(enabled = focusMode) { focusMode = false }

    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.93f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "artScale",
    )

    if (bookmarkDialogOpen && currentTrack != null) {
        AlertDialog(
            onDismissRequest = { bookmarkDialogOpen = false },
            title = { Text(s.bookmarksTitle) },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = newBookmarkLabel,
                            onValueChange = { newBookmarkLabel = it },
                            singleLine = true,
                            label = { Text(s.bookmarkTimeLabel(formatNowTime(state.positionMs))) },
                            placeholder = { Text(s.bookmarkPlaceholder) },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = {
                                onAddBookmark(currentTrack.id, state.positionMs, newBookmarkLabel)
                                newBookmarkLabel = ""
                            },
                        ) { Text(s.bookmarkAdd) }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (bookmarks.isEmpty()) {
                        Text(
                            s.bookmarksEmpty,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        bookmarks.forEach { bm ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        repo.seekTo(bm.positionMs)
                                        bookmarkDialogOpen = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    formatNowTime(bm.positionMs),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    bm.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onRemoveBookmark(currentTrack.id, bm.id) },
                                    modifier = Modifier.minimumInteractiveComponentSize().size(32.dp),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = s.deleteLabel,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { bookmarkDialogOpen = false }) { Text(s.closeLabel) }
            },
        )
    }

    Surface(
        color = Color(0xFF0A0D14),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(48.dp),
                    contentScale = ContentScale.Crop,
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xCC0A0D14),
                                Color(0xB80A0D14),
                                Color(0xEE0A0D14),
                            )
                        )
                    )
            )

            if (focusMode) {
                FocusDriveOverlay(
                    state = state,
                    activeProfile = activeProfile,
                    bmp = bmp,
                    onTogglePlayPause = { repo.togglePlayPause() },
                    onPrev = { if (state.hasPrev) repo.skipPrevious() },
                    onNext = { if (state.hasNext) repo.skipNext() },
                    onSeekRel = { repo.seekRelative(it) },
                    onJumpHook = if (currentTrack != null && allTracks != null) {
                        { repo.previewHook(currentTrack, activeProfile, allTracks) }
                    } else null,
                    onExit = { focusMode = false },
                )
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .widthIn(max = 560.dp)
                        .align(Alignment.Center)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Header
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_arrow_down),
                                contentDescription = s.closeLabel,
                                tint = Color.White,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                s.nowPlayingTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            state.activeFlowMode?.let { flow ->
                                Text(
                                    flow.shortLabel(s),
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (currentTrack != null && onAddToPlaylist != null) {
                            IconButton(
                                onClick = { onAddToPlaylist(currentTrack) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_playlist),
                                    contentDescription = s.addToPlaylistTitle,
                                    tint = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                        if (currentTrack != null) {
                            IconButton(
                                onClick = { onToggleFavorite(currentTrack.id) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            ) {
                                Icon(
                                    painterResource(
                                        if (isFav) R.drawable.ic_favorite_filled
                                        else R.drawable.ic_favorite_border
                                    ),
                                    contentDescription = "Favorite",
                                    tint = if (isFav) MaterialTheme.colorScheme.primary
                                    else Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Album Art Showcase
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        shadowElevation = 18.dp,
                        modifier = Modifier
                            .fillMaxWidth(0.74f)
                            .aspectRatio(1f)
                            .scale(artScale),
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
                                Text(
                                    state.title.take(1).uppercase().ifBlank { "♪" },
                                    fontSize = 72.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.72f),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    Text(
                        state.title.ifBlank { "—" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = Color.White,
                    )
                    if (state.artist.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            state.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.74f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }

                    // Acoustic DNA Badges
                    if (activeProfile != null && activeProfile.bpm > 0) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DnaChip(
                                "${activeProfile.bpm} BPM · ${activeProfile.rhythmLabel(s)}",
                                MaterialTheme.colorScheme.secondary,
                            )
                            DnaChip(
                                s.energyLabel(activeProfile.energy),
                                MaterialTheme.colorScheme.tertiary,
                            )
                            val badge = activeProfile.moodBadge(s)
                            if (badge.isNotBlank()) {
                                DnaChip(badge, MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Interactive Waveform Scrubber
                    WaveformScrubber(
                        waveform = activeProfile?.waveform ?: emptyList(),
                        positionMs = state.positionMs,
                        durationMs = state.durationMs,
                        abStartMs = state.abStartMs,
                        abEndMs = state.abEndMs,
                        bookmarks = bookmarks,
                        onSeek = { repo.seekTo(it) },
                    )

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            formatNowTime(state.positionMs),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                        if (state.abStartMs != null) {
                            val abLabel = if (state.abEndMs != null) {
                                "A-B: ${formatNowTime(state.abStartMs!!)} ↔ ${formatNowTime(state.abEndMs!!)}"
                            } else {
                                s.abSetA(formatNowTime(state.abStartMs!!))
                            }
                            Text(
                                abLabel,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            formatNowTime(state.durationMs),
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    // Transport Controls
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { repo.toggleShuffle(allTracks ?: emptyList()) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_shuffle),
                                contentDescription = s.shuffleDesc,
                                tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(
                            onClick = { repo.skipPrevious() },
                            enabled = state.hasPrev,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_previous),
                                contentDescription = "Previous track",
                                tint = Color.White.copy(alpha = if (state.hasPrev) 1f else 0.3f),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        IconButton(
                            onClick = { repo.seekRelative(-15_000L) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(R.drawable.ic_replay), "-15s",
                                    tint = Color.White, modifier = Modifier.size(28.dp),
                                )
                                Text("15", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }

                        Box(
                            Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable { repo.togglePlayPause() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(
                                    if (state.isPlaying) R.drawable.ic_pause
                                    else R.drawable.ic_play_arrow
                                ),
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }

                        IconButton(
                            onClick = { repo.seekRelative(30_000L) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painterResource(R.drawable.ic_forward), "+30s",
                                    tint = Color.White, modifier = Modifier.size(28.dp),
                                )
                                Text("30", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                        IconButton(
                            onClick = { repo.skipNext() },
                            enabled = state.hasNext,
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_skip_next),
                                contentDescription = "Next track",
                                tint = Color.White.copy(alpha = if (state.hasNext) 1f else 0.3f),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        IconButton(
                            onClick = { repo.cycleRepeatMode() },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        ) {
                            val repLabel = when (state.repeatMode) {
                                Player.REPEAT_MODE_ONE -> "1"
                                Player.REPEAT_MODE_ALL -> "∞"
                                else -> "—"
                            }
                            Text(
                                repLabel,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (state.repeatMode == Player.REPEAT_MODE_OFF) {
                                    Color.White.copy(alpha = 0.45f)
                                } else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Pro Studio Micro-Tools Row
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToolPill(
                            label = s.driveModeLabel,
                            active = false,
                            onClick = { focusMode = true },
                        )

                        if (onSimilarRadioClick != null) {
                            ToolPill(
                                label = s.similarRadioButton,
                                active = state.activeFlowMode == FlowMode.SIMILAR_VIBE,
                                onClick = onSimilarRadioClick,
                            )
                        }

                        val abActive = state.abStartMs != null
                        ToolPill(
                            label = when {
                                state.abEndMs != null -> s.abLoopActive
                                state.abStartMs != null -> s.abSetBPrompt
                                else -> s.abLoopButton
                            },
                            active = abActive,
                            onClick = { repo.toggleAbLoopPoint() },
                        )

                        Box {
                            val speedStr = String.format(Locale.US, "%.2gx", state.playbackSpeed)
                            ToolPill(
                                label = s.speedLabel(speedStr),
                                active = kotlin.math.abs(state.playbackSpeed - 1.0f) > 0.02f,
                                onClick = { speedMenuOpen = true },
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

                        if (currentTrack != null && allTracks != null) {
                            ToolPill(
                                label = s.hookJumpButton,
                                active = false,
                                onClick = { repo.previewHook(currentTrack, activeProfile, allTracks) },
                            )
                        }

                        Box {
                            val sleepActive = state.sleepRemainingMs != null || state.sleepEndOfTrack
                            val sleepLabel = when {
                                state.sleepEndOfTrack -> s.sleepEndOfTrack
                                state.sleepRemainingMs != null -> {
                                    val mins = ((state.sleepRemainingMs!! + 59_000L) / 60_000L).coerceAtLeast(1)
                                    s.sleepMinutesShort(mins.toInt())
                                }
                                else -> s.sleepTimerButton
                            }
                            ToolPill(
                                label = sleepLabel,
                                active = sleepActive,
                                onClick = { sleepMenuOpen = true },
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

                        if (currentTrack != null) {
                            ToolPill(
                                label = if (bookmarks.isEmpty()) s.bookmarksButton else "${s.bookmarksButton} (${bookmarks.size})",
                                active = bookmarks.isNotEmpty(),
                                onClick = { bookmarkDialogOpen = true },
                            )
                        }

                        ToolPill(
                            label = s.lyricsButton,
                            active = false,
                            onClick = onLyricsClick,
                        )

                        if (currentTrack != null) {
                            ToolPill(
                                label = s.trashButton,
                                active = false,
                                onClick = { onDeleteRequest(currentTrack) },
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun FocusDriveOverlay(
    state: PlaybackSnapshot,
    activeProfile: AudioProfile?,
    bmp: Bitmap?,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekRel: (Long) -> Unit,
    onJumpHook: (() -> Unit)?,
    onExit: () -> Unit,
) {
    val s = LocalStrings.current
    var dragAccum by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .pointerInput(state.trackId) {
                detectTapGestures { onTogglePlayPause() }
            }
            .pointerInput(state.trackId) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, delta -> dragAccum += delta },
                    onDragEnd = {
                        if (dragAccum > 130f) onPrev()
                        else if (dragAccum < -130f) onNext()
                        dragAccum = 0f
                    },
                    onDragCancel = { dragAccum = 0f },
                )
            }
            .padding(24.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (activeProfile != null && activeProfile.bpm > 0) {
                DnaChip("${activeProfile.bpm} BPM", MaterialTheme.colorScheme.secondary)
            } else {
                Spacer(Modifier.width(1.dp))
            }
            ToolPill(label = s.exitDriveMode, active = true, onClick = onExit)
        }

        Column(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(120.dp)
                        .clip(RoundedCornerShape(22.dp)),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.height(22.dp))
            }

            Text(
                state.title.ifBlank { "—" },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.artist.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    state.artist,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(22.dp))

            Text(
                "${formatNowTime(state.positionMs)}  /  ${formatNowTime(state.durationMs)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )

            Spacer(Modifier.height(26.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onSeekRel(-15_000L) },
                    modifier = Modifier.size(60.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(R.drawable.ic_replay), "-15s",
                            tint = Color.White, modifier = Modifier.size(36.dp),
                        )
                        Text("15", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                Box(
                    Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable { onTogglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(
                            if (state.isPlaying) R.drawable.ic_pause
                            else R.drawable.ic_play_arrow
                        ),
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(52.dp),
                    )
                }

                IconButton(
                    onClick = { onSeekRel(30_000L) },
                    modifier = Modifier.size(60.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(R.drawable.ic_forward), "+30s",
                            tint = Color.White, modifier = Modifier.size(36.dp),
                        )
                        Text("30", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            if (onJumpHook != null) {
                Spacer(Modifier.height(22.dp))
                ToolPill(label = s.hookJumpButton, active = false, onClick = onJumpHook)
            }
        }

        Text(
            s.driveModeHint,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
        )
    }
}

@Composable
private fun DnaChip(text: String, accent: Color) {
    Surface(
        color = accent.copy(alpha = 0.2f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ToolPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
        else Color.White.copy(alpha = 0.1f),
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary
            else Color.White.copy(alpha = 0.2f),
        ),
        onClick = onClick,
        modifier = Modifier.minimumInteractiveComponentSize(),
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun WaveformScrubber(
    waveform: List<Int>,
    positionMs: Long,
    durationMs: Long,
    abStartMs: Long?,
    abEndMs: Long?,
    bookmarks: List<TrackBookmark>,
    onSeek: (Long) -> Unit,
) {
    val bars = remember(waveform) {
        if (waveform.size >= 16) waveform
        else listOf(35, 52, 68, 44, 78, 90, 62, 48, 72, 85, 95, 66, 54, 82, 74, 60, 88, 92, 64, 50, 70, 56, 42, 30)
    }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = Color.White.copy(alpha = 0.26f)
    val abColor = MaterialTheme.colorScheme.tertiary
    val bookmarkColor = MaterialTheme.colorScheme.secondary

    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0) {
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeek((f * durationMs).roundToInt().toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (durationMs > 0) {
                            dragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = {
                        if (durationMs > 0) {
                            onSeek((dragFraction * durationMs).toLong())
                        }
                        dragging = false
                    },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (durationMs > 0) {
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val count = bars.size
            val gap = 4.dp.toPx()
            val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
            val cy = size.height / 2f
            val fraction = when {
                durationMs <= 0 -> 0f
                dragging -> dragFraction.coerceIn(0f, 1f)
                else -> (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            }

            if (durationMs > 0 && abStartMs != null) {
                val aX = (abStartMs.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                val bX = abEndMs?.let { (it.toFloat() / durationMs).coerceIn(0f, 1f) * size.width }
                if (bX != null && bX > aX) {
                    drawRoundRect(
                        color = abColor.copy(alpha = 0.2f),
                        topLeft = Offset(aX, 4.dp.toPx()),
                        size = Size(bX - aX, size.height - 8.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                } else {
                    drawLine(abColor, Offset(aX, 0f), Offset(aX, size.height), strokeWidth = 2.dp.toPx())
                }
            }

            for (i in 0 until count) {
                val barFrac = (i + 0.5f) / count
                val h = ((bars[i] / 100f) * (size.height * 0.78f)).coerceAtLeast(6.dp.toPx())
                val x = i * (barW + gap)
                val color = if (barFrac <= fraction) activeColor else inactiveColor
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, cy - h / 2f),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }

            if (durationMs > 0) {
                bookmarks.forEach { bm ->
                    val bx = (bm.positionMs.toFloat() / durationMs).coerceIn(0f, 1f) * size.width
                    drawCircle(
                        color = bookmarkColor,
                        radius = 3.5.dp.toPx(),
                        center = Offset(bx, size.height - 4.dp.toPx()),
                    )
                }
            }
        }
    }
}

private fun formatNowTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", s / 60, s % 60)
}
