package ir.mariaplayer.playback

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import ir.mariaplayer.MainActivity
import ir.mariaplayer.R
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AutoPlayEngine
import ir.mariaplayer.autoplay.AutoPlayStore
import ir.mariaplayer.autoplay.ConnectAction
import ir.mariaplayer.autoplay.ConnectedAudioDevice
import ir.mariaplayer.autoplay.DeviceKind
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.SensorTriggerRule
import ir.mariaplayer.autoplay.TriggerType
import ir.mariaplayer.autoplay.WakeAlarmActivity
import ir.mariaplayer.data.BookmarkStore
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.LibraryScanner
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.Track
import ir.mariaplayer.lyrics.LyricsCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class ActiveAlarmState(
    val alarmId: String,
    val label: String,
    val trackTitle: String,
    val trackArtist: String,
    val snoozeMinutes: Int,
    val isWakeAlarm: Boolean,
)

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService(), MediaSession.Callback {

    private var mediaSession: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var favorites: Set<Long> = emptySet()

    private var autoPlayEngine: AutoPlayEngine? = null
    private var fadeInJob: Job? = null
    private var autoStopJob: Job? = null

    // PR-L33: guard against infinite auto-skip when every track in the queue
    // fails (e.g. user deleted the files from a file manager). Three rapid
    // errors -> pause instead of eating the queue with toasts.
    private var consecutivePlaybackErrors = 0
    private var lastPlaybackErrorMs = 0L

    private val deleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val uris = HashSet<String>().apply {
                intent.getStringArrayListExtra(EXTRA_DELETED_URIS)?.let { addAll(it) }
                intent.getStringExtra(EXTRA_DELETED_URI)?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            val ids = HashSet<Long>().apply {
                intent.getLongArrayExtra(EXTRA_DELETED_TRACK_IDS)?.forEach { if (it > 0L) add(it) }
                val singleId = intent.getLongExtra(EXTRA_DELETED_TRACK_ID, -1L)
                if (singleId > 0L) add(singleId)
            }
            if (uris.isEmpty() && ids.isEmpty()) return

            val player = mediaSession?.player
            if (player != null) {
                val result = PlayerQueueUtils.removeMatchingAndAdvance(player) { item ->
                    val id = item.mediaId.toLongOrNull()
                    val uri = item.localConfiguration?.uri?.toString()
                    (id != null && id in ids) || (uri != null && uri in uris)
                }
                val nextId = player.currentMediaItem?.mediaId?.toLongOrNull()
                updateCustomLayout()
                if (ids.isNotEmpty()) {
                    scope.launch {
                        CollectionRepository.permanentDeleteMultiple(this@PlaybackService, ids)
                        PlaybackPrefs.clearPositions(this@PlaybackService, ids)
                        if (!result.hasRemaining) {
                            PlaybackPrefs.clearSessionIfMatches(this@PlaybackService, ids)
                        } else if (nextId != null && result.currentWasRemoved) {
                            PlaybackPrefs.save(this@PlaybackService, nextId, 0L)
                        }
                    }
                }
            } else if (ids.isNotEmpty()) {
                scope.launch {
                    CollectionRepository.permanentDeleteMultiple(this@PlaybackService, ids)
                    PlaybackPrefs.clearPositions(this@PlaybackService, ids)
                    PlaybackPrefs.clearSessionIfMatches(this@PlaybackService, ids)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(MariaNotificationProvider(this) { favorites })

        scope.launch {
            CollectionRepository.observe(this@PlaybackService).collectLatest { list ->
                favorites = (list.firstOrNull { it.id == CollectionRepository.FAVORITES_ID }
                    ?.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()
                updateCustomLayout()
            }
        }

        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateCustomLayout()
                refreshActiveAlarmMetadata()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && _activeAlarmState.value != null) {
                    fadeInJob?.cancel()
                    mediaSession?.player?.volume = 1f
                    stopAlarmVibration()
                }
            }
        })

        // Lambda-28: typed playback errors, user-visible toast, auto-skip.
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.e(
                    "PlaybackService",
                    "playback error: " + error.errorCodeName,
                    error,
                )
                val msg: String = when (error.errorCode) {
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        "File not found - skipping"
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                        "Permission denied - skipping"
                    androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                        "Codec not supported - skipping"
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network error - skipping"
                    androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                    androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                        "File is corrupt - skipping"
                    else -> "Playback error - skipping"
                }
                android.widget.Toast.makeText(
                    this@PlaybackService, msg, android.widget.Toast.LENGTH_LONG
                ).show()

                val now = android.os.SystemClock.elapsedRealtime()
                consecutivePlaybackErrors =
                    if (now - lastPlaybackErrorMs < 3000L) consecutivePlaybackErrors + 1
                    else 1
                lastPlaybackErrorMs = now

                if (consecutivePlaybackErrors >= 3) {
                    consecutivePlaybackErrors = 0
                    player.pause()
                    android.widget.Toast.makeText(
                        this@PlaybackService,
                        "Multiple tracks failed to play — paused",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                } else if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                } else {
                    player.pause()
                }
            }
        })

        val sessionActivity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setCallback(this)
            .build()

        updateCustomLayout()

        val filter = IntentFilter(ACTION_TRACK_DELETED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(deleteReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(deleteReceiver, filter)
        }

        autoPlayEngine = AutoPlayEngine(
            context = applicationContext,
            scope = scope,
            isCurrentlyPlaying = { mediaSession?.player?.isPlaying == true },
            onPlayDeviceRule = { rule, device -> executeDeviceRulePlayback(rule, device) },
            onPlaySensorRule = { rule, detail -> executeSensorRulePlayback(rule, detail) },
            onPausePlayback = { mediaSession?.player?.pause() },
            onCarModeRequested = { rule -> _carModeTriggerEvents.tryEmit(rule) },
            onDevicesUpdated = { list -> _connectedDevicesFlow.value = list },
            onRuleSettled = { scope.launch { releaseTemporaryForegroundIfIdle() } },
        ).also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)
        val action = intent?.action ?: return result

        when (action) {
            ACTION_ALARM_TRIGGER_SVC -> {
                ensureForegroundContract()
                val alarmId = intent.getStringExtra(EXTRA_ALARM_ID)
                val isSnooze = intent.getBooleanExtra(EXTRA_IS_SNOOZE, false)
                if (!alarmId.isNullOrBlank()) {
                    scope.launch {
                        handleAlarmTrigger(alarmId, isSnooze)
                        releaseTemporaryForegroundIfIdle()
                    }
                } else {
                    scope.launch { releaseTemporaryForegroundIfIdle() }
                }
            }
            ACTION_ALARM_SNOOZE_SVC -> {
                handleAlarmSnooze()
            }
            ACTION_ALARM_DISMISS_SVC -> {
                val stopPlayback = intent.getBooleanExtra(EXTRA_STOP_PLAYBACK, true)
                handleAlarmDismiss(stopPlayback)
            }
            ACTION_DEVICE_CONNECT_SVC -> {
                ensureForegroundContract()
                val name = intent.getStringExtra(EXTRA_DEVICE_NAME).orEmpty().ifBlank { "Audio Device" }
                val addr = intent.getStringExtra(EXTRA_DEVICE_ADDRESS)
                val kind = try {
                    DeviceKind.valueOf(intent.getStringExtra(EXTRA_DEVICE_KIND).orEmpty())
                } catch (_: Exception) {
                    DeviceKind.OTHER
                }
                autoPlayEngine?.handleExternalConnectBroadcast(name, addr, kind)
            }
            ACTION_SENSOR_TRIGGER_SVC -> {
                ensureForegroundContract()
                val typeName = intent.getStringExtra(EXTRA_SENSOR_TYPE).orEmpty()
                val type = try { TriggerType.valueOf(typeName) } catch (_: Exception) { null }
                if (type != null) {
                    scope.launch {
                        val cfg = AutoPlayStore.snapshot(this@PlaybackService)
                        val rule = cfg.sensorRules.firstOrNull { it.type == type && it.enabled }
                        if (rule != null && cfg.global.masterEnabled) {
                            executeSensorRulePlayback(rule, type.name)
                        }
                        releaseTemporaryForegroundIfIdle()
                    }
                } else {
                    scope.launch { releaseTemporaryForegroundIfIdle() }
                }
            }
            ACTION_MONITOR_SYNC -> {
                ensureForegroundContract()
                ensureMonitorForegroundIfConfigured()
            }
        }
        return result
    }

    private fun ensureForegroundContract() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    MONITOR_CHANNEL_ID,
                    "Auto-Play Background Monitor",
                    NotificationManager.IMPORTANCE_LOW,
                )
            )
        }
        val pi = PendingIntent.getActivity(
            this,
            4110,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, MONITOR_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_directions_car)
            .setContentTitle("MariaPlayer Auto-Play")
            .setContentText("Starting playback…")
            .setSilent(true)
            .setContentIntent(pi)
            .build()
        try {
            startForeground(MONITOR_NOTIF_ID, notif)
        } catch (_: Exception) {
        }
    }

    private suspend fun releaseTemporaryForegroundIfIdle() {
        val cfg = AutoPlayStore.snapshot(applicationContext)
        val player = mediaSession?.player
        if (!cfg.global.keepBackgroundMonitor && player?.isPlaying != true && player?.playWhenReady != true) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun ensureMonitorForegroundIfConfigured() {
        scope.launch {
            val cfg = AutoPlayStore.snapshot(this@PlaybackService)
            if (cfg.global.keepBackgroundMonitor) {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            MONITOR_CHANNEL_ID,
                            "Auto-Play Background Monitor",
                            NotificationManager.IMPORTANCE_LOW,
                        )
                    )
                }
                val pi = PendingIntent.getActivity(
                    this@PlaybackService,
                    4110,
                    Intent(this@PlaybackService, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val notif = NotificationCompat.Builder(this@PlaybackService, MONITOR_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_directions_car)
                    .setContentTitle("MariaPlayer Auto-Play")
                    .setContentText("Monitoring audio devices & smart listeners")
                    .setOngoing(true)
                    .setSilent(true)
                    .setContentIntent(pi)
                    .build()
                try {
                    startForeground(MONITOR_NOTIF_ID, notif)
                } catch (_: Exception) {
                }
            } else if (mediaSession?.player?.isPlaying != true) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    private suspend fun executeDeviceRulePlayback(rule: DeviceRule, device: ConnectedAudioDevice) {
        val player = mediaSession?.player ?: return
        val success = when (rule.connectAction) {
            ConnectAction.RESUME_LAST -> resumeOrSeedPlayback(player)
            ConnectAction.PLAY_COLLECTION -> startCollectionPlayback(
                player = player,
                collectionId = rule.targetCollectionId,
                shuffle = false,
                specificTrackId = null,
            )
            ConnectAction.SHUFFLE_COLLECTION -> startCollectionPlayback(
                player = player,
                collectionId = rule.targetCollectionId,
                shuffle = true,
                specificTrackId = null,
            )
            ConnectAction.DO_NOTHING -> false
        }
        val outcome = if (success) "Playing (${rule.connectAction.name})" else "No tracks available"
        AutoPlayStore.appendLog(applicationContext, "DEVICE", device.name, outcome)
    }

    private suspend fun executeSensorRulePlayback(rule: SensorTriggerRule, detail: String) {
        val player = mediaSession?.player ?: return
        val success = if (rule.collectionId.isNullOrBlank()) {
            resumeOrSeedPlayback(player)
        } else {
            startCollectionPlayback(
                player = player,
                collectionId = rule.collectionId,
                shuffle = rule.shuffle,
                specificTrackId = null,
            )
        }
        val outcome = if (success) "Playback started" else "No tracks available"
        AutoPlayStore.appendLog(applicationContext, rule.type.name, detail, outcome)
    }

    private suspend fun handleAlarmTrigger(alarmId: String, isSnooze: Boolean) {
        val cfg = AutoPlayStore.snapshot(applicationContext)
        val alarm = cfg.alarms.firstOrNull { it.id == alarmId } ?: return
        val player = mediaSession?.player ?: return

        applyAlarmVolume(alarm.volumePercent)

        fadeInJob?.cancel()
        if (alarm.fadeInSeconds > 0) {
            player.volume = 0.08f
        } else {
            player.volume = 1f
        }

        val started = if (alarm.resumeLastPlayback) {
            resumeOrSeedPlayback(player)
        } else {
            startCollectionPlayback(
                player = player,
                collectionId = alarm.collectionId,
                shuffle = alarm.shuffle,
                specificTrackId = alarm.specificTrackId,
            )
        }

        if (!started) {
            AutoPlayStore.appendLog(
                applicationContext,
                "ALARM",
                alarm.label.ifBlank { formatAlarmTime(alarm) },
                "No playable tracks found",
            )
            return
        }

        if (alarm.fadeInSeconds > 0) {
            val steps = (alarm.fadeInSeconds * 4).coerceAtLeast(1)
            val stepDelay = (alarm.fadeInSeconds * 1000L) / steps
            fadeInJob = scope.launch {
                for (i in 1..steps) {
                    delay(stepDelay)
                    val frac = i.toFloat() / steps.toFloat()
                    player.volume = (0.08f + 0.92f * frac).coerceIn(0.08f, 1f)
                }
                player.volume = 1f
            }
        }

        autoStopJob?.cancel()
        if (alarm.autoStopMinutes > 0) {
            autoStopJob = scope.launch {
                delay(alarm.autoStopMinutes * 60_000L)
                player.pause()
                handleAlarmDismiss(stopPlayback = true)
            }
        }

        val curTitle = player.currentMediaItem?.mediaMetadata?.title?.toString()
            ?: alarm.label.ifBlank { "Wake Alarm" }
        val curArtist = player.currentMediaItem?.mediaMetadata?.artist?.toString().orEmpty()

        val state = ActiveAlarmState(
            alarmId = alarm.id,
            label = alarm.label.ifBlank { formatAlarmTime(alarm) },
            trackTitle = curTitle,
            trackArtist = curArtist,
            snoozeMinutes = alarm.snoozeMinutes,
            isWakeAlarm = alarm.isWakeAlarm,
        )

        if (alarm.isWakeAlarm) {
            _activeAlarmState.value = state
            if (alarm.vibrate) startAlarmVibration()
            postWakeAlarmNotification(state)
            try {
                startActivity(
                    Intent(this, WakeAlarmActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    }
                )
            } catch (_: Exception) {
            }
        } else {
            _activeAlarmState.value = null
        }

        val tag = if (isSnooze) "Snoozed Alarm fired" else "Alarm started"
        AutoPlayStore.appendLog(applicationContext, "ALARM", state.label, tag)
    }

    private fun handleAlarmSnooze() {
        val current = _activeAlarmState.value ?: return
        fadeInJob?.cancel()
        autoStopJob?.cancel()
        stopAlarmVibration()
        cancelWakeAlarmNotification()
        mediaSession?.player?.apply {
            pause()
            volume = 1f
        }
        AlarmScheduler.scheduleSnooze(applicationContext, current.alarmId, current.snoozeMinutes)
        _activeAlarmState.value = null
        scope.launch(Dispatchers.IO) {
            AutoPlayStore.appendLog(
                applicationContext,
                "ALARM",
                current.label,
                "Snoozed +${current.snoozeMinutes}m",
            )
        }
    }

    private fun handleAlarmDismiss(stopPlayback: Boolean) {
        val current = _activeAlarmState.value
        fadeInJob?.cancel()
        stopAlarmVibration()
        cancelWakeAlarmNotification()
        mediaSession?.player?.apply {
            volume = 1f
            if (stopPlayback) {
                autoStopJob?.cancel()
                pause()
            }
        }
        _activeAlarmState.value = null
        if (current != null) {
            scope.launch(Dispatchers.IO) {
                val msg = if (stopPlayback) "Stopped" else "Dismissed (music continuing)"
                AutoPlayStore.appendLog(applicationContext, "ALARM", current.label, msg)
            }
        }
    }

    private fun refreshActiveAlarmMetadata() {
        val cur = _activeAlarmState.value ?: return
        val md = mediaSession?.player?.currentMediaItem?.mediaMetadata ?: return
        _activeAlarmState.value = cur.copy(
            trackTitle = md.title?.toString() ?: cur.trackTitle,
            trackArtist = md.artist?.toString().orEmpty(),
        )
    }

    private suspend fun resumeOrSeedPlayback(player: Player): Boolean {
        if (player.mediaItemCount > 0) {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0L)
            player.play()
            return true
        }
        if (!LibraryScanner.hasAudioPermission(applicationContext)) return false
        val allTracks = LibraryScanner.scan(applicationContext)
        if (allTracks.isEmpty()) return false
        val trashed = CollectionRepository.trashIds(applicationContext)
        val blacklisted = CollectionRepository.observeBlacklistedIds(applicationContext).first()
        val playable = allTracks.filter { it.id !in trashed && it.id !in blacklisted }
        if (playable.isEmpty()) return false

        val saved = PlaybackPrefs.read(applicationContext)
        val idx = saved.trackId?.let { tid -> playable.indexOfFirst { it.id == tid } }
            ?.takeIf { it >= 0 } ?: 0
        val modes = PlaybackPrefs.readModes(applicationContext)
        player.setMediaItems(playable.map(::trackToMediaItem), idx, saved.positionMs.coerceAtLeast(0L))
        player.shuffleModeEnabled = modes.shuffleEnabled
        player.repeatMode = when (modes.repeatMode) {
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        player.prepare()
        player.play()
        return true
    }

    private suspend fun startCollectionPlayback(
        player: Player,
        collectionId: String,
        shuffle: Boolean,
        specificTrackId: Long?,
    ): Boolean {
        if (!LibraryScanner.hasAudioPermission(applicationContext)) return false
        val allTracks = LibraryScanner.scan(applicationContext)
        if (allTracks.isEmpty()) return false

        val collections = CollectionRepository.snapshot(applicationContext)
        val trashed = CollectionRepository.trashIds(applicationContext)
        val blacklisted = CollectionRepository.observeBlacklistedIds(applicationContext).first()

        if (specificTrackId != null) {
            val nonTrashed = allTracks.filter { it.id !in trashed && it.id !in blacklisted }
            val idx = nonTrashed.indexOfFirst { it.id == specificTrackId }
            if (idx >= 0) {
                player.setMediaItems(nonTrashed.map(::trackToMediaItem), idx, 0L)
                player.shuffleModeEnabled = shuffle
                player.repeatMode = Player.REPEAT_MODE_ALL
                player.prepare()
                player.play()
                return true
            }
        }

        val history = PlaybackPrefs.observeHistory(applicationContext).first()
        val positions = PlaybackPrefs.observePositions(applicationContext).first()
            .filterValues { it > 1_000L }.mapValues { 2_000L }
        val bookmarkedIds = BookmarkStore.observeAll(applicationContext).first().keys
        val lyricsIdx = LyricsCache.observeIndex(applicationContext).first()
        val favs = (collections.firstOrNull { it.id == CollectionRepository.FAVORITES_ID }
            ?.rule as? CollectionRule.Manual)?.trackIds?.toSet() ?: emptySet()

        val evalCtx = RuleEvalContext(
            playedIds = history.playedIds,
            playCounts = history.playCounts,
            skipCounts = history.skipCounts,
            savedPositions = positions,
            favoriteIds = favs,
            bookmarkedIds = bookmarkedIds,
            anyLyricsIds = lyricsIdx.anyIds,
            syncedLyricsIds = lyricsIdx.syncedIds,
            manualPlaylistTrackIds = CollectionRepository.buildManualPlaylistTrackIds(collections),
        )

        val targetColl = collections.firstOrNull { it.id == collectionId }
            ?: collections.firstOrNull { it.id == CollectionRepository.ALL_ID }

        val resolved = if (targetColl != null) {
            CollectionRepository.resolveTracks(
                allTracks = allTracks,
                collection = targetColl,
                trashedIds = trashed,
                blacklistedIds = blacklisted,
                excludeIds = emptySet(),
                evalContext = evalCtx,
            )
        } else {
            allTracks.filter { it.id !in trashed && it.id !in blacklisted }
        }
        val queue = resolved.ifEmpty { allTracks.filter { it.id !in trashed && it.id !in blacklisted } }
        if (queue.isEmpty()) return false

        val finalQueue = if (shuffle) queue.shuffled() else queue
        player.setMediaItems(finalQueue.map(::trackToMediaItem), 0, 0L)
        player.shuffleModeEnabled = shuffle
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.prepare()
        player.play()
        return true
    }

    private fun applyAlarmVolume(percent: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val target = ((percent.coerceIn(10, 100) / 100f) * max).toInt().coerceIn(1, max)
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: SecurityException) {
        }
    }

    private fun startAlarmVibration() {
        val pattern = longArrayOf(0L, 600L, 450L, 600L, 900L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    v?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun stopAlarmVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.cancel()
            }
        } catch (_: Exception) {
        }
    }

    private fun postWakeAlarmNotification(state: ActiveAlarmState) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    ALARM_CHANNEL_ID,
                    "Wake-Up Music Alarm",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        val fullScreenIntent = PendingIntent.getActivity(
            this,
            4200,
            Intent(this, WakeAlarmActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val snoozePi = PendingIntent.getService(
            this,
            4201,
            buildAlarmSnoozeIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            4202,
            buildAlarmDismissIntent(this, stopPlayback = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(this, ALARM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(state.label)
            .setContentText(state.trackTitle)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .addAction(R.drawable.ic_alarm, "+${state.snoozeMinutes}m", snoozePi)
            .addAction(R.drawable.ic_close, "Stop", stopPi)
            .build()
        try {
            nm.notify(ALARM_NOTIF_ID, notif)
        } catch (_: SecurityException) {
        }
    }

    private fun cancelWakeAlarmNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.cancel(ALARM_NOTIF_ID)
    }

    private fun trackToMediaItem(t: Track): MediaItem =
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

    private fun formatAlarmTime(alarm: ScheduledAlarm): String =
        String.format(java.util.Locale.ROOT, "%02d:%02d", alarm.hour, alarm.minute)

    private fun updateCustomLayout() {
        val session = mediaSession ?: return
        val id = session.player.currentMediaItem?.mediaId?.toLongOrNull()
        val isFav = id != null && id in favorites

        val fav = CommandButton.Builder()
            .setSessionCommand(SessionCommand(CMD_FAVORITE, Bundle.EMPTY))
            .setCustomIconResId(
                if (isFav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border
            )
            .setDisplayName(if (isFav) "Unfavorite" else "Favorite")
            .build()

        val del = CommandButton.Builder()
            .setSessionCommand(SessionCommand(CMD_DELETE, Bundle.EMPTY))
            .setCustomIconResId(R.drawable.ic_delete)
            .setDisplayName("Delete track")
            .build()

        session.setCustomLayout(ImmutableList.of(fav, del))
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .add(SessionCommand(CMD_FAVORITE, Bundle.EMPTY))
            .add(SessionCommand(CMD_DELETE, Bundle.EMPTY))
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(commands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        when (customCommand.customAction) {
            CMD_FAVORITE -> {
                val id = session.player.currentMediaItem?.mediaId?.toLongOrNull()
                if (id != null) {
                    scope.launch { CollectionRepository.toggleFavorite(this@PlaybackService, id) }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            CMD_DELETE -> {
                val id = session.player.currentMediaItem?.mediaId?.toLongOrNull()
                if (id != null) {
                    val result = PlayerQueueUtils.removeMatchingAndAdvance(session.player) { item ->
                        item.mediaId.toLongOrNull() == id
                    }
                    val nextId = session.player.currentMediaItem?.mediaId?.toLongOrNull()
                    updateCustomLayout()
                    scope.launch {
                        CollectionRepository.trash(this@PlaybackService, id)
                        if (!result.hasRemaining) {
                            PlaybackPrefs.clearSessionIfMatches(this@PlaybackService, setOf(id))
                        } else if (nextId != null && result.currentWasRemoved) {
                            PlaybackPrefs.save(this@PlaybackService, nextId, 0L)
                        }
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }
        return super.onCustomCommand(session, controller, customCommand, args)
    }

    override fun onGetSession(
        controllerInfo: MediaSession.ControllerInfo,
    ): MediaSession? = mediaSession

    override fun onDestroy() {
        autoPlayEngine?.stop()
        autoPlayEngine = null
        fadeInJob?.cancel()
        autoStopJob?.cancel()
        stopAlarmVibration()
        cancelWakeAlarmNotification()
        _activeAlarmState.value = null
        try { unregisterReceiver(deleteReceiver) } catch (_: Exception) {}
        scope.cancel()
        mediaSession?.run { player.release(); release() }
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        const val CMD_FAVORITE = "ir.mariaplayer.FAVORITE"
        const val CMD_DELETE = "ir.mariaplayer.DELETE"

        const val ACTION_ALARM_TRIGGER_SVC = "ir.mariaplayer.playback.ALARM_TRIGGER"
        const val ACTION_ALARM_SNOOZE_SVC = "ir.mariaplayer.playback.ALARM_SNOOZE"
        const val ACTION_ALARM_DISMISS_SVC = "ir.mariaplayer.playback.ALARM_DISMISS"
        const val ACTION_DEVICE_CONNECT_SVC = "ir.mariaplayer.playback.DEVICE_CONNECT"
        const val ACTION_SENSOR_TRIGGER_SVC = "ir.mariaplayer.playback.SENSOR_TRIGGER"
        const val ACTION_MONITOR_SYNC = "ir.mariaplayer.playback.MONITOR_SYNC"

        private const val EXTRA_ALARM_ID = "alarm_id"
        private const val EXTRA_IS_SNOOZE = "is_snooze"
        private const val EXTRA_STOP_PLAYBACK = "stop_playback"
        private const val EXTRA_DEVICE_NAME = "device_name"
        private const val EXTRA_DEVICE_ADDRESS = "device_address"
        private const val EXTRA_DEVICE_KIND = "device_kind"
        private const val EXTRA_SENSOR_TYPE = "sensor_type"

        private const val ALARM_CHANNEL_ID = "maria_alarm_channel"
        private const val ALARM_NOTIF_ID = 4205
        private const val MONITOR_CHANNEL_ID = "maria_monitor_channel"
        private const val MONITOR_NOTIF_ID = 4206

        private val _activeAlarmState = MutableStateFlow<ActiveAlarmState?>(null)
        val activeAlarmState: StateFlow<ActiveAlarmState?> = _activeAlarmState.asStateFlow()

        private val _carModeTriggerEvents = MutableSharedFlow<DeviceRule>(extraBufferCapacity = 4)
        val carModeTriggerEvents: SharedFlow<DeviceRule> = _carModeTriggerEvents.asSharedFlow()

        private val _connectedDevicesFlow = MutableStateFlow<List<ConnectedAudioDevice>?>(null)
        val connectedDevicesFlow: StateFlow<List<ConnectedAudioDevice>?> = _connectedDevicesFlow.asStateFlow()

        fun refreshDevices(context: Context) {
            _connectedDevicesFlow.value = ir.mariaplayer.autoplay.AudioDeviceHelper.getKnownAudioDevices(context)
        }

        fun buildAlarmTriggerIntent(context: Context, alarmId: String, isSnooze: Boolean = false): Intent =
            Intent(context, PlaybackService::class.java).apply {
                action = ACTION_ALARM_TRIGGER_SVC
                putExtra(EXTRA_ALARM_ID, alarmId)
                putExtra(EXTRA_IS_SNOOZE, isSnooze)
            }

        fun buildAlarmSnoozeIntent(context: Context): Intent =
            Intent(context, PlaybackService::class.java).apply {
                action = ACTION_ALARM_SNOOZE_SVC
            }

        fun buildAlarmDismissIntent(context: Context, stopPlayback: Boolean): Intent =
            Intent(context, PlaybackService::class.java).apply {
                action = ACTION_ALARM_DISMISS_SVC
                putExtra(EXTRA_STOP_PLAYBACK, stopPlayback)
            }

        fun buildDeviceConnectIntent(
            context: Context,
            deviceName: String,
            deviceAddress: String?,
            kind: String,
        ): Intent = Intent(context, PlaybackService::class.java).apply {
            action = ACTION_DEVICE_CONNECT_SVC
            putExtra(EXTRA_DEVICE_NAME, deviceName)
            putExtra(EXTRA_DEVICE_ADDRESS, deviceAddress)
            putExtra(EXTRA_DEVICE_KIND, kind)
        }

        fun buildSensorTriggerIntent(context: Context, type: TriggerType): Intent =
            Intent(context, PlaybackService::class.java).apply {
                action = ACTION_SENSOR_TRIGGER_SVC
                putExtra(EXTRA_SENSOR_TYPE, type.name)
            }

        fun syncMonitorService(context: Context, keepMonitor: Boolean) {
            if (!keepMonitor) return
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PlaybackService::class.java).apply {
                        action = ACTION_MONITOR_SYNC
                    },
                )
            } catch (_: Exception) {
            }
        }
    }
}
