package ir.mariaplayer.audio

import ir.mariaplayer.data.Track
import ir.mariaplayer.i18n.AppStrings
import kotlin.math.abs

data class AudioProfile(
    val trackId: Long,
    val durationMs: Long,
    val bpm: Int,
    val energy: Int,       // 0..100
    val brightness: Int,   // 0..100 (low = warm/dark, high = bright/crisp)
    val hookMs: Long,      // peak energy / chorus moment timestamp
    val waveform: List<Int> = emptyList(), // 24 normalized bars (0..100)
    val introEndMs: Long = 0L,             // end of silent/quiet intro (>2500ms if notable)
) {
    fun rhythmLabel(s: AppStrings): String = when {
        bpm <= 0 -> "—"
        bpm < 88 -> s.rhythmChill
        bpm < 116 -> s.rhythmGroove
        bpm < 138 -> s.rhythmUpbeat
        else -> s.rhythmFast
    }

    fun moodBadge(s: AppStrings): String = when {
        bpm <= 0 -> ""
        energy >= 70 && bpm >= 120 -> s.moodEnergetic
        energy <= 38 && bpm < 95 -> s.moodCalm
        brightness >= 62 && energy >= 50 -> s.moodBright
        brightness < 40 -> s.moodWarm
        else -> s.moodBalanced
    }

    val rhythmLabel: String
        get() = when {
            bpm <= 0 -> "—"
            bpm < 88 -> "Chill"
            bpm < 116 -> "Groove"
            bpm < 138 -> "Upbeat"
            else -> "Fast"
        }

    val moodBadge: String
        get() = when {
            bpm <= 0 -> ""
            energy >= 70 && bpm >= 120 -> "🔥 Energetic"
            energy <= 38 && bpm < 95 -> "🌙 Calm"
            brightness >= 62 && energy >= 50 -> "☀️ Bright"
            brightness < 40 -> "🎧 Warm"
            else -> "🎵 Balanced"
        }
}

enum class FlowMode {
    SMOOTH_FLOW,
    WARM_UP_PEAK,
    CHILL_DOWN,
    SIMILAR_VIBE;

    fun localizedLabel(s: AppStrings): String = when (this) {
        SMOOTH_FLOW -> s.flowSmooth
        WARM_UP_PEAK -> s.flowWarmUp
        CHILL_DOWN -> s.flowChillDown
        SIMILAR_VIBE -> s.flowSimilarVibe
    }

    fun shortLabel(s: AppStrings): String = when (this) {
        SMOOTH_FLOW -> s.flowSmooth.substringBefore(" (")
        WARM_UP_PEAK -> s.flowWarmUp.substringBefore(" (")
        CHILL_DOWN -> s.flowChillDown.substringBefore(" (")
        SIMILAR_VIBE -> s.flowSimilarVibe.substringBefore(" (")
    }
}

enum class FitVibe {
    BALANCED, WORKOUT, CHILL
}

data class AnalysisProgress(
    val active: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
)

object FlowQueueBuilder {
    fun buildFlow(
        tracks: List<Track>,
        profiles: Map<Long, AudioProfile>,
        mode: FlowMode,
        anchorTrackId: Long? = null,
    ): List<Track> {
        if (tracks.size <= 2) return tracks

        fun bpmOf(t: Track): Float = (profiles[t.id]?.bpm ?: 105).toFloat()
        fun energyOf(t: Track): Float = (profiles[t.id]?.energy ?: 50).toFloat()
        fun brightOf(t: Track): Float = (profiles[t.id]?.brightness ?: 50).toFloat()

        return when (mode) {
            FlowMode.WARM_UP_PEAK -> {
                val anchor = anchorTrackId?.let { id -> tracks.firstOrNull { it.id == id } }
                val rest = tracks.filter { it.id != anchor?.id }
                    .sortedWith(compareBy<Track> { bpmOf(it) * 0.7f + energyOf(it) * 0.6f }
                        .thenBy { it.title })
                if (anchor != null) listOf(anchor) + rest else rest
            }
            FlowMode.CHILL_DOWN -> {
                val anchor = anchorTrackId?.let { id -> tracks.firstOrNull { it.id == id } }
                val rest = tracks.filter { it.id != anchor?.id }
                    .sortedWith(compareByDescending<Track> { bpmOf(it) * 0.7f + energyOf(it) * 0.6f }
                        .thenBy { it.title })
                if (anchor != null) listOf(anchor) + rest else rest
            }
            FlowMode.SIMILAR_VIBE -> {
                val seed = anchorTrackId?.let { id -> tracks.firstOrNull { it.id == id } }
                    ?: tracks.first()
                val sBpm = bpmOf(seed)
                val sEng = energyOf(seed)
                val sBrt = brightOf(seed)
                val rest = tracks.filter { it.id != seed.id }
                    .sortedBy { cand ->
                        val rawBpm = abs(bpmOf(cand) - sBpm)
                        val halfBpm = abs(bpmOf(cand) * 2f - sBpm)
                        val dblBpm = abs(bpmOf(cand) - sBpm * 2f)
                        val bpmDist = minOf(rawBpm, halfBpm + 10f, dblBpm + 10f)
                        bpmDist * 1.1f + abs(energyOf(cand) - sEng) * 0.9f + abs(brightOf(cand) - sBrt) * 0.5f
                    }
                listOf(seed) + rest
            }
            FlowMode.SMOOTH_FLOW -> {
                val remaining = tracks.toMutableList()
                val startIdx = anchorTrackId?.let { id ->
                    remaining.indexOfFirst { it.id == id }.takeIf { it >= 0 }
                } ?: 0
                val result = ArrayList<Track>(tracks.size)
                var current = remaining.removeAt(startIdx)
                result.add(current)

                while (remaining.isNotEmpty()) {
                    val cBpm = bpmOf(current)
                    val cEnergy = energyOf(current)
                    var bestIdx = 0
                    var bestDist = Float.MAX_VALUE
                    for (i in remaining.indices) {
                        val cand = remaining[i]
                        val rawBpmDiff = abs(bpmOf(cand) - cBpm)
                        val halfDiff = abs(bpmOf(cand) * 2f - cBpm)
                        val doubleDiff = abs(bpmOf(cand) - cBpm * 2f)
                        val bpmDist = minOf(rawBpmDiff, halfDiff + 8f, doubleDiff + 8f)
                        val energyDist = abs(energyOf(cand) - cEnergy) * 0.8f
                        val dist = bpmDist + energyDist
                        if (dist < bestDist) {
                            bestDist = dist
                            bestIdx = i
                        }
                    }
                    current = remaining.removeAt(bestIdx)
                    result.add(current)
                }
                result
            }
        }
    }

    /**
     * Fit-to-Time Smart Mix: selects a subset of music tracks whose cumulative
     * duration closely fits [targetMinutes], tailored to [vibe], then arranges
     * them into a smooth BPM sequence.
     */
    fun buildFitToTime(
        tracks: List<Track>,
        profiles: Map<Long, AudioProfile>,
        targetMinutes: Int,
        vibe: FitVibe,
    ): List<Track> {
        val musicPool = tracks.filter { it.durationMs in 20_000L..12 * 60_000L }
        if (musicPool.isEmpty()) return emptyList()

        val targetMs = targetMinutes.coerceIn(5, 120) * 60_000L
        val scored = musicPool.sortedByDescending { t ->
            val p = profiles[t.id]
            when (vibe) {
                FitVibe.WORKOUT -> ((p?.bpm ?: 110) * 0.8f) + ((p?.energy ?: 50) * 1.2f)
                FitVibe.CHILL -> (200f - (p?.bpm ?: 100)) + (100f - (p?.energy ?: 50))
                FitVibe.BALANCED -> 100f - abs((p?.energy ?: 55) - 58) - abs((p?.bpm ?: 110) - 110) * 0.4f
            }
        }

        val picked = mutableListOf<Track>()
        var totalMs = 0L
        for (t in scored) {
            if (totalMs >= targetMs - 45_000L) break
            if (totalMs + t.durationMs <= targetMs + 90_000L || picked.isEmpty()) {
                picked += t
                totalMs += t.durationMs
            }
        }
        return if (picked.size <= 1) picked else buildFlow(picked, profiles, FlowMode.SMOOTH_FLOW)
    }
}
