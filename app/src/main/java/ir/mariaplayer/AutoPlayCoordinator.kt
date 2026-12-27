package ir.mariaplayer

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AudioDeviceHelper
import ir.mariaplayer.autoplay.AutoPlayConfig
import ir.mariaplayer.autoplay.AutoPlayGlobalSettings
import ir.mariaplayer.autoplay.AutoPlayStore
import ir.mariaplayer.autoplay.ConnectedAudioDevice
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.SensorTriggerRule
import ir.mariaplayer.autoplay.TriggerType
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.playback.PlaybackRepository
import ir.mariaplayer.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Coordinates AutoPlay rules, alarms, connected audio device state, Car Mode playback,
 * and App-Open trigger execution.
 */
class AutoPlayCoordinator(
    private val appContext: Context,
    private val scope: CoroutineScope,
    private val playbackRepository: PlaybackRepository,
    private val uiStateProvider: () -> MariaUiState,
    private val selectCollection: (String) -> Unit,
) {
    private var appOpenAutoPlayHandled = false

    val autoPlayConfig: StateFlow<AutoPlayConfig> = AutoPlayStore.observeConfig(appContext)
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = AutoPlayConfig(),
        )

    private val localDetectedDevicesFlow = MutableStateFlow(
        AudioDeviceHelper.getKnownAudioDevices(appContext)
    )

    val detectedAudioDevices: StateFlow<List<ConnectedAudioDevice>> = combine(
        localDetectedDevicesFlow,
        PlaybackService.connectedDevicesFlow,
    ) { local, live ->
        live ?: local
    }.stateIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList(),
    )

    fun refreshDetectedDevices() {
        localDetectedDevicesFlow.value = AudioDeviceHelper.getKnownAudioDevices(appContext)
        PlaybackService.refreshDevices(appContext)
    }

    fun setAutoPlayMasterEnabled(enabled: Boolean) {
        scope.launch {
            AutoPlayStore.updateGlobalSettings(appContext) { it.copy(masterEnabled = enabled) }
            AlarmScheduler.syncAll(appContext, AutoPlayStore.snapshot(appContext))
        }
    }

    fun saveDeviceRule(rule: DeviceRule) {
        scope.launch {
            AutoPlayStore.saveDeviceRule(appContext, rule)
        }
    }

    fun deleteDeviceRule(ruleId: String) {
        scope.launch {
            AutoPlayStore.deleteDeviceRule(appContext, ruleId)
        }
    }

    fun toggleDeviceRule(rule: DeviceRule, enabled: Boolean) {
        scope.launch {
            AutoPlayStore.saveDeviceRule(appContext, rule.copy(enabled = enabled))
        }
    }

    fun saveAlarm(alarm: ScheduledAlarm) {
        scope.launch {
            AutoPlayStore.saveAlarm(appContext, alarm)
            AlarmScheduler.syncAll(appContext, AutoPlayStore.snapshot(appContext))
        }
    }

    fun deleteAlarm(alarmId: String) {
        scope.launch {
            AlarmScheduler.cancelAlarm(appContext, alarmId)
            AutoPlayStore.deleteAlarm(appContext, alarmId)
        }
    }

    fun toggleAlarm(alarmId: String, enabled: Boolean) {
        scope.launch {
            AutoPlayStore.toggleAlarm(appContext, alarmId, enabled)
            AlarmScheduler.syncAll(appContext, AutoPlayStore.snapshot(appContext))
        }
    }

    fun testAlarmNow(alarm: ScheduledAlarm) {
        scope.launch {
            AutoPlayStore.saveAlarm(appContext, alarm)
            val intent = PlaybackService.buildAlarmTriggerIntent(appContext, alarm.id, isSnooze = false)
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (_: Exception) {
                appContext.startService(intent)
            }
        }
    }

    fun saveSensorRule(rule: SensorTriggerRule) {
        scope.launch {
            AutoPlayStore.saveSensorRule(appContext, rule)
        }
    }

    fun updateAutoPlayGlobal(transform: (AutoPlayGlobalSettings) -> AutoPlayGlobalSettings) {
        scope.launch {
            AutoPlayStore.updateGlobalSettings(appContext, transform)
            val snap = AutoPlayStore.snapshot(appContext)
            AlarmScheduler.syncAll(appContext, snap)
            PlaybackService.syncMonitorService(appContext, snap.global.keepBackgroundMonitor)
        }
    }

    fun clearAutoPlayLogs() {
        scope.launch {
            AutoPlayStore.clearLog(appContext)
        }
    }

    fun playCollectionInCarMode(collection: Collection) {
        selectCollection(collection.id)
        val snap = uiStateProvider()
        val allTracks = snap.tracks ?: emptyList()
        val feedTracksById = LibraryTrackResolver.buildFeedTracksByFeedId(snap.feedConfig)
        val resolved = CollectionRepository.resolveTracks(
            allTracks = allTracks,
            collection = collection,
            trashedIds = snap.trashedIds,
            blacklistedIds = snap.blacklistedIds,
            evalContext = snap.ruleEvalContext,
            feedTracksByFeedId = feedTracksById,
        )
        val (collSortMode, collSortAsc) = snap.sortFor(collection)
        val sorted = resolved.sortedWith(comparatorFor(collSortMode, collSortAsc))
        if (sorted.isNotEmpty()) {
            playbackRepository.playQueueImmediately(sorted, 0)
        }
    }

    fun maybeTriggerAppOpenAutoPlay(controller: MediaController?) {
        if (appOpenAutoPlayHandled || controller == null) return
        val snap0 = uiStateProvider()
        val tracks = snap0.tracks ?: emptyList()
        if (tracks.isEmpty() && snap0.allFeedTracks.isEmpty()) return
        appOpenAutoPlayHandled = true

        val cfg = autoPlayConfig.value
        if (!cfg.global.masterEnabled) return
        val appOpenRule = cfg.sensorRules.firstOrNull {
            it.type == TriggerType.APP_OPEN && it.enabled
        } ?: return

        if (playbackRepository.state.value.isPlaying) return

        scope.launch {
            val colId = appOpenRule.collectionId
            if (colId.isNullOrBlank()) {
                delay(250L)
                if (!playbackRepository.state.value.isPlaying) {
                    playbackRepository.togglePlayPause()
                    AutoPlayStore.appendLog(appContext, "APP_OPEN", "MariaPlayer", "Resumed queue")
                }
            } else {
                val snap = uiStateProvider()
                val coll = snap.collections.firstOrNull { it.id == colId } ?: return@launch
                val feedTracksById = LibraryTrackResolver.buildFeedTracksByFeedId(snap.feedConfig)
                val resolved = CollectionRepository.resolveTracks(
                    allTracks = tracks,
                    collection = coll,
                    trashedIds = snap.trashedIds,
                    blacklistedIds = snap.blacklistedIds,
                    evalContext = snap.ruleEvalContext,
                    feedTracksByFeedId = feedTracksById,
                )
                if (resolved.isNotEmpty()) {
                    val queue = if (appOpenRule.shuffle) resolved.shuffled() else resolved
                    playbackRepository.playQueueImmediately(queue, 0)
                    AutoPlayStore.appendLog(appContext, "APP_OPEN", coll.label, "Started playlist")
                }
            }
        }
    }
}
