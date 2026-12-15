package ir.mariaplayer.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import ir.mariaplayer.R
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings
import ir.mariaplayer.playback.LocalPlaybackRepository
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CarModeScreen(
    collections: List<Collection>,
    favorites: Set<Long>,
    activeArt: Bitmap?,
    selectedCollectionId: String,
    connectedDeviceLabel: String?,
    onToggleFavorite: (Long) -> Unit,
    onSelectAndPlayCollection: (Collection) -> Unit,
    onExitCarMode: () -> Unit,
    activeTrack: Track? = null,
    onDeleteTrack: ((Track) -> Unit)? = null,
    onShareTrack: ((Track) -> Unit)? = null,
    onOpenLyrics: (() -> Unit)? = null,
    onAddToPlaylist: ((Track) -> Unit)? = null,
) {
    BackHandler(onBack = onExitCarMode)

    val s = LocalStrings.current
    val ap = s.autoPlay
    val haptics = LocalHapticFeedback.current
    val repo = LocalPlaybackRepository.current
    val snapState = repo?.state?.collectAsState()
    val snap = snapState?.value
    val isPlaying = snap?.isPlaying == true
    val activeTrackId = snap?.trackId ?: activeTrack?.id
    val isFav = activeTrackId?.let { it in favorites } == true
    val repeatMode = snap?.repeatMode ?: Player.REPEAT_MODE_ALL
    val playableCollections = remember(collections) {
        collections.filter { it.id != CollectionRepository.TRASH_ID }
    }

    var draggingSeek by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val durationMs = snap?.durationMs ?: 0L
    val livePosMs = snap?.positionMs ?: 0L
    val shownFraction = remember(draggingSeek, dragFraction, livePosMs, durationMs) {
        when {
            draggingSeek -> dragFraction
            durationMs > 0L -> (livePosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
    }
    val shownPosMs = if (draggingSeek && durationMs > 0L) {
        (dragFraction * durationMs).toLong()
    } else livePosMs

    Surface(
        color = Color(0xFF070B12),
        contentColor = Color.White,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (activeArt != null) {
                Image(
                    bitmap = activeArt.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.24f),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xCC070B12),
                                Color(0x960D1420),
                                Color(0xEB070B12),
                            )
                        )
                    )
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                val isWide = maxWidth > maxHeight
                val minLayoutHeight = maxHeight
                val hasActiveTrack = activeTrack != null || snap?.trackId != null

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minLayoutHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Header: Car Mode badge + Exit button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_directions_car),
                                    contentDescription = ap.carModeTitle,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = connectedDeviceLabel ?: ap.carModeTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        FilledTonalButton(
                            onClick = onExitCarMode,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("exit_car_mode_button"),
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_close),
                                contentDescription = ap.carExitBtn,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = ap.carExitBtn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Center: Title + seekable slider + large transport + full Car utility actions
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isWide) 8.dp else 14.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = snap?.title?.ifBlank { ap.carNoTrack }
                                    ?: activeTrack?.title
                                    ?: ap.carNoTrack,
                                fontSize = if (isWide) 24.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val artist = snap?.artist?.takeIf { it.isNotBlank() } ?: activeTrack?.artist
                            if (!artist.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = artist,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color(0xFFB8C2D6),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Slider(
                                value = shownFraction,
                                onValueChange = { f ->
                                    if (durationMs > 0L) {
                                        draggingSeek = true
                                        dragFraction = f
                                    }
                                },
                                onValueChangeFinished = {
                                    if (durationMs > 0L) {
                                        repo?.seekTo((dragFraction * durationMs).toLong())
                                    }
                                    draggingSeek = false
                                },
                                enabled = durationMs > 0L,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color(0x38FFFFFF),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("car_seek_slider"),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = formatCarMs(shownPosMs),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = Color(0xFFB8C2D6),
                                )
                                Text(
                                    text = formatCarMs(durationMs),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    color = Color(0xFFB8C2D6),
                                )
                            }
                        }

                        // Primary driving transport row (kept LTR for prev/play/next muscle memory)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isFav) MaterialTheme.colorScheme.primaryContainer else Color(0x22FFFFFF),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .combinedClickable(
                                            enabled = activeTrackId != null,
                                            onClick = { activeTrackId?.let(onToggleFavorite) },
                                            onLongClick = {
                                                val t = activeTrack ?: return@combinedClickable
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onAddToPlaylist?.invoke(t)
                                            },
                                        )
                                        .testTag("car_favorite_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painterResource(
                                                if (isFav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border
                                            ),
                                            contentDescription = s.swipeFavoriteLabel,
                                            tint = if (isFav) MaterialTheme.colorScheme.primary else Color.White,
                                            modifier = Modifier.size(30.dp),
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = Color(0x28FFFFFF),
                                    modifier = Modifier
                                        .size(if (isWide) 68.dp else 78.dp)
                                        .clip(CircleShape)
                                        .clickable { repo?.skipPrevious() }
                                        .testTag("car_prev_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painterResource(R.drawable.ic_skip_previous),
                                            contentDescription = "Previous",
                                            tint = Color.White,
                                            modifier = Modifier.size(38.dp),
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .size(if (isWide) 82.dp else 96.dp)
                                        .clip(CircleShape)
                                        .clickable { repo?.togglePlayPause() }
                                        .testTag("car_play_pause_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painterResource(
                                                if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                            ),
                                            contentDescription = if (isPlaying) "Pause" else "Play",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(48.dp),
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = Color(0x28FFFFFF),
                                    modifier = Modifier
                                        .size(if (isWide) 68.dp else 78.dp)
                                        .clip(CircleShape)
                                        .clickable { repo?.skipNext() }
                                        .testTag("car_next_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painterResource(R.drawable.ic_skip_next),
                                            contentDescription = "Next",
                                            tint = Color.White,
                                            modifier = Modifier.size(38.dp),
                                        )
                                    }
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = if (snap?.shuffleEnabled == true) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        Color(0x22FFFFFF)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .clickable { repo?.toggleShuffle() }
                                        .testTag("car_shuffle_button"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painterResource(R.drawable.ic_shuffle),
                                            contentDescription = s.shuffleDesc,
                                            tint = if (snap?.shuffleEnabled == true) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                Color.White
                                            },
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // Full utility controls for driving: Lyrics, Share, Playlist, Repeat, Delete
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CarActionPill(
                                iconRes = R.drawable.ic_lyrics,
                                label = s.lyricsButton,
                                enabled = hasActiveTrack && onOpenLyrics != null,
                                containerColor = Color(0x22FFFFFF),
                                contentColor = Color.White,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("car_lyrics_button"),
                                onClick = { onOpenLyrics?.invoke() },
                            )
                            CarActionPill(
                                iconRes = R.drawable.ic_share,
                                label = s.shareDesc,
                                enabled = activeTrack != null && onShareTrack != null,
                                containerColor = Color(0x22FFFFFF),
                                contentColor = Color.White,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("car_share_button"),
                                onClick = { activeTrack?.let { onShareTrack?.invoke(it) } },
                            )
                            CarActionPill(
                                iconRes = R.drawable.ic_playlist,
                                label = s.playlistsHeader,
                                enabled = activeTrack != null && onAddToPlaylist != null,
                                containerColor = Color(0x22FFFFFF),
                                contentColor = Color.White,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("car_playlist_button"),
                                onClick = { activeTrack?.let { onAddToPlaylist?.invoke(it) } },
                            )
                            val repeatHighlighted = repeatMode != Player.REPEAT_MODE_OFF
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (repeatHighlighted) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                                } else {
                                    Color(0x22FFFFFF)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .height(54.dp)
                                    .width(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { repo?.cycleRepeatMode() }
                                    .testTag("car_repeat_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(
                                            if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one
                                            else R.drawable.ic_repeat
                                        ),
                                        contentDescription = "Repeat",
                                        tint = if (repeatHighlighted) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            Color(0xFFB8C2D6)
                                        },
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            CarActionPill(
                                iconRes = R.drawable.ic_delete,
                                label = s.deleteLabel,
                                enabled = activeTrack != null && onDeleteTrack != null,
                                containerColor = Color(0x34FF5252),
                                contentColor = Color(0xFFFF8A80),
                                borderColor = Color(0x55FF5252),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("car_delete_button"),
                                onClick = { activeTrack?.let { onDeleteTrack?.invoke(it) } },
                            )
                        }
                    }

                    // Bottom: Quick large playlist switcher pills
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = ap.carQuickPlaylists,
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFB8C2D6),
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(playableCollections, key = { it.id }) { coll ->
                                val selected = coll.id == selectedCollectionId
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color(0x24FFFFFF)
                                    },
                                    modifier = Modifier
                                        .height(50.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { onSelectAndPlayCollection(coll) },
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 18.dp),
                                    ) {
                                        Text(
                                            text = if (coll.id == CollectionRepository.ALL_ID) s.allTabLabel else coll.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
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
}

@Composable
private fun CarActionPill(
    iconRes: Int,
    label: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor.copy(alpha = if (enabled) containerColor.alpha else 0.10f),
        border = borderColor?.let { BorderStroke(1.dp, it.copy(alpha = if (enabled) it.alpha else 0.25f)) },
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = contentColor.copy(alpha = if (enabled) 1f else 0.35f),
                modifier = Modifier.size(21.dp),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                color = contentColor.copy(alpha = if (enabled) 0.95f else 0.35f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatCarMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.getDefault(), "%d:%02d", m, s)
    }
}
