package ir.mariaplayer.playback

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.data.ResumeState
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.NetworkStatus
import ir.mariaplayer.util.PlaybackDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * SSOT for playback state and transport actions.
 * 1 listener + 1 poller + 1 StateFlow across the entire application.
 */
data class PlaybackSnapshot(
    val trackId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val hasPrev: Boolean = false,
    val hasNext: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_ALL,
    val playbackSpeed: Float = 1.0f,
    val abStartMs: Long? = null,
    val abEndMs: Long? = null,
    val sleepRemainingMs: Long? = null,
    val sleepEndOfTrack: Boolean = false,
)

enum class PlaybackNotice {
    OFFLINE_STREAM,
}

val LocalPlaybackRepository = compositionLocalOf<PlaybackRepository?> { null }

@OptIn(UnstableApi::class)
class PlaybackRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<PlaybackNotice>(extraBufferCapacity = 4)
    val notices: SharedFlow<PlaybackNotice> = _notices.asSharedFlow()

    private var controller: MediaController? = null
    private var listener: Player.Listener? = null
    private var pollerJob: Job? = null
    private var prevTrackId: Long? = null
    private var prevPositionMs: Long = 0L

    private var pendingResumeTrackId: Long? = null
    private var pendingResumePosMs: Long = 0L
    private var pendingResumeUntilMs: Long = 0L

    private var lastSavedTickTrackId: Long? = null
    private var lastSavedTickPosMs: Long = 0L
    private var lastSavedTickElapsedMs: Long = 0L

    private var abStartMs: Long? = null
    private var abEndMs: Long? = null
    private var sleepDeadlineMs: Long? = null
    private var sleepEndOfTrack: Boolean = false
    private var restoredVolumeAfterFade = true

    private var playSessionTrackId: Long? = null
    private var playSessionTrackDurMs: Long = 0L
    private var playSessionCounted: Boolean = false
    private var playSessionActiveMs: Long = 0L
    private var lastTickClockMs: Long = 0L

    fun bind(newController: MediaController) {
        if (controller === newController) return
        unbind()
        controller = newController
        prevTrackId = newController.currentMediaItem?.mediaId?.toLongOrNull()
        prevPositionMs = newController.currentPosition

        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val c = controller ?: return
                prevPositionMs = c.currentPosition
                lastTickClockMs = if (isPlaying) SystemClock.elapsedRealtime() else 0L
                updateSnapshot(c)
                persistPause(c)
            }

            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                controller?.let { updateSnapshot(it) }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val c = controller ?: return
                abStartMs = null
                abEndMs = null
                if (sleepEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    sleepEndOfTrack = false
                    c.pause()
                }
                handleTransition(c, reason)
                updateSnapshot(c)
            }

            override fun onPlaybackStateChanged(state: Int) {
                val c = controller ?: return
                handleState(c, state)
                updateSnapshot(c)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                val oldId = oldPosition.mediaItem?.mediaId?.toLongOrNull()
                val newId = newPosition.mediaItem?.mediaId?.toLongOrNull()
                if (oldId != null && oldId != newId && oldPosition.positionMs > 1_000L) {
                    saveScope.launch {
                        PlaybackPrefs.savePosition(context, oldId, oldPosition.positionMs)
                    }
                }
                controller?.let {
                    prevPositionMs = it.currentPosition
                    updateSnapshot(it)
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                val c = controller ?: return
                if (c.mediaItemCount == 0) {
                    abStartMs = null
                    abEndMs = null
                    prevTrackId = null
                    pendingResumeTrackId = null
                }
                updateSnapshot(c)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                controller?.let { updateSnapshot(it) }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                controller?.let { updateSnapshot(it) }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                controller?.let { updateSnapshot(it) }
            }
        }
        newController.addListener(l)
        PlaybackDiagnostics.listenerRegistrations.incrementAndGet()
        listener = l

        pollerJob = scope.launch {
            while (isActive) {
                val interval = if (abStartMs != null && abEndMs != null) 160L else 450L
                delay(interval)
                val c = controller ?: continue
                if (c.playbackState == Player.STATE_ENDED) continue

                val pos = c.currentPosition.coerceAtLeast(0L)
                prevPositionMs = pos

                val a = abStartMs
                val b = abEndMs
                if (a != null && b != null && b > a + 300L && pos >= b) {
                    c.seekTo(a)
                }

                val deadline = sleepDeadlineMs
                if (deadline != null) {
                    val remaining = deadline - SystemClock.elapsedRealtime()
                    if (remaining <= 0L) {
                        sleepDeadlineMs = null
                        c.pause()
                        c.volume = 1f
                        restoredVolumeAfterFade = true
                    } else if (remaining < 8_000L && c.isPlaying) {
                        restoredVolumeAfterFade = false
                        c.volume = (remaining / 8_000f).coerceIn(0.08f, 1f)
                    }
                } else if (!restoredVolumeAfterFade) {
                    c.volume = 1f
                    restoredVolumeAfterFade = true
                }

                PlaybackDiagnostics.pollerTicks.incrementAndGet()
                trackPlayProgress(c)
                updateSnapshot(c)
                persistTick(c)
            }
        }

        updateSnapshot(newController)
    }

    fun unbind() {
        val l = listener ?: return
        controller?.removeListener(l)
        PlaybackDiagnostics.listenerRemovals.incrementAndGet()
        listener = null
        pollerJob?.cancel()
        pollerJob = null
        val c = controller
        controller = null
        if (c != null) {
            val tid = c.currentMediaItem?.mediaId?.toLongOrNull()
            if (tid != null) {
                val pos = c.currentPosition
                saveScope.launch(NonCancellable) {
                    PlaybackPrefs.save(context, tid, pos)
                    if (pos > 1_000L) PlaybackPrefs.savePosition(context, tid, pos)
                }
            }
        }
    }

    fun dispose() {
        unbind()
        saveScope.cancel()
        scope.cancel()
    }

    suspend fun readLastSession(): ResumeState = PlaybackPrefs.read(context)

    suspend fun readSavedModes(): ir.mariaplayer.data.PlaybackModes = PlaybackPrefs.readModes(context)

    private fun canStreamUri(uri: String?): Boolean {
        if (!NetworkStatus.isRemoteHttpUri(uri)) return true
        if (NetworkStatus.isNetworkAvailable(context)) return true
        _notices.tryEmit(PlaybackNotice.OFFLINE_STREAM)
        return false
    }

    private suspend fun canReachStreamUri(uri: String?): Boolean {
        if (!NetworkStatus.isRemoteHttpUri(uri)) return true
        if (NetworkStatus.canReachRemoteUri(context, uri)) return true
        _notices.tryEmit(PlaybackNotice.OFFLINE_STREAM)
        return false
    }

    fun seedInitialQueueIfEmpty(
        tracks: List<Track>,
        startIndex: Int,
        startPositionMs: Long,
        shuffleEnabled: Boolean = false,
        repeatMode: Int = Player.REPEAT_MODE_ALL,
    ) {
        val c = controller ?: return
        if (c.mediaItemCount > 0 || tracks.isEmpty() || startIndex !in tracks.indices) return
        val target = tracks[startIndex]
        val safePos = sanitizeResumePosition(startPositionMs, target.durationMs)
        pendingResumeTrackId = target.id
        pendingResumePosMs = safePos
        pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L
        c.setMediaItems(tracks.map(::toMediaItem), startIndex, safePos)
        c.shuffleModeEnabled = shuffleEnabled
        c.repeatMode = repeatMode
        if (!NetworkStatus.isRemoteHttpUri(target.contentUri)) {
            c.prepare()
        }
    }

    fun playOrToggleTrack(tracks: List<Track>, clickedTrack: Track) {
        val c = controller ?: return
        val currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (currentId == clickedTrack.id && c.mediaItemCount > 0) {
            val targetIdx = tracks.indexOfFirst { it.id == clickedTrack.id }
            if (targetIdx >= 0 && !queueMatchesTracks(c, tracks)) {
                syncQueueAroundCurrent(c, tracks, targetIdx)
            }
            if (c.isPlaying) {
                c.pause()
                updateSnapshot(c)
                return
            }
            if (!canStreamUri(clickedTrack.contentUri)) return
            if (NetworkStatus.isRemoteHttpUri(clickedTrack.contentUri) && c.playbackState == Player.STATE_IDLE) {
                scope.launch {
                    val active = controller ?: return@launch
                    if (!canReachStreamUri(clickedTrack.contentUri)) return@launch
                    if (active.playbackState == Player.STATE_IDLE) active.prepare()
                    active.play()
                    updateSnapshot(active)
                }
                return
            }
            when (c.playbackState) {
                Player.STATE_ENDED -> {
                    c.seekTo(0L)
                    c.play()
                }
                Player.STATE_IDLE -> {
                    c.prepare()
                    c.play()
                }
                else -> c.play()
            }
            updateSnapshot(c)
            return
        }

        if (!canStreamUri(clickedTrack.contentUri)) return

        val idx = tracks.indexOfFirst { it.id == clickedTrack.id }
        if (idx < 0) return

        val outgoingPos = c.currentPosition.coerceAtLeast(0L)
        if (currentId != null && outgoingPos > 1_000L) {
            saveScope.launch { PlaybackPrefs.savePosition(context, currentId, outgoingPos) }
        }

        abStartMs = null
        abEndMs = null

        scope.launch {
            val saved = PlaybackPrefs.readPosition(context, clickedTrack.id) ?: 0L
            val resumePos = sanitizeResumePosition(saved, clickedTrack.durationMs)
            val currentController = controller ?: return@launch
            if (!canReachStreamUri(clickedTrack.contentUri)) return@launch
            pendingResumeTrackId = clickedTrack.id
            pendingResumePosMs = resumePos
            pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L

            currentController.setMediaItems(tracks.map(::toMediaItem), idx, resumePos)
            if (currentController.repeatMode == Player.REPEAT_MODE_OFF) {
                currentController.repeatMode = Player.REPEAT_MODE_ALL
            }
            currentController.prepare()
            currentController.play()
            updateSnapshot(currentController)
        }
    }

    fun playQueueImmediately(tracks: List<Track>, startIndex: Int = 0) {
        val c = controller ?: return
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        val first = tracks[startIndex]
        if (!canStreamUri(first.contentUri)) return
        if (NetworkStatus.isRemoteHttpUri(first.contentUri)) {
            scope.launch {
                val active = controller ?: return@launch
                if (!canReachStreamUri(first.contentUri)) return@launch
                startImmediateQueue(active, tracks, startIndex)
            }
            return
        }
        startImmediateQueue(c, tracks, startIndex)
    }

    private fun startImmediateQueue(c: MediaController, tracks: List<Track>, startIndex: Int) {
        val first = tracks[startIndex]
        abStartMs = null
        abEndMs = null
        pendingResumeTrackId = first.id
        pendingResumePosMs = 0L
        pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L
        c.shuffleModeEnabled = false
        c.setMediaItems(tracks.map(::toMediaItem), startIndex, 0L)
        c.repeatMode = Player.REPEAT_MODE_ALL
        c.prepare()
        c.play()
        updateSnapshot(c)
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
            updateSnapshot(c)
            return
        }
        val curUri = c.currentMediaItem?.localConfiguration?.uri?.toString()
        if (!canStreamUri(curUri)) return
        if (NetworkStatus.isRemoteHttpUri(curUri) && c.playbackState == Player.STATE_IDLE) {
            scope.launch {
                val active = controller ?: return@launch
                if (!canReachStreamUri(curUri)) return@launch
                if (active.playbackState == Player.STATE_IDLE) active.prepare()
                active.play()
                updateSnapshot(active)
            }
            return
        }
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
        updateSnapshot(c)
    }

    fun seekTo(posMs: Long) {
        val c = controller ?: return
        val maxPos = if (c.duration > 0L) c.duration else Long.MAX_VALUE
        c.seekTo(posMs.coerceIn(0L, maxPos))
        updateSnapshot(c)
    }

    fun seekRelative(deltaMs: Long) {
        val c = controller ?: return
        val target = (c.currentPosition + deltaMs).coerceAtLeast(0L)
        val clamped = if (c.duration > 0L) target.coerceAtMost(c.duration) else target
        c.seekTo(clamped)
        updateSnapshot(c)
    }

    fun skipNext() {
        val c = controller ?: return
        if (!c.hasNextMediaItem()) return
        val nextIdx = c.nextMediaItemIndex
        val nextUri = if (nextIdx in 0 until c.mediaItemCount) {
            c.getMediaItemAt(nextIdx).localConfiguration?.uri?.toString()
        } else null
        if (!canStreamUri(nextUri)) {
            if (c.isPlaying) c.pause()
            updateSnapshot(c)
            return
        }
        if (NetworkStatus.isRemoteHttpUri(nextUri)) {
            scope.launch {
                val active = controller ?: return@launch
                if (!canReachStreamUri(nextUri)) {
                    if (active.isPlaying) active.pause()
                    updateSnapshot(active)
                    return@launch
                }
                if (active.hasNextMediaItem()) active.seekToNextMediaItem()
            }
            return
        }
        c.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val c = controller ?: return
        if (!c.hasPreviousMediaItem()) return
        val prevIdx = c.previousMediaItemIndex
        val prevUri = if (prevIdx in 0 until c.mediaItemCount) {
            c.getMediaItemAt(prevIdx).localConfiguration?.uri?.toString()
        } else null
        if (!canStreamUri(prevUri)) {
            if (c.isPlaying) c.pause()
            updateSnapshot(c)
            return
        }
        if (NetworkStatus.isRemoteHttpUri(prevUri)) {
            scope.launch {
                val active = controller ?: return@launch
                if (!canReachStreamUri(prevUri)) {
                    if (active.isPlaying) active.pause()
                    updateSnapshot(active)
                    return@launch
                }
                if (active.hasPreviousMediaItem()) active.seekToPreviousMediaItem()
            }
            return
        }
        c.seekToPreviousMediaItem()
    }

    /**
     * Removes any queued items matching [trackIds]. If the currently active item is among them,
     * immediately advances to the next surviving item (or stops if none remain).
     * When [preferredQueue] is supplied and contains the removed active item, aligns the queue
     * to [preferredQueue] first so playback stays within the user's current playlist.
     * Returns true if at least one track remains in the queue.
     */
    fun removeTracksFromQueueAndAdvance(
        trackIds: Set<Long>,
        preferredQueue: List<Track>? = null,
    ): Boolean {
        val c = controller ?: return false
        if (trackIds.isEmpty()) return c.mediaItemCount > 0
        val curId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (curId != null &&
            curId in trackIds &&
            preferredQueue != null &&
            !queueMatchesTracks(c, preferredQueue)
        ) {
            val idx = preferredQueue.indexOfFirst { it.id == curId }
            if (idx >= 0) {
                syncQueueAroundCurrent(c, preferredQueue, idx)
            }
        }
        val result = PlayerQueueUtils.removeMatchingAndAdvance(c) { item ->
            val id = item.mediaId.toLongOrNull()
            id != null && id in trackIds
        }
        if (result.currentWasRemoved || !result.hasRemaining) {
            abStartMs = null
            abEndMs = null
            prevTrackId = null
            pendingResumeTrackId = null
        }
        if (result.removedCount > 0) {
            val nextTid = c.currentMediaItem?.mediaId?.toLongOrNull()
            saveScope.launch {
                if (!result.hasRemaining) {
                    PlaybackPrefs.clearSessionIfMatches(context, trackIds)
                } else if (result.currentWasRemoved && nextTid != null) {
                    PlaybackPrefs.save(context, nextTid, 0L)
                }
            }
        }
        updateSnapshot(c)
        return result.hasRemaining
    }

    fun clearEphemeralStateForTracks(trackIds: Set<Long>) {
        if (trackIds.isEmpty()) return
        val curTid = controller?.currentMediaItem?.mediaId?.toLongOrNull()
        if ((curTid != null && curTid in trackIds) ||
            (prevTrackId != null && prevTrackId in trackIds) ||
            (pendingResumeTrackId != null && pendingResumeTrackId in trackIds)
        ) {
            abStartMs = null
            abEndMs = null
            prevTrackId = null
            pendingResumeTrackId = null
        }
        controller?.let { updateSnapshot(it) }
    }

    fun toggleShuffle(visibleTracks: List<Track> = emptyList()) {
        val c = controller ?: return
        if (c.mediaItemCount == 0 && visibleTracks.isNotEmpty()) {
            val first = visibleTracks.first()
            if (!canStreamUri(first.contentUri)) return
            if (NetworkStatus.isRemoteHttpUri(first.contentUri)) {
                scope.launch {
                    val active = controller ?: return@launch
                    if (!canReachStreamUri(first.contentUri)) return@launch
                    if (active.mediaItemCount == 0) {
                        active.setMediaItems(visibleTracks.map(::toMediaItem), 0, 0L)
                        active.repeatMode = Player.REPEAT_MODE_ALL
                        active.prepare()
                        active.shuffleModeEnabled = true
                        active.play()
                        val shuf = active.shuffleModeEnabled
                        val rep = active.repeatMode
                        saveScope.launch { PlaybackPrefs.saveModes(context, shuf, rep) }
                        updateSnapshot(active)
                    }
                }
                return
            }
            c.setMediaItems(visibleTracks.map(::toMediaItem), 0, 0L)
            c.repeatMode = Player.REPEAT_MODE_ALL
            c.prepare()
            c.shuffleModeEnabled = true
            c.play()
        } else {
            c.shuffleModeEnabled = !c.shuffleModeEnabled
        }
        val shuf = c.shuffleModeEnabled
        val rep = c.repeatMode
        saveScope.launch { PlaybackPrefs.saveModes(context, shuf, rep) }
        updateSnapshot(c)
    }

    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
        val shuf = c.shuffleModeEnabled
        val rep = c.repeatMode
        saveScope.launch { PlaybackPrefs.saveModes(context, shuf, rep) }
        updateSnapshot(c)
    }

    fun setPlaybackSpeed(speed: Float) {
        val c = controller ?: return
        val clamped = speed.coerceIn(0.5f, 2.25f)
        c.setPlaybackParameters(PlaybackParameters(clamped))
        updateSnapshot(c)
    }

    fun toggleAbLoopPoint() {
        val c = controller ?: return
        val pos = c.currentPosition.coerceAtLeast(0L)
        when {
            abStartMs == null -> {
                abStartMs = pos
                abEndMs = null
            }
            abEndMs == null -> {
                val a = abStartMs!!
                if (pos > a + 500L) {
                    abEndMs = pos
                    c.seekTo(a)
                } else {
                    abStartMs = pos
                }
            }
            else -> {
                abStartMs = null
                abEndMs = null
            }
        }
        updateSnapshot(c)
    }

    fun clearAbLoop() {
        abStartMs = null
        abEndMs = null
        controller?.let { updateSnapshot(it) }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepEndOfTrack = false
        if (minutes == null || minutes <= 0) {
            sleepDeadlineMs = null
            controller?.volume = 1f
            restoredVolumeAfterFade = true
        } else {
            sleepDeadlineMs = SystemClock.elapsedRealtime() + minutes * 60_000L
        }
        controller?.let { updateSnapshot(it) }
    }

    fun setSleepEndOfTrack(enabled: Boolean) {
        sleepDeadlineMs = null
        sleepEndOfTrack = enabled
        controller?.volume = 1f
        restoredVolumeAfterFade = true
        controller?.let { updateSnapshot(it) }
    }

    private fun updateSnapshot(c: MediaController) {
        val remainingSleep = sleepDeadlineMs?.let { max(0L, it - SystemClock.elapsedRealtime()) }
        val metaDuration = c.currentMediaItem?.mediaMetadata?.extras?.getLong("durationMs") ?: 0L
        val resolvedDuration = c.duration.takeIf { it > 0L } ?: metaDuration
        _state.value = PlaybackSnapshot(
            trackId = c.currentMediaItem?.mediaId?.toLongOrNull(),
            title = c.mediaMetadata.title?.toString() ?: "",
            artist = c.mediaMetadata.artist?.toString() ?: "",
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING && c.playWhenReady,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = resolvedDuration.coerceAtLeast(0L),
            hasPrev = c.hasPreviousMediaItem(),
            hasNext = c.hasNextMediaItem(),
            shuffleEnabled = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            playbackSpeed = c.playbackParameters.speed,
            abStartMs = abStartMs,
            abEndMs = abEndMs,
            sleepRemainingMs = remainingSleep,
            sleepEndOfTrack = sleepEndOfTrack,
        )
    }

    private fun isResumeSeekPending(trackId: Long): Boolean =
        pendingResumeTrackId == trackId && SystemClock.elapsedRealtime() < pendingResumeUntilMs

    private fun persistTick(c: MediaController) {
        if (!c.isPlaying) return
        val tid = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (isResumeSeekPending(tid)) return
        val pos = c.currentPosition
        if (pos <= 1_000L) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSavedTickElapsedMs < 8_000L) return
        if (tid == lastSavedTickTrackId && abs(pos - lastSavedTickPosMs) < 3_000L) return
        lastSavedTickElapsedMs = now
        lastSavedTickTrackId = tid
        lastSavedTickPosMs = pos
        saveScope.launch { PlaybackPrefs.savePosition(context, tid, pos) }
    }

    private fun persistPause(c: MediaController) {
        val tid = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (isResumeSeekPending(tid)) return
        val pos = c.currentPosition
        lastSavedTickTrackId = tid
        lastSavedTickPosMs = pos
        lastSavedTickElapsedMs = SystemClock.elapsedRealtime()
        saveScope.launch {
            PlaybackPrefs.save(context, tid, pos)
            if (pos > 1_000L) PlaybackPrefs.savePosition(context, tid, pos)
        }
    }

    private fun handleTransition(c: MediaController, reason: Int) {
        PlaybackDiagnostics.transitionHandles.incrementAndGet()
        val oldId = prevTrackId
        val oldPos = prevPositionMs
        when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> {
                if (oldId != null) {
                    if (!playSessionCounted || playSessionTrackId != oldId) {
                        playSessionTrackId = oldId
                        playSessionCounted = true
                        saveScope.launch { PlaybackPrefs.recordPlay(context, oldId) }
                    }
                    saveScope.launch { PlaybackPrefs.clearPosition(context, oldId) }
                }
                c.currentMediaItem?.mediaId?.toLongOrNull()?.let { freshId ->
                    saveScope.launch { PlaybackPrefs.save(context, freshId, 0L) }
                }
            }
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> {
                if (oldId != null) {
                    val dur = if (playSessionTrackId == oldId) playSessionTrackDurMs else 0L
                    if (playSessionTrackId == oldId && !playSessionCounted && playSessionActiveMs in 1_200L..15_000L && (dur <= 0L || dur > 25_000L)) {
                        saveScope.launch { PlaybackPrefs.recordSkip(context, oldId) }
                    }
                    if (oldPos > 1_000L) {
                        saveScope.launch { PlaybackPrefs.savePosition(context, oldId, oldPos) }
                    }
                }
            }
        }
        val newId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (newId != oldId) {
            playSessionTrackId = newId
            playSessionTrackDurMs = c.currentMediaItem?.mediaMetadata?.extras?.getLong("durationMs") ?: 0L
            playSessionCounted = false
            playSessionActiveMs = 0L
            lastTickClockMs = if (c.isPlaying) SystemClock.elapsedRealtime() else 0L
        }
        val metaDur = c.currentMediaItem?.mediaMetadata?.extras?.getLong("durationMs") ?: 0L
        val curDur = c.duration.coerceAtLeast(0L)
        if (newId != null && newId != oldId && !isResumeSeekPending(newId)) {
            scope.launch {
                val saved = PlaybackPrefs.readPosition(context, newId)
                val active = controller ?: return@launch
                val dur = max(max(active.duration.coerceAtLeast(0L), curDur), metaDur)
                val targetPos = sanitizeResumePosition(saved ?: 0L, dur)
                if (targetPos > 1_000L && active.currentMediaItem?.mediaId?.toLongOrNull() == newId) {
                    pendingResumeTrackId = newId
                    pendingResumePosMs = targetPos
                    pendingResumeUntilMs = SystemClock.elapsedRealtime() + 1_500L
                    active.seekTo(targetPos)
                }
            }
        }
        prevTrackId = newId
        prevPositionMs = c.currentPosition
    }

    private fun handleState(c: MediaController, state: Int) {
        PlaybackDiagnostics.stateHandles.incrementAndGet()
        val tid = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        when (state) {
            Player.STATE_READY -> {
                if (pendingResumeTrackId == tid) {
                    val target = pendingResumePosMs
                    if (target > 1_000L && abs(c.currentPosition - target) > 2_000L) {
                        c.seekTo(target)
                    }
                    pendingResumeTrackId = null
                    pendingResumeUntilMs = 0L
                }
                val pos = c.currentPosition.coerceAtLeast(0L)
                prevPositionMs = pos
                saveScope.launch {
                    PlaybackPrefs.save(context, tid, pos)
                    if (pos > 1_000L) {
                        PlaybackPrefs.savePosition(context, tid, pos)
                    }
                }
            }
            Player.STATE_ENDED -> {
                prevPositionMs = 0L
                if (!playSessionCounted || playSessionTrackId != tid) {
                    playSessionTrackId = tid
                    playSessionCounted = true
                    saveScope.launch { PlaybackPrefs.recordPlay(context, tid) }
                }
                saveScope.launch {
                    PlaybackPrefs.clearPosition(context, tid)
                    PlaybackPrefs.save(context, tid, 0L)
                }
            }
        }
    }

    private fun trackPlayProgress(c: MediaController) {
        if (!c.isPlaying) {
            lastTickClockMs = 0L
            return
        }
        val tid = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (isResumeSeekPending(tid)) return
        val now = SystemClock.elapsedRealtime()
        val dur = c.duration.coerceAtLeast(0L)
        if (playSessionTrackId != tid) {
            playSessionTrackId = tid
            playSessionTrackDurMs = dur
            playSessionCounted = false
            playSessionActiveMs = 0L
            lastTickClockMs = now
            return
        }
        if (dur > 0L) playSessionTrackDurMs = dur
        if (lastTickClockMs > 0L) {
            playSessionActiveMs += (now - lastTickClockMs).coerceIn(0L, 2_000L)
        }
        lastTickClockMs = now
        if (!playSessionCounted) {
            val thresholdMs = if (dur in 1L..20_000L) (dur / 3L).coerceAtLeast(2_500L) else 6_000L
            if (playSessionActiveMs >= thresholdMs) {
                playSessionCounted = true
                saveScope.launch { PlaybackPrefs.recordPlay(context, tid) }
            }
        }
    }

    private fun sanitizeResumePosition(posMs: Long, durationMs: Long): Long {
        if (posMs <= 1_000L) return 0L
        if (durationMs > 6_000L && posMs >= durationMs - 2_000L) return 0L
        return min(posMs, if (durationMs > 0L) durationMs else posMs)
    }

    private fun queueMatchesTracks(c: MediaController, tracks: List<Track>): Boolean {
        if (c.mediaItemCount != tracks.size) return false
        for (i in tracks.indices) {
            if (c.getMediaItemAt(i).mediaId.toLongOrNull() != tracks[i].id) return false
        }
        return true
    }

    private fun syncQueueAroundCurrent(c: MediaController, tracks: List<Track>, targetIdx: Int) {
        if (targetIdx !in tracks.indices) return
        val curIdx = c.currentMediaItemIndex
        if (curIdx !in 0 until c.mediaItemCount) return
        if (c.getMediaItemAt(curIdx).mediaId.toLongOrNull() != tracks[targetIdx].id) return
        if (curIdx + 1 < c.mediaItemCount) {
            c.removeMediaItems(curIdx + 1, c.mediaItemCount)
        }
        if (curIdx > 0) {
            c.removeMediaItems(0, curIdx)
        }
        if (targetIdx > 0) {
            c.addMediaItems(0, tracks.subList(0, targetIdx).map(::toMediaItem))
        }
        if (targetIdx + 1 < tracks.size) {
            c.addMediaItems(targetIdx + 1, tracks.subList(targetIdx + 1, tracks.size).map(::toMediaItem))
        }
    }

    private fun toMediaItem(t: Track): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(t.id.toString())
            .setUri(t.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album)
                    .setExtras(Bundle().apply {
                        putString("filename", t.filename)
                        putString("folder", t.folder)
                        putLong("durationMs", t.durationMs)
                    })
                    .build()
            )
        val cleanUri = t.contentUri.substringBefore('?').lowercase()
        if (t.mimeType.equals(MimeTypes.APPLICATION_M3U8, ignoreCase = true) ||
            cleanUri.endsWith(".m3u8")
        ) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        return builder.build()
    }
}

@Composable
fun rememberPlayingTrackId(): Long? {
    val repo = LocalPlaybackRepository.current ?: return null
    val snap by repo.state.collectAsState()
    return snap.trackId
}

@Composable
fun rememberPlaybackRepository(controller: MediaController?): PlaybackRepository {
    val context = LocalContext.current
    val repository = remember { PlaybackRepository(context) }
    DisposableEffect(controller) {
        if (controller != null) repository.bind(controller)
        onDispose { repository.unbind() }
    }
    DisposableEffect(Unit) {
        onDispose { repository.dispose() }
    }
    return repository
}
