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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.mariaplayer.R
import ir.mariaplayer.art.AlbumArtCache
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.LocalStrings

private val FavoriteRose = Color(0xFFFF3366)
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
        else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f)
    }
    val targetBorder = when {
        isSelected -> selectAccent
        isActive -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.88f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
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
                else -> 1.dp
            },
            color = borderColor,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                // Layer 1: Left-aligned, height-fitted faded album art background
                if (showAlbumArt) {
                    val bmp = art
                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = AbsoluteAlignment.CenterLeft,
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alpha = if (isDark) 0.36f else 0.26f,
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(108.dp)
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                0.0f to Color.Black,
                                                0.45f to Color.Black.copy(alpha = 0.72f),
                                                0.85f to Color.Black.copy(alpha = 0.16f),
                                                1.0f to Color.Transparent,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    },
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(88.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary.copy(
                                                    alpha = if (isDark) 0.14f else 0.09f
                                                ),
                                                Color.Transparent,
                                            )
                                        )
                                    ),
                                contentAlignment = AbsoluteAlignment.CenterLeft,
                            ) {
                                Text(
                                    text = title.take(1).uppercase().ifBlank { "♪" },
                                    color = MaterialTheme.colorScheme.primary.copy(
                                        alpha = if (isDark) 0.16f else 0.11f
                                    ),
                                    fontWeight = FontWeight.Black,
                                    fontSize = 34.sp,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        }
                    }
                }

                // Layer 2: Large stylish background-style Heart & Trash buttons (zero width impact on text)
                if (!selectionMode) {
                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Row(
                            modifier = Modifier.padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (restoreMode) {
                                if (onRestoreClick != null) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .clickable { onRestoreClick() }
                                            .testTag("track_restore_$tagKey"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(RestoreEmerald.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_restore),
                                                contentDescription = strings.swipeRestoreLabel,
                                                tint = RestoreEmerald.copy(alpha = 0.72f),
                                                modifier = Modifier.size(27.dp),
                                            )
                                        }
                                    }
                                }
                                if (onDeleteClick != null) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .clickable { onDeleteClick() }
                                            .testTag("track_delete_$tagKey"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_delete),
                                                contentDescription = if (deleteIsPermanent) {
                                                    strings.swipeDeleteForeverLabel
                                                } else {
                                                    strings.swipeTrashLabel
                                                },
                                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.64f),
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(46.dp)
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
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isFavorite) {
                                                    FavoriteRose.copy(alpha = if (isDark) 0.14f else 0.10f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface.copy(
                                                        alpha = if (isDark) 0.05f else 0.04f
                                                    )
                                                }
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                if (isFavorite) R.drawable.ic_favorite_filled
                                                else R.drawable.ic_favorite_border
                                            ),
                                            contentDescription = if (isFavorite) {
                                                strings.swipeDislikeLabel
                                            } else {
                                                strings.swipeFavoriteLabel
                                            },
                                            tint = if (isFavorite) {
                                                FavoriteRose.copy(alpha = 0.72f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
                                            },
                                            modifier = Modifier
                                                .size(27.dp)
                                                .scale(favScale),
                                        )
                                    }
                                }
                                if (onDeleteClick != null) {
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .clickable { onDeleteClick() }
                                            .testTag("track_delete_$tagKey"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    MaterialTheme.colorScheme.error.copy(
                                                        alpha = if (isDark) 0.08f else 0.05f
                                                    )
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_delete),
                                                contentDescription = strings.swipeTrashLabel,
                                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.40f),
                                                modifier = Modifier.size(26.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Layer 3: Full-width non-wrapping text content (no clickable modifier so Layer 2 buttons remain tappable)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selectionMode) {
                        Box(
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) selectAccent
                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (isSelected) selectAccent else selectAccent.copy(alpha = 0.78f),
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    } else if (isActive) {
                        Box(
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                ),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }

                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            color = when {
                                isSelected -> if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)
                                isActive -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isSelected || isActive) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle.isNotBlank() || (resumeFraction > 0f && !isActive)) {
                            Spacer(Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        color = when {
                                            isSelected -> (if (isDark) Color(0xFFDCEBFF) else Color(0xFF1E3A8A)).copy(alpha = 0.82f)
                                            isActive -> MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                                if (resumeFraction > 0f && !isActive) {
                                    val resumeColor = if (resumeFraction >= 0.85f) {
                                        RestoreEmerald
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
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
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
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
