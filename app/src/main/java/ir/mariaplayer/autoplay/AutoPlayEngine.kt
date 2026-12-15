package ir.mariaplayer.autoplay

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.sqrt

class AutoPlayEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isCurrentlyPlaying: () -> Boolean,
    private val onPlayDeviceRule: suspend (DeviceRule, ConnectedAudioDevice) -> Unit,
    private val onPlaySensorRule: suspend (SensorTriggerRule, String) -> Unit,
    private val onPausePlayback: (reason: String) -> Unit,
    private val onCarModeRequested: (DeviceRule) -> Unit,
    private val onDevicesUpdated: (List<ConnectedAudioDevice>) -> Unit,
    private val onRuleSettled: (() -> Unit)? = null,
) : SensorEventListener {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var latestConfig: AutoPlayConfig = AutoPlayConfig()
    private var configJob: Job? = null

    private var knownConnected = LinkedHashMap<String, ConnectedAudioDevice>()
    private var callbackInitialized = false
    private val pendingConnectJobs = HashMap<String, Job>()
    private val recentDeviceTriggers = HashMap<String, Long>()
    private var savedPreviousMusicVolume: Int? = null
    private var activeVolumeOverrideRuleId: String? = null

    private var sensorRegistered = false
    private var lastTriggerMs = HashMap<TriggerType, Long>()
    private var wasFlatOrResting = false
    private var lastFlatTimestampMs = 0L
    private var lastAccelMag = 9.81f
    private var faceDownStartMs = 0L
    private var faceUpStartMs = 0L
    private var pausedByFlip = false
    private var sawFaceDown = false

    private val audioCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val current = AudioDeviceHelper.getConnectedOutputDevices(context)
            val currentMap = current.associateBy { it.key }
            if (!callbackInitialized) {
                callbackInitialized = true
                knownConnected.clear()
                knownConnected.putAll(currentMap)
                onDevicesUpdated(AudioDeviceHelper.getKnownAudioDevices(context))
                return
            }

            val newlyConnected = current.filter { it.key !in knownConnected }
            knownConnected.clear()
            knownConnected.putAll(currentMap)
            onDevicesUpdated(AudioDeviceHelper.getKnownAudioDevices(context))

            for (dev in newlyConnected) {
                scheduleDeviceConnect(dev)
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val current = AudioDeviceHelper.getConnectedOutputDevices(context)
            val currentMap = current.associateBy { it.key }
            val removed = knownConnected.values.filter { it.key !in currentMap }
            knownConnected.clear()
            knownConnected.putAll(currentMap)
            onDevicesUpdated(AudioDeviceHelper.getKnownAudioDevices(context))

            for (dev in removed) {
                handleDeviceDisconnected(dev, remainingCount = current.size)
            }
        }
    }

    fun start() {
        val initial = AudioDeviceHelper.getConnectedOutputDevices(context)
        knownConnected.clear()
        initial.forEach { knownConnected[it.key] = it }
        callbackInitialized = true
        onDevicesUpdated(AudioDeviceHelper.getKnownAudioDevices(context))

        audioManager?.registerAudioDeviceCallback(audioCallback, mainHandler)

        configJob = scope.launch {
            AutoPlayStore.observeConfig(context).collectLatest { cfg ->
                latestConfig = cfg
                syncSensorRegistration(cfg)
            }
        }
    }

    fun stop() {
        configJob?.cancel()
        configJob = null
        pendingConnectJobs.values.forEach { it.cancel() }
        pendingConnectJobs.clear()
        try {
            audioManager?.unregisterAudioDeviceCallback(audioCallback)
        } catch (_: Exception) {
        }
        unregisterSensors()
    }

    fun handleExternalConnectBroadcast(name: String, address: String?, kind: DeviceKind) {
        val current = AudioDeviceHelper.getConnectedOutputDevices(context)
        val matchedConnected = current.firstOrNull { dev ->
            (address != null && dev.address.equals(address, ignoreCase = true)) ||
                dev.name.equals(name, ignoreCase = true)
        }
        val synthetic = matchedConnected ?: ConnectedAudioDevice(
            key = address ?: "ext:${name.lowercase()}",
            name = name,
            address = address,
            kind = kind,
            isConnected = true,
            isBluetooth = kind != DeviceKind.WIRED_USB,
            audioType = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        )
        scheduleDeviceConnect(synthetic)
    }

    private fun scheduleDeviceConnect(device: ConnectedAudioDevice) {
        val cfg = latestConfig
        if (!cfg.global.masterEnabled) return

        val dedupKey = device.address?.uppercase() ?: device.name.lowercase()
        val now = SystemClock.elapsedRealtime()
        val prevTrigger = recentDeviceTriggers[dedupKey] ?: 0L
        if (now - prevTrigger < 7_000L) return
        recentDeviceTriggers[dedupKey] = now

        val specificRule = matchDeviceRule(device.name, device.address, device.kind, cfg.deviceRules)
        val genericRule = cfg.sensorRules.firstOrNull { it.type == TriggerType.WIRED_OR_BT_ANY && it.enabled }

        if ((specificRule == null && genericRule == null) || (specificRule != null && !specificRule.enabled)) {
            onRuleSettled?.invoke()
            return
        }

        pendingConnectJobs[device.key]?.cancel()
        pendingConnectJobs[device.key] = scope.launch {
            try {
                val delaySec = specificRule?.delaySeconds ?: 1
                if (delaySec > 0) delay(delaySec * 1_000L)

                // Verify still connected if detectable, or allow if Bluetooth broadcast just happened
                val liveConnected = AudioDeviceHelper.getConnectedOutputDevices(context)
                val stillPresent = liveConnected.isEmpty() || liveConnected.any {
                    it.key == device.key ||
                        (device.address != null && it.address.equals(device.address, ignoreCase = true)) ||
                        it.name.equals(device.name, ignoreCase = true)
                }
                if (!stillPresent && liveConnected.isNotEmpty()) {
                    AutoPlayStore.appendLog(context, "BT", device.name, "Cancelled (disconnected during delay)")
                    return@launch
                }

                if (specificRule != null) {
                    specificRule.autoVolumePercent?.let { pct ->
                        applyDeviceVolume(pct, specificRule.id)
                    }
                    if (specificRule.connectAction != ConnectAction.DO_NOTHING) {
                        onPlayDeviceRule(specificRule, device)
                    } else {
                        AutoPlayStore.appendLog(context, "DEVICE", device.name, "Connected (No-play rule)")
                    }
                    if (specificRule.autoLaunchCarMode) {
                        onCarModeRequested(specificRule)
                    }
                } else if (genericRule != null) {
                    onPlaySensorRule(genericRule, device.name)
                }
            } finally {
                onRuleSettled?.invoke()
            }
        }
    }

    private fun handleDeviceDisconnected(device: ConnectedAudioDevice, remainingCount: Int) {
        pendingConnectJobs.remove(device.key)?.cancel()
        val cfg = latestConfig
        val rule = matchDeviceRule(device.name, device.address, device.kind, cfg.deviceRules)

        if (rule != null && rule.restoreVolumeOnDisconnect && activeVolumeOverrideRuleId == rule.id) {
            restorePreviousVolume()
        }

        if (!cfg.global.masterEnabled) return
        val shouldPause = rule?.pauseOnDisconnect ?: cfg.global.pauseOnAudioDisconnect
        if (shouldPause && remainingCount == 0 && isCurrentlyPlaying()) {
            onPausePlayback("Disconnected: ${device.name}")
            scope.launch(Dispatchers.IO) {
                AutoPlayStore.appendLog(context, "DISCONNECT", device.name, "Playback paused")
            }
        }
    }

    private fun applyDeviceVolume(percent: Int, ruleId: String) {
        val am = audioManager ?: return
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (maxVol <= 0) return
        if (savedPreviousMusicVolume == null) {
            savedPreviousMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
        activeVolumeOverrideRuleId = ruleId
        val target = ((percent.coerceIn(0, 100) / 100f) * maxVol).toInt().coerceIn(0, maxVol)
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: SecurityException) {
        }
    }

    private fun restorePreviousVolume() {
        val am = audioManager ?: return
        val prev = savedPreviousMusicVolume ?: return
        savedPreviousMusicVolume = null
        activeVolumeOverrideRuleId = null
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
        } catch (_: SecurityException) {
        }
    }

    private fun syncSensorRegistration(cfg: AutoPlayConfig) {
        val needSensors = cfg.global.masterEnabled && cfg.sensorRules.any {
            it.enabled && (it.type == TriggerType.PICKUP_MOTION || it.type == TriggerType.POCKET_OR_FLIP)
        }
        if (needSensors && !sensorRegistered) {
            val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (accel != null) {
                sensorManager?.registerListener(this, accel, SensorManager.SENSOR_DELAY_NORMAL)
                sensorRegistered = true
            }
        } else if (!needSensors && sensorRegistered) {
            unregisterSensors()
        }
    }

    private fun unregisterSensors() {
        if (!sensorRegistered) return
        try {
            sensorManager?.unregisterListener(this)
        } catch (_: Exception) {
        }
        sensorRegistered = false
        wasFlatOrResting = false
        faceDownStartMs = 0L
        faceUpStartMs = 0L
        sawFaceDown = false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val cfg = latestConfig
        if (!cfg.global.masterEnabled) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val mag = sqrt(x * x + y * y + z * z)
        val delta = abs(mag - lastAccelMag)
        lastAccelMag = mag
        val now = SystemClock.elapsedRealtime()

        // 1. Pick-Up / Lift Detection
        val pickupRule = cfg.sensorRules.firstOrNull {
            it.type == TriggerType.PICKUP_MOTION && it.enabled
        }
        if (pickupRule != null) {
            val isRestingFlat = abs(z) > 8.2f && abs(x) < 2.8f && abs(y) < 2.8f && delta < 0.9f
            if (isRestingFlat) {
                wasFlatOrResting = true
                lastFlatTimestampMs = now
            } else if (wasFlatOrResting && (now - lastFlatTimestampMs) < 3_500L) {
                val liftDeltaThreshold = when (pickupRule.sensitivity) {
                    3 -> 1.8f
                    2 -> 2.7f
                    else -> 3.8f
                }
                val isLiftedUpright = y > 4.2f && abs(z) < 7.5f
                if ((isLiftedUpright || delta >= liftDeltaThreshold) && !isCurrentlyPlaying()) {
                    wasFlatOrResting = false
                    if (canFireSensorRule(pickupRule, cfg.global, now)) {
                        lastTriggerMs[TriggerType.PICKUP_MOTION] = now
                        scope.launch {
                            onPlaySensorRule(pickupRule, "Device lifted")
                        }
                    }
                }
            } else if ((now - lastFlatTimestampMs) >= 3_500L) {
                wasFlatOrResting = false
            }
        }

        // 2. Flip / Face-Down Gesture
        val flipRule = cfg.sensorRules.firstOrNull {
            it.type == TriggerType.POCKET_OR_FLIP && it.enabled
        }
        if (flipRule != null) {
            val faceDown = z < -8.2f && abs(x) < 3.4f && abs(y) < 3.4f
            val faceUp = z > 7.8f && abs(x) < 3.8f && abs(y) < 3.8f
            val holdMs = when (flipRule.sensitivity) {
                3 -> 400L
                2 -> 650L
                else -> 950L
            }

            if (faceDown) {
                faceUpStartMs = 0L
                if (faceDownStartMs == 0L) faceDownStartMs = now
                if (!sawFaceDown && (now - faceDownStartMs) >= holdMs) {
                    sawFaceDown = true
                    if (isCurrentlyPlaying()) {
                        pausedByFlip = true
                        onPausePlayback("Flipped face-down")
                        scope.launch(Dispatchers.IO) {
                            AutoPlayStore.appendLog(context, "FLIP", "Face-down", "Playback paused")
                        }
                    }
                }
            } else if (faceUp) {
                faceDownStartMs = 0L
                if (faceUpStartMs == 0L) faceUpStartMs = now
                if (sawFaceDown && (now - faceUpStartMs) >= holdMs) {
                    sawFaceDown = false
                    if (pausedByFlip && !isCurrentlyPlaying() && canFireSensorRule(flipRule, cfg.global, now)) {
                        pausedByFlip = false
                        lastTriggerMs[TriggerType.POCKET_OR_FLIP] = now
                        scope.launch {
                            onPlaySensorRule(flipRule, "Flipped face-up")
                        }
                    }
                    pausedByFlip = false
                }
            } else {
                faceDownStartMs = 0L
                faceUpStartMs = 0L
            }
        }
    }

    private fun canFireSensorRule(
        rule: SensorTriggerRule,
        global: AutoPlayGlobalSettings,
        nowElapsedMs: Long,
    ): Boolean {
        val last = lastTriggerMs[rule.type] ?: 0L
        if (nowElapsedMs - last < rule.cooldownSeconds * 1_000L) return false

        if (global.respectDndForSensors) {
            val cal = Calendar.getInstance()
            val minOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            if (isWithinQuietHours(minOfDay, global.quietHoursStartMin, global.quietHoursEndMin)) {
                return false
            }
        }

        if (rule.requireAudioDevice && !AudioDeviceHelper.isExternalAudioConnected(context)) {
            return false
        }
        return true
    }
}
