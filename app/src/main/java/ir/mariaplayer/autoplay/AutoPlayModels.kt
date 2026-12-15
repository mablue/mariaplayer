package ir.mariaplayer.autoplay

import ir.mariaplayer.data.CollectionRepository
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

enum class DeviceKind {
    CAR,
    HEADPHONES,
    SPEAKER,
    WIRED_USB,
    OTHER,
}

enum class ConnectAction {
    RESUME_LAST,
    PLAY_COLLECTION,
    SHUFFLE_COLLECTION,
    DO_NOTHING,
}

data class DeviceRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val address: String? = null,
    val kind: DeviceKind = DeviceKind.OTHER,
    val enabled: Boolean = true,
    val connectAction: ConnectAction = ConnectAction.RESUME_LAST,
    val targetCollectionId: String = CollectionRepository.ALL_ID,
    val delaySeconds: Int = 2,
    val autoVolumePercent: Int? = null,
    val restoreVolumeOnDisconnect: Boolean = true,
    val pauseOnDisconnect: Boolean = true,
    val autoLaunchCarMode: Boolean = false,
)

data class ScheduledAlarm(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val enabled: Boolean = true,
    val hour: Int = 7,
    val minute: Int = 30,
    val repeatDays: Set<Int> = emptySet(), // Calendar.SUNDAY (1)..Calendar.SATURDAY (7); empty = one-shot
    val isWakeAlarm: Boolean = true,
    val collectionId: String = CollectionRepository.ALL_ID,
    val specificTrackId: Long? = null,
    val resumeLastPlayback: Boolean = false,
    val shuffle: Boolean = false,
    val fadeInSeconds: Int = 20,
    val volumePercent: Int = 75,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    val autoStopMinutes: Int = 0,
)

enum class TriggerType {
    PICKUP_MOTION,
    POCKET_OR_FLIP,
    CHARGER_CONNECTED,
    WIRED_OR_BT_ANY,
    APP_OPEN,
}

data class SensorTriggerRule(
    val type: TriggerType,
    val enabled: Boolean = false,
    val sensitivity: Int = 2, // 1 = Low, 2 = Medium, 3 = High
    val cooldownSeconds: Int = 15,
    val requireAudioDevice: Boolean = true,
    val collectionId: String? = null, // null = resume current/last queue
    val shuffle: Boolean = false,
)

data class AutoPlayGlobalSettings(
    val masterEnabled: Boolean = true,
    val pauseOnAudioDisconnect: Boolean = true,
    val keepBackgroundMonitor: Boolean = false,
    val respectDndForSensors: Boolean = true,
    val quietHoursStartMin: Int = 23 * 60,
    val quietHoursEndMin: Int = 7 * 60,
)

data class AutoPlayLogEntry(
    val timestampMs: Long,
    val source: String,
    val detail: String,
    val outcome: String,
)

data class ConnectedAudioDevice(
    val key: String,
    val name: String,
    val address: String? = null,
    val kind: DeviceKind = DeviceKind.OTHER,
    val isConnected: Boolean = false,
    val isBluetooth: Boolean = false,
    val audioType: Int = 0,
)

data class AutoPlayConfig(
    val deviceRules: List<DeviceRule> = emptyList(),
    val alarms: List<ScheduledAlarm> = emptyList(),
    val sensorRules: List<SensorTriggerRule> = defaultSensorRules(),
    val global: AutoPlayGlobalSettings = AutoPlayGlobalSettings(),
    val activityLog: List<AutoPlayLogEntry> = emptyList(),
) {
    fun hasAnyArmedAutomation(): Boolean {
        if (!global.masterEnabled) return false
        return alarms.any { it.enabled } ||
            deviceRules.any { it.enabled && it.connectAction != ConnectAction.DO_NOTHING } ||
            sensorRules.any { it.enabled } ||
            global.keepBackgroundMonitor
    }
}

fun defaultSensorRules(): List<SensorTriggerRule> = listOf(
    SensorTriggerRule(
        type = TriggerType.PICKUP_MOTION,
        enabled = false,
        sensitivity = 2,
        cooldownSeconds = 20,
        requireAudioDevice = true,
    ),
    SensorTriggerRule(
        type = TriggerType.POCKET_OR_FLIP,
        enabled = false,
        sensitivity = 2,
        cooldownSeconds = 5,
        requireAudioDevice = true,
    ),
    SensorTriggerRule(
        type = TriggerType.CHARGER_CONNECTED,
        enabled = false,
        sensitivity = 2,
        cooldownSeconds = 15,
        requireAudioDevice = false,
    ),
    SensorTriggerRule(
        type = TriggerType.WIRED_OR_BT_ANY,
        enabled = false,
        sensitivity = 2,
        cooldownSeconds = 5,
        requireAudioDevice = false,
    ),
    SensorTriggerRule(
        type = TriggerType.APP_OPEN,
        enabled = false,
        sensitivity = 2,
        cooldownSeconds = 10,
        requireAudioDevice = false,
    ),
)

// AudioDeviceInfo constants duplicated as plain Ints for pure-JVM testability:
// 3 = WIRED_HEADSET, 4 = WIRED_HEADPHONES, 5 = LINE_ANALOG, 6 = LINE_DIGITAL,
// 7 = BLUETOOTH_SCO, 8 = BLUETOOTH_A2DP, 11 = USB_DEVICE, 12 = USB_ACCESSORY,
// 22 = USB_HEADSET, 26 = BLE_HEADSET, 27 = BLE_SPEAKER
fun classifyDeviceKind(name: String, audioType: Int): DeviceKind {
    val n = name.lowercase()
    val carHints = listOf(
        "car", "auto", "sync", "uconnect", "carplay", "peugeot", "renault",
        "kia", "hyundai", "toyota", "bmw", "benz", "mercedes", "audi", "ford",
        "honda", "nissan", "mazda", "samand", "dena", "ikco", "saipa",
        "mycar", "handsfree", "bt-car", "vehicle", "خودرو", "ماشین", "پژو",
    )
    if (carHints.any { n.contains(it) }) return DeviceKind.CAR

    val speakerHints = listOf(
        "speaker", "jbl", "boom", "soundbar", "flip", "charge", "harman",
        "bose", "marshall", "echo", "home", "partybox", "اسپیکر",
    )
    if (speakerHints.any { n.contains(it) } || audioType == 27) return DeviceKind.SPEAKER

    val headphoneHints = listOf(
        "buds", "pod", "airpod", "headphone", "headset", "earphone", "tws",
        "sony wh", "sony wf", "qcy", "anker", "haylou", "redmi", "galaxy buds",
        "beats", "jabra", "sennheiser", "هدفون", "هندزفری", "ایرباد",
    )
    if (headphoneHints.any { n.contains(it) }) return DeviceKind.HEADPHONES

    return when (audioType) {
        3, 4 -> DeviceKind.HEADPHONES
        11, 12, 22, 5, 6 -> DeviceKind.WIRED_USB
        7, 8, 26 -> DeviceKind.HEADPHONES
        else -> DeviceKind.OTHER
    }
}

fun matchDeviceRule(
    deviceName: String,
    deviceAddress: String?,
    deviceKind: DeviceKind,
    rules: List<DeviceRule>,
): DeviceRule? {
    val enabled = rules.filter { it.enabled }
    if (enabled.isEmpty()) return null
    val addr = deviceAddress?.trim()?.takeIf { it.isNotEmpty() }
    if (addr != null) {
        enabled.firstOrNull { it.address.equals(addr, ignoreCase = true) }?.let { return it }
    }
    val cleanName = deviceName.trim()
    if (cleanName.isNotEmpty()) {
        enabled.firstOrNull {
            it.name.trim().equals(cleanName, ignoreCase = true)
        }?.let { return it }
    }
    return enabled.firstOrNull { it.address.isNullOrBlank() && it.kind == deviceKind }
}

fun computeNextAlarmMillis(
    alarm: ScheduledAlarm,
    nowMs: Long = System.currentTimeMillis(),
): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, alarm.hour.coerceIn(0, 23))
        set(Calendar.MINUTE, alarm.minute.coerceIn(0, 59))
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val validDays = alarm.repeatDays.filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
    if (validDays.isEmpty()) {
        if (cal.timeInMillis <= nowMs + 500L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }
    for (offset in 0..7) {
        val candidate = (cal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, offset)
        }
        val day = candidate.get(Calendar.DAY_OF_WEEK)
        if (day in validDays && candidate.timeInMillis > nowMs + 500L) {
            return candidate.timeInMillis
        }
    }
    cal.add(Calendar.DAY_OF_YEAR, 1)
    return cal.timeInMillis
}

fun isWithinQuietHours(minuteOfDay: Int, startMin: Int, endMin: Int): Boolean {
    val m = ((minuteOfDay % 1440) + 1440) % 1440
    val s = ((startMin % 1440) + 1440) % 1440
    val e = ((endMin % 1440) + 1440) % 1440
    if (s == e) return false
    return if (s < e) {
        m in s until e
    } else {
        m >= s || m < e
    }
}

object AutoPlayJson {

    fun encodeConfig(c: AutoPlayConfig): String = JSONObject().apply {
        put("deviceRules", JSONArray().apply {
            c.deviceRules.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("address", d.address ?: JSONObject.NULL)
                    put("kind", d.kind.name)
                    put("enabled", d.enabled)
                    put("connectAction", d.connectAction.name)
                    put("targetCollectionId", d.targetCollectionId)
                    put("delaySeconds", d.delaySeconds)
                    put("autoVolumePercent", d.autoVolumePercent ?: JSONObject.NULL)
                    put("restoreVolumeOnDisconnect", d.restoreVolumeOnDisconnect)
                    put("pauseOnDisconnect", d.pauseOnDisconnect)
                    put("autoLaunchCarMode", d.autoLaunchCarMode)
                })
            }
        })
        put("alarms", JSONArray().apply {
            c.alarms.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("label", a.label)
                    put("enabled", a.enabled)
                    put("hour", a.hour)
                    put("minute", a.minute)
                    put("repeatDays", JSONArray(a.repeatDays.sorted()))
                    put("isWakeAlarm", a.isWakeAlarm)
                    put("collectionId", a.collectionId)
                    put("specificTrackId", a.specificTrackId ?: JSONObject.NULL)
                    put("resumeLastPlayback", a.resumeLastPlayback)
                    put("shuffle", a.shuffle)
                    put("fadeInSeconds", a.fadeInSeconds)
                    put("volumePercent", a.volumePercent)
                    put("vibrate", a.vibrate)
                    put("snoozeMinutes", a.snoozeMinutes)
                    put("autoStopMinutes", a.autoStopMinutes)
                })
            }
        })
        put("sensorRules", JSONArray().apply {
            c.sensorRules.forEach { s ->
                put(JSONObject().apply {
                    put("type", s.type.name)
                    put("enabled", s.enabled)
                    put("sensitivity", s.sensitivity)
                    put("cooldownSeconds", s.cooldownSeconds)
                    put("requireAudioDevice", s.requireAudioDevice)
                    put("collectionId", s.collectionId ?: JSONObject.NULL)
                    put("shuffle", s.shuffle)
                })
            }
        })
        put("global", JSONObject().apply {
            put("masterEnabled", c.global.masterEnabled)
            put("pauseOnAudioDisconnect", c.global.pauseOnAudioDisconnect)
            put("keepBackgroundMonitor", c.global.keepBackgroundMonitor)
            put("respectDndForSensors", c.global.respectDndForSensors)
            put("quietHoursStartMin", c.global.quietHoursStartMin)
            put("quietHoursEndMin", c.global.quietHoursEndMin)
        })
        put("activityLog", JSONArray().apply {
            c.activityLog.take(60).forEach { e ->
                put(JSONObject().apply {
                    put("timestampMs", e.timestampMs)
                    put("source", e.source)
                    put("detail", e.detail)
                    put("outcome", e.outcome)
                })
            }
        })
    }.toString()

    fun decodeConfig(raw: String): AutoPlayConfig {
        if (raw.isBlank()) return AutoPlayConfig()
        return try {
            val root = JSONObject(raw)

            val devices = mutableListOf<DeviceRule>()
            root.optJSONArray("deviceRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val kind = enumOrDefault(o.optString("kind"), DeviceKind.OTHER)
                    val action = enumOrDefault(o.optString("connectAction"), ConnectAction.RESUME_LAST)
                    val addr = if (o.isNull("address")) null else o.optString("address").takeIf { it.isNotBlank() }
                    val vol = if (o.isNull("autoVolumePercent")) null else o.optInt("autoVolumePercent").coerceIn(0, 100)
                    devices += DeviceRule(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = o.optString("name", "Audio Device"),
                        address = addr,
                        kind = kind,
                        enabled = o.optBoolean("enabled", true),
                        connectAction = action,
                        targetCollectionId = o.optString("targetCollectionId", CollectionRepository.ALL_ID),
                        delaySeconds = o.optInt("delaySeconds", 2).coerceIn(0, 8),
                        autoVolumePercent = vol,
                        restoreVolumeOnDisconnect = o.optBoolean("restoreVolumeOnDisconnect", true),
                        pauseOnDisconnect = o.optBoolean("pauseOnDisconnect", true),
                        autoLaunchCarMode = o.optBoolean("autoLaunchCarMode", false),
                    )
                }
            }

            val alarms = mutableListOf<ScheduledAlarm>()
            root.optJSONArray("alarms")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val daysSet = LinkedHashSet<Int>()
                    o.optJSONArray("repeatDays")?.let { dArr ->
                        for (j in 0 until dArr.length()) {
                            val d = dArr.optInt(j, -1)
                            if (d in Calendar.SUNDAY..Calendar.SATURDAY) daysSet += d
                        }
                    }
                    val tid = if (o.isNull("specificTrackId")) null else o.optLong("specificTrackId", -1L).takeIf { it > 0L }
                    alarms += ScheduledAlarm(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        label = o.optString("label", ""),
                        enabled = o.optBoolean("enabled", true),
                        hour = o.optInt("hour", 7).coerceIn(0, 23),
                        minute = o.optInt("minute", 30).coerceIn(0, 59),
                        repeatDays = daysSet,
                        isWakeAlarm = o.optBoolean("isWakeAlarm", true),
                        collectionId = o.optString("collectionId", CollectionRepository.ALL_ID),
                        specificTrackId = tid,
                        resumeLastPlayback = o.optBoolean("resumeLastPlayback", false),
                        shuffle = o.optBoolean("shuffle", false),
                        fadeInSeconds = o.optInt("fadeInSeconds", 20).coerceIn(0, 60),
                        volumePercent = o.optInt("volumePercent", 75).coerceIn(10, 100),
                        vibrate = o.optBoolean("vibrate", true),
                        snoozeMinutes = o.optInt("snoozeMinutes", 10).coerceIn(5, 30),
                        autoStopMinutes = o.optInt("autoStopMinutes", 0).coerceIn(0, 120),
                    )
                }
            }

            val parsedSensors = HashMap<TriggerType, SensorTriggerRule>()
            root.optJSONArray("sensorRules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val type = enumOrNull<TriggerType>(o.optString("type")) ?: continue
                    val cid = if (o.isNull("collectionId")) null else o.optString("collectionId").takeIf { it.isNotBlank() }
                    parsedSensors[type] = SensorTriggerRule(
                        type = type,
                        enabled = o.optBoolean("enabled", false),
                        sensitivity = o.optInt("sensitivity", 2).coerceIn(1, 3),
                        cooldownSeconds = o.optInt("cooldownSeconds", 15).coerceIn(3, 180),
                        requireAudioDevice = o.optBoolean("requireAudioDevice", true),
                        collectionId = cid,
                        shuffle = o.optBoolean("shuffle", false),
                    )
                }
            }
            val mergedSensors = defaultSensorRules().map { def -> parsedSensors[def.type] ?: def }

            val gObj = root.optJSONObject("global")
            val global = if (gObj != null) {
                AutoPlayGlobalSettings(
                    masterEnabled = gObj.optBoolean("masterEnabled", true),
                    pauseOnAudioDisconnect = gObj.optBoolean("pauseOnAudioDisconnect", true),
                    keepBackgroundMonitor = gObj.optBoolean("keepBackgroundMonitor", false),
                    respectDndForSensors = gObj.optBoolean("respectDndForSensors", true),
                    quietHoursStartMin = gObj.optInt("quietHoursStartMin", 23 * 60).coerceIn(0, 1439),
                    quietHoursEndMin = gObj.optInt("quietHoursEndMin", 7 * 60).coerceIn(0, 1439),
                )
            } else AutoPlayGlobalSettings()

            val logs = mutableListOf<AutoPlayLogEntry>()
            root.optJSONArray("activityLog")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    logs += AutoPlayLogEntry(
                        timestampMs = o.optLong("timestampMs", 0L),
                        source = o.optString("source", "SYSTEM"),
                        detail = o.optString("detail", ""),
                        outcome = o.optString("outcome", ""),
                    )
                }
            }

            AutoPlayConfig(
                deviceRules = devices,
                alarms = alarms,
                sensorRules = mergedSensors,
                global = global,
                activityLog = logs,
            )
        } catch (_: Exception) {
            AutoPlayConfig()
        }
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(raw: String, fallback: E): E =
        enumOrNull<E>(raw) ?: fallback

    private inline fun <reified E : Enum<E>> enumOrNull(raw: String): E? =
        try {
            enumValueOf<E>(raw)
        } catch (_: Exception) {
            null
        }
}
