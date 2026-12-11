package ir.mariaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings

private val FavoriteRose = Color(0xFFFF3366)
private val FavoriteGlow = Color(0xFFFF7597)
private val RestoreEmerald = Color(0xFF10B981)
private val SelectBlueDark = Color(0xFF4C8DFF)
private val SelectBlueLight = Color(0xFF1D4ED8)
private val SelectContainerDark = Color(0xFF16294A)
private val SelectContainerLight = Color(0xFFDBEAFE)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackSwipeRow(
    title: String,
    subtitle: String,
    isFavorite: Boolean,
    onFavClick: () -> Unit,
    onDeleteClick: (() -> Unit)?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    selectionMode: Boolean = false,
    track: Track? = null,
    showAlbumArt: Boolean = true,
    savedPositionMs: Long = 0L,
    restoreMode: Boolean = false,
    onRestoreClick: (() -> Unit)? = null,
    deleteIsPermanent: Boolean = false,
    onFavLongClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val tagKey = (track?.id ?: title.hashCode()).toString()

    var art by remember(track?.id, showAlbumArt) {
        mutableStateOf(if (showAlbumArt) track?.let { AlbumArtCache.peek(it.id) } else null)
    }
    LaunchedEffect(track?.id, showAlbumArt) {
        if (!showAlbumArt || track == null) {
            art = null
            return@LaunchedEffect
        }
        if (art == null) {
            art = AlbumArtCache.get(context, track.id, track.contentUri)
        }
    }

    val resumeFraction = if (track != null && track.durationMs > 5_000L && savedPositionMs > 1_000L) {
        (savedPositionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0.03f, 0.97f)
    } else 0f

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val selectAccent = if (isDark) SelectBlueDark else SelectBlueLight
    val selectContainer = if (isDark) SelectContainerDark else SelectContainerLight

    val targetContainer = when {
        isSelected -> selectContainer.copy(alpha = 0.96f)
        isActive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.90f)
        isFavorite && !restoreMode ->
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.97f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
    }
    val targetBorder = when {
        isSelected -> selectAccent
        isActive && isFavorite && !restoreMode -> FavoriteRose.copy(alpha = 0.92f)
        isActive -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.88f)
        isFavorite && !restoreMode -> FavoriteRose.copy(alpha = 0.70f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.52f)
    }
    val containerColor by animateColorAsState(targetContainer, tween(200), label = "rowBg")
    val borderColor by animateColorAsState(targetBorder, tween(200), label = "rowBorder")
    val favScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "favScale",
    )
    val cardShape = MaterialTheme.shapes.large

    Surface(
        shape = cardShape,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(
            width = when {
                isSelected -> 2.dp
                isActive -> 1.75.dp
                isFavorite && !restoreMode -> 1.35.dp
                else -> 1.dp
            },
            color = borderColor,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (isFavorite && !restoreMode && !isSelected) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    FavoriteRose.copy(alpha = 0.14f),
                                    FavoriteGlow.copy(alpha = 0.04f),
                                    FavoriteRose.copy(alpha = 0.08f),
                                )
                            )
                        )
                    }
                }
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(
                                Brush.linearGradient(
                                    if (isFavorite && !restoreMode) {
                                        listOf(
                                            FavoriteRose.copy(alpha = 0.88f),
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.84f),
                                        )
                                    } else {
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.86f),
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.78f),
                                        )
                                    }
                                )
                            )
                            .then(
                                if (isFavorite && !restoreMode) {
                                    Modifier.border(
                                        1.2.dp,
                                        FavoriteGlow.copy(alpha = 0.85f),
                                        MaterialTheme.shapes.medium,
                                    )
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = art
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Text(
                                title.take(1).uppercase().ifBlank { "♪" },
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            )
                        }
                        if (isSelected) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(selectAccent.copy(alpha = 0.88f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        } else if (selectionMode) {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(3.dp)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .border(1.5.dp, selectAccent.copy(alpha = 0.9f), CircleShape)
                            )
                        } else if (isActive) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                    ),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    if (isFavorite && !restoreMode && !isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(FavoriteRose)
                                .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_favorite_filled),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = when {
                            isSelected -> if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)
                            isActive -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = when {
                            isSelected || isActive -> FontWeight.Bold
                            isFavorite && !restoreMode -> FontWeight.Bold
                            else -> FontWeight.SemiBold
                        },
                        softWrap = true,
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            color = when {
                                isSelected -> (if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)).copy(alpha = 0.82f)
                                isActive -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            style = MaterialTheme.typography.bodySmall,
                            softWrap = true,
                        )
                    }
                    if (resumeFraction > 0f && !isActive) {
                        val resumeColor = if (resumeFraction >= 0.85f) {
                            RestoreEmerald
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        }
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            color = resumeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = strings.resumeLabel((resumeFraction * 100).toInt()),
                                color = resumeColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }

                if (!selectionMode) {
                    Spacer(Modifier.width(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                    ) {
                        if (restoreMode) {
                            if (onRestoreClick != null) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable { onRestoreClick() }
                                        .testTag("track_restore_$tagKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_restore),
                                        contentDescription = strings.swipeRestoreLabel,
                                        tint = RestoreEmerald,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            if (onDeleteClick != null) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable { onDeleteClick() }
                                        .testTag("track_delete_$tagKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = if (deleteIsPermanent) strings.swipeDeleteForeverLabel else strings.swipeTrashLabel,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .combinedClickable(
                                        onClick = onFavClick,
                                        onLongClick = onFavLongClick?.let { cb ->
                                            {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                cb()
                                            }
                                        },
                                    )
                                    .testTag("track_fav_$tagKey"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (isFavorite) R.drawable.ic_favorite_filled
                                        else R.drawable.ic_favorite_border
                                    ),
                                    contentDescription = if (isFavorite) strings.swipeDislikeLabel else strings.swipeFavoriteLabel,
                                    tint = if (isFavorite) FavoriteRose else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .scale(favScale),
                                )
                            }
                            if (onDeleteClick != null) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable { onDeleteClick() }
                                        .testTag("track_delete_$tagKey"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = strings.swipeTrashLabel,
                                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.82f),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (resumeFraction > 0f) {
                val barHeight = if (isActive) 3.5.dp else 2.5.dp
                val trackTint = when {
                    isSelected -> selectAccent.copy(alpha = 0.90f)
                    isActive -> MaterialTheme.colorScheme.secondary
                    resumeFraction >= 0.85f -> RestoreEmerald.copy(alpha = 0.80f)
                    else -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.78f)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(resumeFraction)
                            .height(barHeight)
                            .background(trackTint)
                    )
                }
            }
        }
    }
}
