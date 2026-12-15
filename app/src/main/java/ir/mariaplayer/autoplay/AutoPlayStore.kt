package ir.mariaplayer.autoplay

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.autoPlayDataStore by preferencesDataStore(name = "autoplay_v1")

object AutoPlayStore {
    private val KEY_CONFIG = stringPreferencesKey("autoplay_config_json")
    private const val MAX_LOG_ENTRIES = 60

    fun observeConfig(context: Context): Flow<AutoPlayConfig> =
        context.autoPlayDataStore.data.map { prefs ->
            AutoPlayJson.decodeConfig(prefs[KEY_CONFIG].orEmpty())
        }

    suspend fun snapshot(context: Context): AutoPlayConfig =
        observeConfig(context).first()

    suspend fun saveDeviceRule(context: Context, rule: DeviceRule) {
        updateConfig(context) { cur ->
            val exists = cur.deviceRules.any { it.id == rule.id }
            val next = if (exists) {
                cur.deviceRules.map { if (it.id == rule.id) rule else it }
            } else {
                cur.deviceRules + rule
            }
            cur.copy(deviceRules = next)
        }
    }

    suspend fun deleteDeviceRule(context: Context, ruleId: String) {
        updateConfig(context) { cur ->
            cur.copy(deviceRules = cur.deviceRules.filterNot { it.id == ruleId })
        }
    }

    suspend fun saveAlarm(context: Context, alarm: ScheduledAlarm) {
        updateConfig(context) { cur ->
            val exists = cur.alarms.any { it.id == alarm.id }
            val next = if (exists) {
                cur.alarms.map { if (it.id == alarm.id) alarm else it }
            } else {
                cur.alarms + alarm
            }.sortedWith(compareBy<ScheduledAlarm> { it.hour }.thenBy { it.minute })
            cur.copy(alarms = next)
        }
    }

    suspend fun deleteAlarm(context: Context, alarmId: String) {
        updateConfig(context) { cur ->
            cur.copy(alarms = cur.alarms.filterNot { it.id == alarmId })
        }
    }

    suspend fun toggleAlarm(context: Context, alarmId: String, enabled: Boolean) {
        updateConfig(context) { cur ->
            cur.copy(
                alarms = cur.alarms.map {
                    if (it.id == alarmId) it.copy(enabled = enabled) else it
                }
            )
        }
    }

    suspend fun saveSensorRule(context: Context, rule: SensorTriggerRule) {
        updateConfig(context) { cur ->
            val next = cur.sensorRules.map {
                if (it.type == rule.type) rule else it
            }
            cur.copy(sensorRules = next)
        }
    }

    suspend fun updateGlobalSettings(
        context: Context,
        transform: (AutoPlayGlobalSettings) -> AutoPlayGlobalSettings,
    ) {
        updateConfig(context) { cur ->
            cur.copy(global = transform(cur.global))
        }
    }

    suspend fun appendLog(
        context: Context,
        source: String,
        detail: String,
        outcome: String,
    ) {
        val entry = AutoPlayLogEntry(
            timestampMs = System.currentTimeMillis(),
            source = source,
            detail = detail,
            outcome = outcome,
        )
        updateConfig(context) { cur ->
            cur.copy(activityLog = (listOf(entry) + cur.activityLog).take(MAX_LOG_ENTRIES))
        }
    }

    suspend fun clearLog(context: Context) {
        updateConfig(context) { cur -> cur.copy(activityLog = emptyList()) }
    }

    private suspend fun updateConfig(
        context: Context,
        transform: (AutoPlayConfig) -> AutoPlayConfig,
    ) {
        context.autoPlayDataStore.edit { prefs ->
            val current = AutoPlayJson.decodeConfig(prefs[KEY_CONFIG].orEmpty())
            val next = transform(current)
            prefs[KEY_CONFIG] = AutoPlayJson.encodeConfig(next)
        }
    }
}
