package ir.mariaplayer.playback

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import ir.mariaplayer.audio.AudioProfile
import ir.mariaplayer.audio.FlowMode
import ir.mariaplayer.audio.FlowQueueBuilder
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.data.ResumeState
import ir.mariaplayer.data.Track
import ir.mariaplayer.util.PlaybackDiagnostics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    val activeFlowMode: FlowMode? = null,
)

val LocalPlaybackRepository = compositionLocalOf<PlaybackRepository?> { null }

class PlaybackRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var listener: Player.Listener? = null
    private var pollerJob: Job? = null
    private var prevTrackId: Long? = null
    private var prevPositionMs: Long = 0L

    // Guard against STATE_READY / poller overwriting saved resume position while seeking
    private var pendingResumeTrackId: Long? = null
    private var pendingResumePosMs: Long = 0L
    private var pendingResumeUntilMs: Long = 0L

    // Pro features state (SSOT)
    private var abStartMs: Long? = null
    private var abEndMs: Long? = null
    private var sleepDeadlineMs: Long? = null
    private var sleepEndOfTrack: Boolean = false
    private var activeFlowMode: FlowMode? = null
    private var restoredVolumeAfterFade = true
    private var skipIntroEnabled: Boolean = false
    private var introEndByTrackId: Map<Long, Long> = emptyMap()

    fun configureIntroSkip(enabled: Boolean, profiles: Map<Long, AudioProfile>) {
        skipIntroEnabled = enabled
        introEndByTrackId = profiles.mapValues { it.value.introEndMs }.filterValues { it >= 2_500L }
    }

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
                    scope.launch {
                        PlaybackPrefs.savePosition(context, oldId, oldPosition.positionMs)
                    }
                }
                controller?.let {
                    prevPositionMs = it.currentPosition
                    updateSnapshot(it)
                }
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                controller?.let { updateSnapshot(it) }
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
                val interval = if (abStartMs != null && abEndMs != null) 140L else 400L
                delay(interval)
                val c = controller ?: continue
                if (c.playbackState == Player.STATE_ENDED) continue

                val pos = c.currentPosition.coerceAtLeast(0L)
                prevPositionMs = pos

                // A-B Loop enforcement
                val a = abStartMs
                val b = abEndMs
                if (a != null && b != null && b > a + 300L && pos >= b) {
                    c.seekTo(a)
                }

                // Soft-fade Sleep Timer enforcement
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

    fun seedInitialQueueIfEmpty(tracks: List<Track>, startIndex: Int, startPositionMs: Long) {
        val c = controller ?: return
        if (c.mediaItemCount > 0 || tracks.isEmpty() || startIndex !in tracks.indices) return
        val target = tracks[startIndex]
        val safePos = sanitizeResumePosition(startPositionMs, target.durationMs)
        pendingResumeTrackId = target.id
        pendingResumePosMs = safePos
        pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L
        c.setMediaItems(tracks.map(::toMediaItem), startIndex, safePos)
        c.repeatMode = Player.REPEAT_MODE_ALL
        c.prepare()
    }

    /**
     * Core SSOT track click behavior:
     * - Same loaded track: NEVER reset or seek; simply toggle play/pause.
     * - Different track: persist outgoing position, resume clicked track from saved position.
     */
    fun playOrToggleTrack(tracks: List<Track>, clickedTrack: Track) {
        val c = controller ?: return
        val currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (currentId == clickedTrack.id && c.mediaItemCount > 0) {
            when {
                c.playbackState == Player.STATE_ENDED -> {
                    c.seekTo(0L)
                    c.play()
                }
                c.playbackState == Player.STATE_IDLE -> {
                    c.prepare()
                    c.play()
                }
                c.isPlaying -> c.pause()
                else -> c.play()
            }
            updateSnapshot(c)
            return
        }

        val idx = tracks.indexOfFirst { it.id == clickedTrack.id }
        if (idx < 0) return

        // Persist outgoing track's exact position immediately before switching
        val outgoingPos = c.currentPosition.coerceAtLeast(0L)
        if (currentId != null && outgoingPos > 1_000L) {
            saveScope.launch { PlaybackPrefs.savePosition(context, currentId, outgoingPos) }
        }

        abStartMs = null
        abEndMs = null

        scope.launch {
            val saved = PlaybackPrefs.readPosition(context, clickedTrack.id) ?: 0L
            val resumePos = sanitizeResumePosition(saved, clickedTrack.durationMs)
            val effectivePos = if (resumePos == 0L && skipIntroEnabled) {
                (introEndByTrackId[clickedTrack.id] ?: 0L)
                    .coerceAtMost(max(0L, clickedTrack.durationMs - 5_000L))
            } else resumePos
            val currentController = controller ?: return@launch
            pendingResumeTrackId = clickedTrack.id
            pendingResumePosMs = effectivePos
            pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L

            currentController.setMediaItems(tracks.map(::toMediaItem), idx, effectivePos)
            if (currentController.repeatMode == Player.REPEAT_MODE_OFF) {
                currentController.repeatMode = Player.REPEAT_MODE_ALL
            }
            currentController.prepare()
            currentController.play()
            updateSnapshot(currentController)
        }
    }

    /**
     * Jumps directly to a track's detected chorus/peak hook for instant auditioning.
     */
    fun previewHook(track: Track, profile: AudioProfile?, tracks: List<Track>) {
        val c = controller ?: return
        val hookPos = (profile?.hookMs?.takeIf { it > 0L }
            ?: (track.durationMs * 35L / 100L))
            .coerceIn(0L, max(0L, track.durationMs - 5_000L))

        val currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (currentId == track.id && c.mediaItemCount > 0) {
            c.seekTo(hookPos)
            if (!c.isPlaying) c.play()
            updateSnapshot(c)
            return
        }

        val idx = tracks.indexOfFirst { it.id == track.id }
        if (idx < 0) return

        val outgoingPos = c.currentPosition.coerceAtLeast(0L)
        if (currentId != null && outgoingPos > 1_000L) {
            saveScope.launch { PlaybackPrefs.savePosition(context, currentId, outgoingPos) }
        }

        pendingResumeTrackId = track.id
        pendingResumePosMs = hookPos
        pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L
        abStartMs = null
        abEndMs = null

        c.setMediaItems(tracks.map(::toMediaItem), idx, hookPos)
        c.prepare()
        c.play()
        updateSnapshot(c)
    }

    /**
     * Reorders queue seamlessly around the active track using BPM + Energy continuity.
     */
    fun applySmartFlow(
        tracks: List<Track>,
        profiles: Map<Long, AudioProfile>,
        mode: FlowMode,
    ): List<Track> {
        if (tracks.isEmpty()) return tracks
        val c = controller
        val currentId = c?.currentMediaItem?.mediaId?.toLongOrNull()
        val ordered = FlowQueueBuilder.buildFlow(tracks, profiles, mode, anchorTrackId = currentId)
        activeFlowMode = mode
        if (c == null) return ordered

        if (currentId != null && ordered.firstOrNull()?.id == currentId && c.mediaItemCount > 0) {
            // Keep currently playing item untouched so playback doesn't stutter or reset!
            val curIdx = c.currentMediaItemIndex
            if (curIdx > 0) c.removeMediaItems(0, curIdx)
            if (c.mediaItemCount > 1) c.removeMediaItems(1, c.mediaItemCount)
            c.shuffleModeEnabled = false
            val remainingItems = ordered.drop(1).map(::toMediaItem)
            if (remainingItems.isNotEmpty()) c.addMediaItems(remainingItems)
        } else {
            val first = ordered.first()
            scope.launch {
                val saved = PlaybackPrefs.readPosition(context, first.id) ?: 0L
                val resumePos = sanitizeResumePosition(saved, first.durationMs)
                val ctrl = controller ?: return@launch
                pendingResumeTrackId = first.id
                pendingResumePosMs = resumePos
                pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L
                ctrl.shuffleModeEnabled = false
                ctrl.setMediaItems(ordered.map(::toMediaItem), 0, resumePos)
                ctrl.repeatMode = Player.REPEAT_MODE_ALL
                ctrl.prepare()
                ctrl.play()
            }
        }
        updateSnapshot(c)
        return ordered
    }

    fun playQueueImmediately(tracks: List<Track>, startIndex: Int = 0, flowMode: FlowMode? = null) {
        val c = controller ?: return
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        val first = tracks[startIndex]
        val startPos = if (skipIntroEnabled) {
            (introEndByTrackId[first.id] ?: 0L).coerceAtMost(max(0L, first.durationMs - 5_000L))
        } else 0L
        activeFlowMode = flowMode
        abStartMs = null
        abEndMs = null
        pendingResumeTrackId = first.id
        pendingResumePosMs = startPos
        pendingResumeUntilMs = SystemClock.elapsedRealtime() + 2_500L
        c.shuffleModeEnabled = false
        c.setMediaItems(tracks.map(::toMediaItem), startIndex, startPos)
        c.repeatMode = Player.REPEAT_MODE_ALL
        c.prepare()
        c.play()
        updateSnapshot(c)
    }

    fun clearSmartFlowMode() {
        activeFlowMode = null
        controller?.let { updateSnapshot(it) }
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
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
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
    }

    fun skipPrevious() {
        val c = controller ?: return
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
    }

    fun toggleShuffle(visibleTracks: List<Track> = emptyList()) {
        val c = controller ?: return
        if (c.mediaItemCount == 0 && visibleTracks.isNotEmpty()) {
            c.setMediaItems(visibleTracks.map(::toMediaItem), 0, 0L)
            c.repeatMode = Player.REPEAT_MODE_ALL
            c.prepare()
            c.shuffleModeEnabled = true
            c.play()
        } else {
            c.shuffleModeEnabled = !c.shuffleModeEnabled
        }
        if (c.shuffleModeEnabled) activeFlowMode = null
        updateSnapshot(c)
    }

    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_ALL
        }
        updateSnapshot(c)
    }

    fun setPlaybackSpeed(speed: Float) {
        val c = controller ?: return
        val clamped = speed.coerceIn(0.5f, 2.25f)
        c.setPlaybackParameters(PlaybackParameters(clamped))
        updateSnapshot(c)
    }

    /**
     * 3-step A-B Loop:
     * 1) Set A -> 2) Set B & start looping -> 3) Clear A-B loop.
     */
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
        _state.value = PlaybackSnapshot(
            trackId = c.currentMediaItem?.mediaId?.toLongOrNull(),
            title = c.mediaMetadata.title?.toString() ?: "",
            artist = c.mediaMetadata.artist?.toString() ?: "",
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0L),
            durationMs = c.duration.coerceAtLeast(0L),
            hasPrev = c.hasPreviousMediaItem(),
            hasNext = c.hasNextMediaItem(),
            shuffleEnabled = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            playbackSpeed = c.playbackParameters.speed,
            abStartMs = abStartMs,
            abEndMs = abEndMs,
            sleepRemainingMs = remainingSleep,
            sleepEndOfTrack = sleepEndOfTrack,
            activeFlowMode = activeFlowMode,
        )
    }

    private fun isResumeSeekPending(trackId: Long): Boolean =
        pendingResumeTrackId == trackId && SystemClock.elapsedRealtime() < pendingResumeUntilMs

    private fun persistTick(c: MediaController) {
        val tid = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (isResumeSeekPending(tid)) return
        val pos = c.currentPosition
        if (pos <= 1_000L) return
        scope.launch { PlaybackPrefs.savePosition(context, tid, pos) }
    }

    private fun persistPause(c: MediaController) {
        val tid = c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        if (isResumeSeekPending(tid)) return
        val pos = c.currentPosition
        scope.launch {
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
                    scope.launch { PlaybackPrefs.clearPosition(context, oldId) }
                }
                c.currentMediaItem?.mediaId?.toLongOrNull()?.let { freshId ->
                    scope.launch { PlaybackPrefs.save(context, freshId, 0L) }
                }
            }
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> {
                if (oldId != null && oldPos > 1_000L) {
                    scope.launch { PlaybackPrefs.savePosition(context, oldId, oldPos) }
                }
            }
        }
        val newId = c.currentMediaItem?.mediaId?.toLongOrNull()
        if (newId != null && newId != oldId && !isResumeSeekPending(newId)) {
            scope.launch {
                val saved = PlaybackPrefs.readPosition(context, newId)
                val metaDur = c.currentMediaItem?.mediaMetadata?.extras?.getLong("durationMs") ?: 0L
                val dur = max(c.duration.coerceAtLeast(0L), metaDur)
                val resumeTarget = sanitizeResumePosition(saved ?: 0L, dur)
                val introEnd = introEndByTrackId[newId] ?: 0L
                val targetPos = if (resumeTarget > 1_000L) {
                    resumeTarget
                } else if (skipIntroEnabled && introEnd >= 2_500L) {
                    if (dur > 5_000L) introEnd.coerceAtMost(dur - 5_000L) else introEnd
                } else 0L
                if (targetPos > 1_000L && c.currentMediaItem?.mediaId?.toLongOrNull() == newId) {
                    pendingResumeTrackId = newId
                    pendingResumePosMs = targetPos
                    pendingResumeUntilMs = SystemClock.elapsedRealtime() + 1_500L
                    controller?.seekTo(targetPos)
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
                    if (target > 1_000L && kotlin.math.abs(c.currentPosition - target) > 2_000L) {
                        c.seekTo(target)
                    }
                    pendingResumeTrackId = null
                    pendingResumeUntilMs = 0L
                }
                prevPositionMs = c.currentPosition
                scope.launch {
                    PlaybackPrefs.save(context, tid, c.currentPosition)
                    if (c.currentPosition > 1_000L) {
                        PlaybackPrefs.savePosition(context, tid, c.currentPosition)
                    }
                }
            }
            Player.STATE_ENDED -> {
                prevPositionMs = 0L
                scope.launch {
                    PlaybackPrefs.clearPosition(context, tid)
                    PlaybackPrefs.save(context, tid, 0L)
                }
            }
        }
    }

    private fun sanitizeResumePosition(posMs: Long, durationMs: Long): Long {
        if (posMs <= 1_000L) return 0L
        if (durationMs > 6_000L && posMs >= durationMs - 2_000L) return 0L
        return min(posMs, if (durationMs > 0L) durationMs else posMs)
    }

    private fun toMediaItem(t: Track): MediaItem =
        MediaItem.Builder()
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
            .build()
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
