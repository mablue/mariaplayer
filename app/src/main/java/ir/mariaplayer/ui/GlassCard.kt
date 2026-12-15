package ir.mariaplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.mariaplayer.data.Track

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val resolvedColor = if (containerColor == Color.Unspecified) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        containerColor
    }
    val resolvedBorder = if (borderColor == Color.Unspecified) {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    } else {
        borderColor
    }
    val shape = MaterialTheme.shapes.large
    val base = modifier
        .fillMaxWidth()
        .clip(shape)
    val clickable = when {
        onClick != null && onLongClick != null ->
            base.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        onClick != null -> base.clickable(onClick = onClick)
        else -> base
    }
    Surface(
        shape = shape,
        color = resolvedColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(borderWidth, resolvedBorder),
        modifier = clickable,
    ) {
        Box { content() }
    }
}

@Composable
fun GlassTrackRow(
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
    durationText: String? = null,
    wrapText: Boolean = false,
) {
    TrackSwipeRow(
        title = title,
        subtitle = subtitle,
        isFavorite = isFavorite,
        onFavClick = onFavClick,
        onDeleteClick = onDeleteClick,
        onClick = onClick,
        onLongClick = onLongClick,
        isActive = isActive,
        isPlaying = isPlaying,
        isSelected = isSelected,
        selectionMode = selectionMode,
        track = track,
        showAlbumArt = showAlbumArt,
        savedPositionMs = savedPositionMs,
        restoreMode = restoreMode,
        onRestoreClick = onRestoreClick,
        deleteIsPermanent = deleteIsPermanent,
        onFavLongClick = onFavLongClick,
        durationText = durationText,
        wrapText = wrapText,
    )
}
