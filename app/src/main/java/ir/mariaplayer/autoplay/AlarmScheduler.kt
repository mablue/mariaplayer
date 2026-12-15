package ir.mariaplayer.autoplay

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import ir.mariaplayer.MainActivity

object AlarmScheduler {

    const val ACTION_ALARM_TRIGGER = "ir.mariaplayer.autoplay.ACTION_ALARM_TRIGGER"
    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    fun openExactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun scheduleAlarm(context: Context, alarm: ScheduledAlarm, nowMs: Long = System.currentTimeMillis()): Long? {
        cancelAlarm(context, alarm.id)
        if (!alarm.enabled) return null

        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return null
        val triggerAt = computeNextAlarmMillis(alarm, nowMs)
        val pi = alarmPendingIntent(context, alarm.id, isSnooze = false)
        dispatchToAlarmManager(context, am, triggerAt, alarm.isWakeAlarm, pi)
        return triggerAt
    }

    fun scheduleSnooze(context: Context, alarmId: String, snoozeMinutes: Int): Long? {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return null
        val triggerAt = System.currentTimeMillis() + snoozeMinutes.coerceIn(1, 60) * 60_000L
        val pi = alarmPendingIntent(context, alarmId, isSnooze = true)
        dispatchToAlarmManager(context, am, triggerAt, isWakeAlarm = true, pi = pi)
        return triggerAt
    }

    fun cancelAlarm(context: Context, alarmId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmPendingIntent(context, alarmId, isSnooze = false))
        am.cancel(alarmPendingIntent(context, alarmId, isSnooze = true))
    }

    suspend fun syncAll(context: Context, config: AutoPlayConfig) {
        val enabledMaster = config.global.masterEnabled
        for (alarm in config.alarms) {
            if (enabledMaster && alarm.enabled) {
                scheduleAlarm(context, alarm)
            } else {
                cancelAlarm(context, alarm.id)
            }
        }
    }

    private fun dispatchToAlarmManager(
        context: Context,
        am: AlarmManager,
        triggerAt: Long,
        isWakeAlarm: Boolean,
        pi: PendingIntent,
    ) {
        val canExact = canScheduleExactAlarms(context)
        try {
            when {
                isWakeAlarm && canExact -> {
                    val showIntent = PendingIntent.getActivity(
                        context,
                        9910,
                        Intent(context, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), pi)
                }
                canExact -> {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
                else -> {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    private fun alarmPendingIntent(
        context: Context,
        alarmId: String,
        isSnooze: Boolean,
    ): PendingIntent {
        val intent = Intent(context, AutoPlayReceiver::class.java).apply {
            action = ACTION_ALARM_TRIGGER
            putExtra(EXTRA_ALARM_ID, alarmId)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
        }
        val reqCode = ((if (isSnooze) "snooze_" else "alarm_") + alarmId).hashCode()
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
