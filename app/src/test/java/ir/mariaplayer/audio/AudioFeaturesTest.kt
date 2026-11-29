package ir.mariaplayer.audio

import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppLanguage
import ir.mariaplayer.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFeaturesTest {

    private fun track(id: Long, title: String, durationMs: Long = 200_000L) = Track(
        id = id,
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = durationMs,
        contentUri = "content://media/external/audio/media/$id",
    )

    private fun profile(id: Long, bpm: Int, energy: Int, brightness: Int = 50) = AudioProfile(
        trackId = id,
        durationMs = 200_000L,
        bpm = bpm,
        energy = energy,
        brightness = brightness,
        hookMs = 60_000L,
    )

    @Test
    fun tempoRuleMatchesRange() {
        val t = track(1L, "Fast Song")
        val p = profile(1L, bpm = 136, energy = 80)
        assertTrue(CollectionRule.Tempo(minBpm = 128, maxBpm = 145).matches(t, p))
        assertFalse(CollectionRule.Tempo(minBpm = 140).matches(t, p))
        assertFalse(CollectionRule.Tempo(minBpm = 80, maxBpm = 120).matches(t, p))
        assertFalse(CollectionRule.Tempo(minBpm = 80).matches(t, null))
    }

    @Test
    fun energyAndBrightnessAndCombinatorWork() {
        val t = track(2L, "Warm Chill")
        val p = profile(2L, bpm = 82, energy = 35, brightness = 30)
        val rule = CollectionRule.And(
            listOf(
                CollectionRule.Tempo(maxBpm = 90),
                CollectionRule.Energy(maxEnergy = 45),
                CollectionRule.Brightness(maxBrightness = 40),
            )
        )
        assertTrue(rule.matches(t, p))
        assertFalse(rule.matches(t, profile(2L, bpm = 82, energy = 75, brightness = 30)))
    }

    @Test
    fun flowQueueBuilderKeepsAnchorFirstAndOrdersSmoothly() {
        val t1 = track(1L, "Chill")
        val t2 = track(2L, "Fast")
        val t3 = track(3L, "Mid")
        val profiles = mapOf(
            1L to profile(1L, bpm = 75, energy = 30),
            2L to profile(2L, bpm = 148, energy = 90),
            3L to profile(3L, bpm = 108, energy = 55),
        )
        val smooth = FlowQueueBuilder.buildFlow(
            listOf(t1, t2, t3), profiles, FlowMode.SMOOTH_FLOW, anchorTrackId = 1L
        )
        assertEquals(listOf(1L, 3L, 2L), smooth.map { it.id })

        val chillDown = FlowQueueBuilder.buildFlow(
            listOf(t1, t2, t3), profiles, FlowMode.CHILL_DOWN, anchorTrackId = null
        )
        assertEquals(listOf(2L, 3L, 1L), chillDown.map { it.id })
    }

    @Test
    fun similarVibeRadioRanksClosestAcousticsFirst() {
        val seed = track(1L, "Seed")
        val close = track(2L, "Close")
        val far = track(3L, "Far")
        val profiles = mapOf(
            1L to profile(1L, bpm = 120, energy = 72, brightness = 60),
            2L to profile(2L, bpm = 122, energy = 70, brightness = 58),
            3L to profile(3L, bpm = 74, energy = 25, brightness = 30),
        )
        val radio = FlowQueueBuilder.buildFlow(
            listOf(seed, far, close), profiles, FlowMode.SIMILAR_VIBE, anchorTrackId = 1L
        )
        assertEquals(listOf(1L, 2L, 3L), radio.map { it.id })
    }

    @Test
    fun fitToTimeBuildsDurationMatchedVibeMix() {
        val tracks = (1L..8L).map { idx ->
            track(idx, "Track $idx", durationMs = 180_000L) // 3 min each
        }
        val profiles = mapOf(
            1L to profile(1L, bpm = 145, energy = 90),
            2L to profile(2L, bpm = 140, energy = 88),
            3L to profile(3L, bpm = 136, energy = 82),
            4L to profile(4L, bpm = 75, energy = 25),
            5L to profile(5L, bpm = 80, energy = 30),
            6L to profile(6L, bpm = 110, energy = 55),
            7L to profile(7L, bpm = 112, energy = 58),
            8L to profile(8L, bpm = 132, energy = 80),
        )
        // Request ~9 minutes workout -> should pick 3 tracks and prioritize high energy/BPM
        val workoutMix = FlowQueueBuilder.buildFitToTime(tracks, profiles, targetMinutes = 9, vibe = FitVibe.WORKOUT)
        assertEquals(3, workoutMix.size)
        assertTrue(workoutMix.all { (profiles[it.id]?.energy ?: 0) >= 80 })
    }

    @Test
    fun localizationResolvesRtlAndStringsCorrectly() {
        assertTrue(AppLanguage.FA.isRtl)
        assertTrue(AppLanguage.AR.isRtl)
        assertFalse(AppLanguage.EN.isRtl)
        assertFalse(AppLanguage.TR.isRtl)
        assertEquals("MariaPlayer", stringsFor(AppLanguage.EN).appName)
        assertEquals("دسترسی به کتابخانه موسیقی", stringsFor(AppLanguage.FA).permissionTitle)
    }
}
