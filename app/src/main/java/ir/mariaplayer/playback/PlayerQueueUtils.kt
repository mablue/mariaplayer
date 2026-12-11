package ir.mariaplayer.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

data class QueueRemovalResult(
    val removedCount: Int,
    val currentWasRemoved: Boolean,
    val hasRemaining: Boolean,
)

object PlayerQueueUtils {
    /**
     * Removes every queued item matching [match] from [player].
     * If the currently active item is removed, seamlessly advances to the next surviving item
     * (or stops and clears the queue if no items remain).
     */
    fun removeMatchingAndAdvance(
        player: Player,
        match: (MediaItem) -> Boolean,
    ): QueueRemovalResult {
        val count = player.mediaItemCount
        if (count == 0) {
            return QueueRemovalResult(
                removedCount = 0,
                currentWasRemoved = false,
                hasRemaining = false,
            )
        }

        val matchingIndices = ArrayList<Int>()
        for (i in 0 until count) {
            if (match(player.getMediaItemAt(i))) {
                matchingIndices.add(i)
            }
        }
        if (matchingIndices.isEmpty()) {
            return QueueRemovalResult(
                removedCount = 0,
                currentWasRemoved = false,
                hasRemaining = true,
            )
        }

        val matchSet = matchingIndices.toHashSet()
        val curIdx = player.currentMediaItemIndex
        val curItem = player.currentMediaItem
        val curMatched = (curIdx in matchSet) || (curItem != null && match(curItem))
        val survivingCount = count - matchingIndices.size

        if (survivingCount <= 0) {
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
            return QueueRemovalResult(
                removedCount = matchingIndices.size,
                currentWasRemoved = curMatched,
                hasRemaining = false,
            )
        }

        if (curMatched) {
            val wasPlaying = player.isPlaying ||
                (player.playWhenReady && player.playbackState != Player.STATE_ENDED)

            val playerNext = player.nextMediaItemIndex
            val nextIdxAfter = ((curIdx + 1) until count).firstOrNull { it !in matchSet }
            val nextIdxWrap = (0 until curIdx).firstOrNull { it !in matchSet }
            val targetOriginalIdx = when {
                playerNext != C.INDEX_UNSET && playerNext !in matchSet -> playerNext
                nextIdxAfter != null -> nextIdxAfter
                else -> nextIdxWrap
            }

            if (targetOriginalIdx != null) {
                player.seekTo(targetOriginalIdx, 0L)
            }
            for (i in matchingIndices.indices.reversed()) {
                player.removeMediaItem(matchingIndices[i])
            }
            val shouldContinuePlaying = targetOriginalIdx != null &&
                (nextIdxAfter != null ||
                    (playerNext != C.INDEX_UNSET && playerNext !in matchSet) ||
                    player.repeatMode == Player.REPEAT_MODE_ALL)
            if (shouldContinuePlaying) {
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                if (wasPlaying) player.play()
            } else {
                player.pause()
            }
        } else {
            for (i in matchingIndices.indices.reversed()) {
                player.removeMediaItem(matchingIndices[i])
            }
        }

        return QueueRemovalResult(
            removedCount = matchingIndices.size,
            currentWasRemoved = curMatched,
            hasRemaining = player.mediaItemCount > 0,
        )
    }
}
