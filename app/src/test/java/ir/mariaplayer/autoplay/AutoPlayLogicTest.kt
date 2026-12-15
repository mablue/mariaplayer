package ir.mariaplayer.autoplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AutoPlayLogicTest {

    @Test
    fun configJsonRoundTripPreservesAllSections() {
        val original = AutoPlayConfig(
            deviceRules = listOf(
                DeviceRule(
                    id = "dev-1",
                    name = "Peugeot 206 BT",
                    address = "AA:BB:CC:DD:EE:FF",
                    kind = DeviceKind.CAR,
                    enabled = true,
                    connectAction = ConnectAction.SHUFFLE_COLLECTION,
                    targetCollectionId = "fav",
                    delaySeconds = 3,
                    autoVolumePercent = 85,
                    restoreVolumeOnDisconnect = true,
                    pauseOnDisconnect = true,
                    autoLaunchCarMode = true,
                )
            ),
            alarms = listOf(
                ScheduledAlarm(
                    id = "alm-1",
                    label = "Morning Wake",
                    enabled = true,
                    hour = 6,
                    minute = 45,
                    repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY, Calendar.FRIDAY),
                    isWakeAlarm = true,
                    collectionId = "music",
                    specificTrackId = 42L,
                    resumeLastPlayback = false,
                    shuffle = true,
                    fadeInSeconds = 30,
                    volumePercent = 70,
                    vibrate = false,
                    snoozeMinutes = 15,
                    autoStopMinutes = 30,
                ),
                ScheduledAlarm(
                    id = "alm-resume",
                    label = "Resume Podcast",
                    enabled = true,
                    hour = 8,
                    minute = 15,
                    resumeLastPlayback = true,
                    fadeInSeconds = 10,
                ),
            ),
            sensorRules = defaultSensorRules().map {
                if (it.type == TriggerType.PICKUP_MOTION) {
                    it.copy(enabled = true, sensitivity = 3, cooldownSeconds = 30, collectionId = "fav")
                } else it
            },
            global = AutoPlayGlobalSettings(
                masterEnabled = true,
                pauseOnAudioDisconnect = false,
                keepBackgroundMonitor = true,
                respectDndForSensors = true,
                quietHoursStartMin = 22 * 60,
                quietHoursEndMin = 6 * 60,
            ),
            activityLog = listOf(
                AutoPlayLogEntry(1_700_000_000_000L, "BT", "Peugeot 206 BT", "Playing")
            ),
        )

        val encoded = AutoPlayJson.encodeConfig(original)
        val decoded = AutoPlayJson.decodeConfig(encoded)

        assertEquals(original.deviceRules, decoded.deviceRules)
        assertEquals(original.alarms, decoded.alarms)
        assertEquals(original.global, decoded.global)
        assertEquals(original.activityLog, decoded.activityLog)
        val pickup = decoded.sensorRules.first { it.type == TriggerType.PICKUP_MOTION }
        assertTrue(pickup.enabled)
        assertEquals(3, pickup.sensitivity)
        assertEquals(30, pickup.cooldownSeconds)
        assertEquals("fav", pickup.collectionId)
    }

    @Test
    fun classifyDeviceKindDetectsCarsSpeakersAndHeadphones() {
        assertEquals(DeviceKind.CAR, classifyDeviceKind("Peugeot MyCar BT", 8))
        assertEquals(DeviceKind.CAR, classifyDeviceKind("Ford SYNC", 8))
        assertEquals(DeviceKind.SPEAKER, classifyDeviceKind("JBL Flip 6", 8))
        assertEquals(DeviceKind.HEADPHONES, classifyDeviceKind("Galaxy Buds Pro", 8))
        assertEquals(DeviceKind.WIRED_USB, classifyDeviceKind("USB DAC", 22))
    }

    @Test
    fun matchDeviceRulePrefersAddressThenNameThenCategory() {
        val rules = listOf(
            DeviceRule(
                id = "generic-car",
                name = "Any Car",
                address = null,
                kind = DeviceKind.CAR,
                connectAction = ConnectAction.RESUME_LAST,
            ),
            DeviceRule(
                id = "exact-mac",
                name = "My Kia",
                address = "11:22:33:44:55:66",
                kind = DeviceKind.CAR,
                connectAction = ConnectAction.PLAY_COLLECTION,
                targetCollectionId = "fav",
            ),
            DeviceRule(
                id = "disabled",
                name = "Disabled Buds",
                address = "99:88:77:66:55:44",
                kind = DeviceKind.HEADPHONES,
                enabled = false,
            ),
        )

        val exact = matchDeviceRule("Other Name", "11:22:33:44:55:66", DeviceKind.CAR, rules)
        assertEquals("exact-mac", exact?.id)

        val fallback = matchDeviceRule("Rental Car", "00:11:22:33:44:55", DeviceKind.CAR, rules)
        assertEquals("generic-car", fallback?.id)

        val disabled = matchDeviceRule("Disabled Buds", "99:88:77:66:55:44", DeviceKind.HEADPHONES, rules)
        assertNull(disabled)
    }

    @Test
    fun computeNextAlarmMillisSchedulesFutureOneShotAndRepeatingDays() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 11, 8, 0, 0) // Monday 08:00
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = baseCal.timeInMillis

        // One-shot later today (09:30)
        val sameDay = ScheduledAlarm(hour = 9, minute = 30, repeatDays = emptySet())
        val sameDayTarget = Calendar.getInstance().apply {
            timeInMillis = computeNextAlarmMillis(sameDay, nowMs)
        }
        assertEquals(11, sameDayTarget.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, sameDayTarget.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, sameDayTarget.get(Calendar.MINUTE))

        // One-shot earlier today (07:00) -> rolls to tomorrow May 12
        val nextDay = ScheduledAlarm(hour = 7, minute = 0, repeatDays = emptySet())
        val nextDayTarget = Calendar.getInstance().apply {
            timeInMillis = computeNextAlarmMillis(nextDay, nowMs)
        }
        assertEquals(12, nextDayTarget.get(Calendar.DAY_OF_MONTH))

        // Repeating on Wednesday only -> lands on May 13
        val wedOnly = ScheduledAlarm(hour = 7, minute = 15, repeatDays = setOf(Calendar.WEDNESDAY))
        val wedTarget = Calendar.getInstance().apply {
            timeInMillis = computeNextAlarmMillis(wedOnly, nowMs)
        }
        assertEquals(Calendar.WEDNESDAY, wedTarget.get(Calendar.DAY_OF_WEEK))
        assertEquals(13, wedTarget.get(Calendar.DAY_OF_MONTH))
        assertNotNull(wedTarget)
    }

    @Test
    fun quietHoursHandlesOvernightAndDaytimeWindows() {
        assertTrue(isWithinQuietHours(23 * 60 + 30, 23 * 60, 7 * 60))
        assertTrue(isWithinQuietHours(2 * 60, 23 * 60, 7 * 60))
        assertFalse(isWithinQuietHours(7 * 60 + 5, 23 * 60, 7 * 60))
        assertFalse(isWithinQuietHours(14 * 60, 23 * 60, 7 * 60))

        assertTrue(isWithinQuietHours(13 * 60, 12 * 60, 15 * 60))
        assertFalse(isWithinQuietHours(16 * 60, 12 * 60, 15 * 60))
    }
}
