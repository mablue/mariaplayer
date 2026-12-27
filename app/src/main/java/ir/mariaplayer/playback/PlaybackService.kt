package ir.mariaplayer.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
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
import ir.mariaplayer.autoplay.SensorTriggerRule
import ir.mariaplayer.autoplay.TriggerType
import ir.mariaplayer.autoplay.WakeAlarmActivity
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.PlaybackPrefs
import ir.mariaplayer.feeds.NetworkStatus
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

    private var consecutivePlaybackErrors = 0
    private var lastPlaybackErrorMs = 0L
    private var lastErrorToastMs = 0L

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
            .setMediaSourceFactory(PlaybackStreamSupport.buildMediaSourceFactory(this))
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val uri = mediaItem?.localConfiguration?.uri?.toString()
                if (NetworkStatus.isRemoteHttpUri(uri) && !NetworkStatus.isNetworkAvailable(this@PlaybackService)) {
                    player.playWhenReady = false
                    player.pause()
                    _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK)
                }
                updateCustomLayout()
                refreshActiveAlarmMetadata()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && _activeAlarmState.value != null) {
                    fadeInJob?.cancel()
                    mediaSession?.player?.volume = 1f
                    PlaybackAlarmNotificationHelper.stopAlarmVibration(this@PlaybackService)
                }
            }
        })

        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("PlaybackService", "playback error: ${error.errorCodeName}: ${error.message}")
                val now = android.os.SystemClock.elapsedRealtime()

                if (isNetworkPlaybackError(error.errorCode)) {
                    consecutivePlaybackErrors = 0
                    player.playWhenReady = false
                    player.pause()
                    _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK)
                    if (now - lastErrorToastMs >= 3_500L) {
                        lastErrorToastMs = now
                        android.widget.Toast.makeText(
                            this@PlaybackService,
                            "Network connection failed — playback paused",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                    return
                }

                val msg = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "File not found - skipping"
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Permission denied - skipping"
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "Codec not supported - skipping"
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                    PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "File is corrupt - skipping"
                    else -> "Playback error - skipping"
                }
                if (now - lastErrorToastMs >= 2_500L) {
                    lastErrorToastMs = now
                    android.widget.Toast.makeText(this@PlaybackService, msg, android.widget.Toast.LENGTH_SHORT).show()
                }

                consecutivePlaybackErrors =
                    if (now - lastPlaybackErrorMs < 15_000L) consecutivePlaybackErrors + 1 else 1
                lastPlaybackErrorMs = now

                if (consecutivePlaybackErrors >= 3) {
                    consecutivePlaybackErrors = 0
                    player.playWhenReady = false
                    player.pause()
                    android.widget.Toast.makeText(
                        this@PlaybackService,
                        "Multiple tracks failed to play — paused",
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                } else if (player.hasNextMediaItem()) {
                    val nextIdx = player.nextMediaItemIndex
                    val nextUri = if (nextIdx in 0 until player.mediaItemCount) {
                        player.getMediaItemAt(nextIdx).localConfiguration?.uri?.toString()
                    } else null
                    if (NetworkStatus.isRemoteHttpUri(nextUri) && !NetworkStatus.isNetworkAvailable(this@PlaybackService)) {
                        player.playWhenReady = false
                        player.pause()
                        _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK)
                    } else {
                        player.seekToNextMediaItem()
                    }
                } else {
                    player.playWhenReady = false
                    player.pause()
                }
            }
        })

        val sessionActivity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val sessionPlayer = PlaybackStreamSupport.createReachabilitySessionPlayer(
            player = player,
            context = this,
            scope = scope,
            onNetworkBlocked = { _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK) },
        )

        mediaSession = MediaSession.Builder(this, sessionPlayer)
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
                PlaybackAlarmNotificationHelper.ensureForegroundContract(this)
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
            ACTION_ALARM_SNOOZE_SVC -> handleAlarmSnooze()
            ACTION_ALARM_DISMISS_SVC -> handleAlarmDismiss(intent.getBooleanExtra(EXTRA_STOP_PLAYBACK, true))
            ACTION_DEVICE_CONNECT_SVC -> {
                PlaybackAlarmNotificationHelper.ensureForegroundContract(this)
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
                PlaybackAlarmNotificationHelper.ensureForegroundContract(this)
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
                PlaybackAlarmNotificationHelper.ensureForegroundContract(this)
                ensureMonitorForegroundIfConfigured()
            }
        }
        return result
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
                PlaybackAlarmNotificationHelper.ensureForegroundContract(
                    service = this@PlaybackService,
                    contentText = "Monitoring audio devices & smart listeners",
                    ongoing = true,
                )
            } else if (mediaSession?.player?.isPlaying != true) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
        }
    }

    private suspend fun executeDeviceRulePlayback(rule: DeviceRule, device: ConnectedAudioDevice) {
        val player = mediaSession?.player ?: return
        val emitBlocked = { _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK); Unit }
        val success = when (rule.connectAction) {
            ConnectAction.RESUME_LAST -> PlaybackQueueSeeder.resumeOrSeedPlayback(applicationContext, player, emitBlocked)
            ConnectAction.PLAY_COLLECTION -> PlaybackQueueSeeder.startCollectionPlayback(
                applicationContext, player, rule.targetCollectionId, shuffle = false, specificTrackId = null, emitBlocked
            )
            ConnectAction.SHUFFLE_COLLECTION -> PlaybackQueueSeeder.startCollectionPlayback(
                applicationContext, player, rule.targetCollectionId, shuffle = true, specificTrackId = null, emitBlocked
            )
            ConnectAction.DO_NOTHING -> false
        }
        val outcome = if (success) "Playing (${rule.connectAction.name})" else "No tracks available"
        AutoPlayStore.appendLog(applicationContext, "DEVICE", device.name, outcome)
    }

    private suspend fun executeSensorRulePlayback(rule: SensorTriggerRule, detail: String) {
        val player = mediaSession?.player ?: return
        val emitBlocked = { _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK); Unit }
        val success = if (rule.collectionId.isNullOrBlank()) {
            PlaybackQueueSeeder.resumeOrSeedPlayback(applicationContext, player, emitBlocked)
        } else {
            PlaybackQueueSeeder.startCollectionPlayback(
                applicationContext, player, rule.collectionId, rule.shuffle, specificTrackId = null, emitBlocked
            )
        }
        val outcome = if (success) "Playback started" else "No tracks available"
        AutoPlayStore.appendLog(applicationContext, rule.type.name, detail, outcome)
    }

    private suspend fun handleAlarmTrigger(alarmId: String, isSnooze: Boolean) {
        val cfg = AutoPlayStore.snapshot(applicationContext)
        val alarm = cfg.alarms.firstOrNull { it.id == alarmId } ?: return
        val player = mediaSession?.player ?: return
        val emitBlocked = { _playbackErrorEvents.tryEmit(PlaybackErrorKind.NETWORK); Unit }

        PlaybackAlarmNotificationHelper.applyAlarmVolume(this, alarm.volumePercent)
        fadeInJob?.cancel()
        player.volume = if (alarm.fadeInSeconds > 0) 0.08f else 1f

        val started = if (alarm.resumeLastPlayback) {
            PlaybackQueueSeeder.resumeOrSeedPlayback(applicationContext, player, emitBlocked)
        } else {
            PlaybackQueueSeeder.startCollectionPlayback(
                applicationContext, player, alarm.collectionId, alarm.shuffle, alarm.specificTrackId, emitBlocked
            )
        }

        if (!started) {
            AutoPlayStore.appendLog(
                applicationContext,
                "ALARM",
                alarm.label.ifBlank { PlaybackAlarmNotificationHelper.formatAlarmTime(alarm) },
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
            label = alarm.label.ifBlank { PlaybackAlarmNotificationHelper.formatAlarmTime(alarm) },
            trackTitle = curTitle,
            trackArtist = curArtist,
            snoozeMinutes = alarm.snoozeMinutes,
            isWakeAlarm = alarm.isWakeAlarm,
        )

        if (alarm.isWakeAlarm) {
            _activeAlarmState.value = state
            if (alarm.vibrate) PlaybackAlarmNotificationHelper.startAlarmVibration(this)
            PlaybackAlarmNotificationHelper.postWakeAlarmNotification(this, state)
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
        PlaybackAlarmNotificationHelper.stopAlarmVibration(this)
        PlaybackAlarmNotificationHelper.cancelWakeAlarmNotification(this)
        mediaSession?.player?.apply {
            pause()
            volume = 1f
        }
        AlarmScheduler.scheduleSnooze(applicationContext, current.alarmId, current.snoozeMinutes)
        _activeAlarmState.value = null
        scope.launch(Dispatchers.IO) {
            AutoPlayStore.appendLog(applicationContext, "ALARM", current.label, "Snoozed +${current.snoozeMinutes}m")
        }
    }

    private fun handleAlarmDismiss(stopPlayback: Boolean) {
        val current = _activeAlarmState.value
        fadeInJob?.cancel()
        PlaybackAlarmNotificationHelper.stopAlarmVibration(this)
        PlaybackAlarmNotificationHelper.cancelWakeAlarmNotification(this)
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

    private fun updateCustomLayout() {
        val session = mediaSession ?: return
        val id = session.player.currentMediaItem?.mediaId?.toLongOrNull()
        val isFav = id != null && id in favorites

        val fav = CommandButton.Builder()
            .setSessionCommand(SessionCommand(CMD_FAVORITE, Bundle.EMPTY))
            .setCustomIconResId(if (isFav) R.drawable.ic_favorite_filled else R.drawable.ic_favorite_border)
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        autoPlayEngine?.stop()
        autoPlayEngine = null
        fadeInJob?.cancel()
        autoStopJob?.cancel()
        PlaybackAlarmNotificationHelper.stopAlarmVibration(this)
        PlaybackAlarmNotificationHelper.cancelWakeAlarmNotification(this)
        _activeAlarmState.value = null
        try { unregisterReceiver(deleteReceiver) } catch (_: Exception) {}
        scope.cancel()
        mediaSession?.run { player.release(); release() }
        mediaSession = null
        super.onDestroy()
    }

    enum class PlaybackErrorKind { NETWORK }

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

        private val _activeAlarmState = MutableStateFlow<ActiveAlarmState?>(null)
        val activeAlarmState: StateFlow<ActiveAlarmState?> = _activeAlarmState.asStateFlow()

        private val _carModeTriggerEvents = MutableSharedFlow<DeviceRule>(extraBufferCapacity = 4)
        val carModeTriggerEvents: SharedFlow<DeviceRule> = _carModeTriggerEvents.asSharedFlow()

        private val _connectedDevicesFlow = MutableStateFlow<List<ConnectedAudioDevice>?>(null)
        val connectedDevicesFlow: StateFlow<List<ConnectedAudioDevice>?> = _connectedDevicesFlow.asStateFlow()

        private val _playbackErrorEvents = MutableSharedFlow<PlaybackErrorKind>(extraBufferCapacity = 4)
        val playbackErrorEvents: SharedFlow<PlaybackErrorKind> = _playbackErrorEvents.asSharedFlow()

        fun isNetworkPlaybackError(errorCode: Int): Boolean =
            errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED

        fun isUnresolvableHostError(error: Throwable?): Boolean {
            var cur: Throwable? = error
            var depth = 0
            while (cur != null && depth < 12) {
                if (cur is java.net.UnknownHostException) return true
                cur = cur.cause
                depth++
            }
            return false
        }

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
