package ir.mariaplayer.autoplay

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ir.mariaplayer.MainActivity
import ir.mariaplayer.R
import ir.mariaplayer.playback.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AutoPlayReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        val appCtx = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleIntent(appCtx, action, intent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleIntent(context: Context, action: String, intent: Intent) {
        when (action) {
            AlarmScheduler.ACTION_ALARM_TRIGGER -> {
                val alarmId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: return
                val isSnooze = intent.getBooleanExtra(AlarmScheduler.EXTRA_IS_SNOOZE, false)
                val config = AutoPlayStore.snapshot(context)
                if (!config.global.masterEnabled) return
                val alarm = config.alarms.firstOrNull { it.id == alarmId } ?: return
                if (!isSnooze && !alarm.enabled) return

                if (!isSnooze) {
                    if (alarm.repeatDays.isNotEmpty()) {
                        AlarmScheduler.scheduleAlarm(context, alarm)
                    } else {
                        AutoPlayStore.toggleAlarm(context, alarm.id, false)
                    }
                }

                val serviceIntent = PlaybackService.buildAlarmTriggerIntent(context, alarm.id, isSnooze)
                startPlaybackSafely(
                    context = context,
                    serviceIntent = serviceIntent,
                    fallbackTitle = alarm.label.ifBlank { "MariaPlayer Alarm" },
                    fallbackBody = "Tap to start scheduled music",
                )
            }

            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.TIME_SET",
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                val config = AutoPlayStore.snapshot(context)
                AlarmScheduler.syncAll(context, config)
            }

            BluetoothDevice.ACTION_ACL_CONNECTED,
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> {
                if (action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state != BluetoothProfile.STATE_CONNECTED) return
                }
                val config = AutoPlayStore.snapshot(context)
                if (!config.global.masterEnabled) return

                val device = extractBluetoothDevice(intent)
                val btAddress = device?.let { safeDeviceAddress(it) }
                val btName = device?.let { safeDeviceName(context, it) } ?: "Bluetooth Audio"
                val kind = classifyDeviceKind(btName, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
                val rule = matchDeviceRule(btName, btAddress, kind, config.deviceRules)
                val anyRule = config.sensorRules.firstOrNull { it.type == TriggerType.WIRED_OR_BT_ANY }

                val shouldTrigger = (rule != null && rule.connectAction != ConnectAction.DO_NOTHING) ||
                    (rule == null && anyRule?.enabled == true)
                if (!shouldTrigger) return

                val svcIntent = PlaybackService.buildDeviceConnectIntent(
                    context = context,
                    deviceName = btName,
                    deviceAddress = btAddress,
                    kind = kind.name,
                )
                startPlaybackSafely(
                    context = context,
                    serviceIntent = svcIntent,
                    fallbackTitle = btName,
                    fallbackBody = "Connected · Tap to start playback",
                )
            }

            Intent.ACTION_HEADSET_PLUG -> {
                val state = intent.getIntExtra("state", -1)
                if (state != 1) return
                val config = AutoPlayStore.snapshot(context)
                if (!config.global.masterEnabled) return
                val wiredName = intent.getStringExtra("name")?.takeIf { it.isNotBlank() } ?: "Wired Headphones"
                val kind = classifyDeviceKind(wiredName, AudioDeviceInfo.TYPE_WIRED_HEADSET)
                val rule = matchDeviceRule(wiredName, null, kind, config.deviceRules)
                val anyRule = config.sensorRules.firstOrNull { it.type == TriggerType.WIRED_OR_BT_ANY }
                val shouldTrigger = (rule != null && rule.connectAction != ConnectAction.DO_NOTHING) ||
                    (rule == null && anyRule?.enabled == true)
                if (!shouldTrigger) return

                val svcIntent = PlaybackService.buildDeviceConnectIntent(
                    context = context,
                    deviceName = wiredName,
                    deviceAddress = null,
                    kind = kind.name,
                )
                startPlaybackSafely(
                    context = context,
                    serviceIntent = svcIntent,
                    fallbackTitle = wiredName,
                    fallbackBody = "Connected · Tap to start playback",
                )
            }

            Intent.ACTION_POWER_CONNECTED -> {
                val config = AutoPlayStore.snapshot(context)
                if (!config.global.masterEnabled) return
                val chargerRule = config.sensorRules.firstOrNull {
                    it.type == TriggerType.CHARGER_CONNECTED && it.enabled
                } ?: return
                if (chargerRule.requireAudioDevice && !AudioDeviceHelper.isExternalAudioConnected(context)) {
                    AutoPlayStore.appendLog(context, "CHARGER", "Power connected", "Skipped (no audio device)")
                    return
                }
                val svcIntent = PlaybackService.buildSensorTriggerIntent(context, TriggerType.CHARGER_CONNECTED)
                startPlaybackSafely(
                    context = context,
                    serviceIntent = svcIntent,
                    fallbackTitle = "Charger Auto-Play",
                    fallbackBody = "Power connected · Tap to resume music",
                )
            }
        }
    }

    private fun startPlaybackSafely(
        context: Context,
        serviceIntent: Intent,
        fallbackTitle: String,
        fallbackBody: String,
    ) {
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (e: Exception) {
            postInteractiveFallbackNotification(context, serviceIntent, fallbackTitle, fallbackBody)
        }
    }

    private fun postInteractiveFallbackNotification(
        context: Context,
        serviceIntent: Intent,
        title: String,
        body: String,
    ) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                PROMPT_CHANNEL_ID,
                "Auto-Play Quick Prompt",
                NotificationManager.IMPORTANCE_HIGH,
            )
            nm.createNotificationChannel(ch)
        }
        val contentPi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                context,
                title.hashCode(),
                serviceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getActivity(
                context,
                title.hashCode(),
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val notif = NotificationCompat.Builder(context, PROMPT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_play_arrow)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPi)
            .build()
        try {
            nm.notify(PROMPT_NOTIFY_ID, notif)
        } catch (_: SecurityException) {
        }
    }

    private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    @SuppressLint("MissingPermission")
    private fun safeDeviceName(context: Context, device: BluetoothDevice): String? =
        if (AudioDeviceHelper.hasBluetoothConnectPermission(context)) {
            try { device.name } catch (_: SecurityException) { null }
        } else null

    private fun safeDeviceAddress(device: BluetoothDevice): String? =
        try { device.address } catch (_: SecurityException) { null }

    companion object {
        private const val PROMPT_CHANNEL_ID = "maria_autoplay_prompt"
        private const val PROMPT_NOTIFY_ID = 4102
    }
}
