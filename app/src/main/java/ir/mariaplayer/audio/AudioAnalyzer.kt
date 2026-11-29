package ir.mariaplayer.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import ir.mariaplayer.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Android on-device acoustic analyzer using MediaExtractor + MediaCodec.
 * Zero external dependencies. Decodes short representative slices (~12s total)
 * to estimate BPM (tempo), acoustic energy, spectral brightness, chorus hook
 * position, and a compact 24-bar waveform envelope.
 */
object AudioAnalyzer {

    private const val FRAME_HZ = 100 // 10ms energy frames
    private const val MIN_BPM = 58
    private const val MAX_BPM = 186

    suspend fun analyze(context: Context, track: Track): AudioProfile? = withContext(Dispatchers.IO) {
        if (track.durationMs in 1L..5_999L) {
            return@withContext AudioProfile(
                trackId = track.id,
                durationMs = track.durationMs,
                bpm = 100,
                energy = 50,
                brightness = 50,
                hookMs = track.durationMs / 2L,
                waveform = List(24) { 45 },
            )
        }
        val uri = runCatching { Uri.parse(track.contentUri) }.getOrNull() ?: return@withContext null
        runCatching { analyzeUri(context, uri, track.id, track.durationMs) }.getOrNull()
    }

    private fun analyzeUri(
        context: Context,
        uri: Uri,
        trackId: Long,
        fallbackDurationMs: Long,
    ): AudioProfile? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    format = f
                    break
                }
            }
            if (audioTrackIdx < 0 || format == null) return null
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            extractor.selectTrack(audioTrackIdx)

            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                fallbackDurationMs * 1000L
            }
            val durationMs = max(fallbackDurationMs, durationUs / 1000L)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var sampleRate = format.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
            var channels = format.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1).coerceAtLeast(1)

            // Main 11s window around 28% for accurate BPM autocorrelation + brightness
            val mainStartUs = if (durationUs > 25_000_000L) (durationUs * 28L) / 100L else 0L
            val mainSlice = decodeSlice(
                extractor = extractor,
                codec = codec,
                startUs = mainStartUs,
                windowMs = 11_000L,
                initialSampleRate = sampleRate,
                initialChannels = channels,
            )
            sampleRate = mainSlice.sampleRate
            channels = mainSlice.channels

            if (mainSlice.frameEnergies.size < 120) return null

            // Quick 1.8s energy probes at 48% and 68% to find peak chorus hook timestamp
            var bestHookMs = (mainStartUs / 1000L) + findPeakSubWindowMs(mainSlice.frameEnergies)
            var bestHookEnergy = averageTopFraction(mainSlice.frameEnergies, 0.35f)

            if (durationUs > 45_000_000L) {
                for (pct in intArrayOf(48, 68)) {
                    val probeStartUs = (durationUs * pct.toLong()) / 100L
                    val probe = decodeSlice(
                        extractor = extractor,
                        codec = codec,
                        startUs = probeStartUs,
                        windowMs = 1_800L,
                        initialSampleRate = sampleRate,
                        initialChannels = channels,
                    )
                    if (probe.frameEnergies.size >= 40) {
                        val e = averageTopFraction(probe.frameEnergies, 0.4f)
                        if (e > bestHookEnergy) {
                            bestHookEnergy = e
                            bestHookMs = probeStartUs / 1000L
                        }
                    }
                }
            }

            val bpm = estimateBpm(mainSlice.frameEnergies)
            val energyScore = computeEnergyScore(mainSlice.rmsMean, mainSlice.peakRms)
            val brightnessScore = computeBrightnessScore(mainSlice.zcrMean)
            val waveform = downsampleWaveform(mainSlice.frameEnergies, 24)
            val clampedHook = bestHookMs.coerceIn(0L, max(0L, durationMs - 5_000L))

            // Quick 16s intro scan from 0ms to find silent/quiet intro length
            var introEndMs = 0L
            if (durationUs > 25_000_000L && mainSlice.rmsMean > 0.015f) {
                val introSlice = decodeSlice(
                    extractor = extractor,
                    codec = codec,
                    startUs = 0L,
                    windowMs = 16_000L,
                    initialSampleRate = sampleRate,
                    initialChannels = channels,
                )
                val threshold = max(0.008f, mainSlice.rmsMean * 0.16f)
                introEndMs = detectIntroEndMs(introSlice.frameEnergies, threshold)
            }

            return AudioProfile(
                trackId = trackId,
                durationMs = durationMs,
                bpm = bpm,
                energy = energyScore,
                brightness = brightnessScore,
                hookMs = clampedHook,
                waveform = waveform,
                introEndMs = introEndMs,
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private data class DecodedSlice(
        val frameEnergies: FloatArray,
        val rmsMean: Float,
        val peakRms: Float,
        val zcrMean: Float,
        val sampleRate: Int,
        val channels: Int,
    )

    private fun decodeSlice(
        extractor: MediaExtractor,
        codec: MediaCodec,
        startUs: Long,
        windowMs: Long,
        initialSampleRate: Int,
        initialChannels: Int,
    ): DecodedSlice {
        codec.flush()
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        var sampleRate = initialSampleRate
        var channels = initialChannels
        val maxFrames = ((windowMs * FRAME_HZ) / 1000L).toInt().coerceIn(50, 1400)
        val energies = FloatArray(maxFrames)
        var frameIdx = 0

        var samplesPerFrame = (sampleRate / FRAME_HZ).coerceAtLeast(1)
        var frameSumSq = 0.0
        var frameCount = 0
        var prevSign = false
        var zcrSum = 0L
        var totalSamples = 0L
        var rmsSum = 0.0
        var peakRms = 0f

        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var iterations = 0
        val endUs = startUs + windowMs * 1000L

        while (!outputDone && frameIdx < maxFrames && iterations < 2500) {
            iterations++
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(4_000L)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)
                    if (buf != null) {
                        val size = extractor.readSampleData(buf, 0)
                        val pts = extractor.sampleTime
                        if (size < 0 || (pts > endUs && pts > startUs)) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0, 0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, pts, 0)
                            extractor.advance()
                        }
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, 4_000L)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val outFmt = codec.outputFormat
                    sampleRate = outFmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                    channels = outFmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channels)
                        .coerceAtLeast(1)
                    samplesPerFrame = (sampleRate / FRAME_HZ).coerceAtLeast(1)
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val totalShorts = shorts.remaining()
                        val step = channels * 2 // downsample 2x for speed
                        var i = 0
                        while (i < totalShorts && frameIdx < maxFrames) {
                            val s = shorts.get(i) / 32768f
                            val sign = s >= 0f
                            if (sign != prevSign) zcrSum++
                            prevSign = sign
                            frameSumSq += (s * s)
                            frameCount++
                            totalSamples++

                            if (frameCount >= (samplesPerFrame / 2).coerceAtLeast(1)) {
                                val rms = sqrt((frameSumSq / frameCount).toFloat())
                                energies[frameIdx++] = rms
                                rmsSum += rms
                                if (rms > peakRms) peakRms = rms
                                frameSumSq = 0.0
                                frameCount = 0
                            }
                            i += step
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }
        }

        val actualEnergies = if (frameIdx == energies.size) energies else energies.copyOf(frameIdx)
        val rmsMean = if (frameIdx > 0) (rmsSum / frameIdx).toFloat() else 0f
        val zcrMean = if (totalSamples > 0) (zcrSum.toFloat() / totalSamples.toFloat()) else 0f
        return DecodedSlice(actualEnergies, rmsMean, peakRms, zcrMean, sampleRate, channels)
    }

    private fun estimateBpm(energies: FloatArray): Int {
        if (energies.size < 160) return 105
        // Log-compressed onset energy flux
        val flux = FloatArray(energies.size)
        for (i in 1 until energies.size) {
            val prev = ln(1f + 20f * energies[i - 1])
            val curr = ln(1f + 20f * energies[i])
            flux[i] = max(0f, curr - prev)
        }
        // Subtract local moving average (window ~250ms)
        val detrended = FloatArray(flux.size)
        val win = 12
        for (i in flux.indices) {
            val lo = max(0, i - win)
            val hi = min(flux.lastIndex, i + win)
            var sum = 0f
            for (j in lo..hi) sum += flux[j]
            val mean = sum / (hi - lo + 1)
            detrended[i] = max(0f, flux[i] - mean)
        }

        // Autocorrelation across lags for 58..186 BPM
        val minLag = (FRAME_HZ * 60) / MAX_BPM
        val maxLag = ((FRAME_HZ * 60) / MIN_BPM).coerceAtMost(detrended.size / 2)
        if (maxLag <= minLag) return 105

        var bestBpm = 112
        var bestScore = -1f
        for (lag in minLag..maxLag) {
            var acf = 0f
            val limit = detrended.size - lag
            for (i in 0 until limit) {
                acf += detrended[i] * detrended[i + lag]
            }
            acf /= max(1, limit)
            val bpm = (FRAME_HZ * 60f) / lag
            // Gentle perceptual prior centered at ~116 BPM avoids octave halving/doubling noise
            val z = (bpm - 116f) / 48f
            val prior = exp(-0.5f * z * z)
            val weighted = acf * (0.65f + 0.35f * prior)
            if (weighted > bestScore) {
                bestScore = weighted
                bestBpm = bpm.roundToInt()
            }
        }
        return bestBpm.coerceIn(MIN_BPM, MAX_BPM)
    }

    private fun computeEnergyScore(rmsMean: Float, peakRms: Float): Int {
        // Typical music RMS ranges ~0.04 (ambient) to ~0.32 (loud pop/EDM/rock)
        val norm = ((rmsMean * 260f) + (peakRms * 55f)).coerceIn(8f, 100f)
        return norm.roundToInt()
    }

    private fun computeBrightnessScore(zcrMean: Float): Int {
        // With 2x downsampling on ~44.1kHz, typical ZCR per sample ranges 0.02..0.28
        return ((zcrMean - 0.02f) / 0.22f * 100f).roundToInt().coerceIn(5, 98)
    }

    private fun findPeakSubWindowMs(energies: FloatArray): Long {
        if (energies.size < 80) return 0L
        val win = min(150, energies.size / 2) // 1.5s sliding window
        var sum = 0f
        for (i in 0 until win) sum += energies[i]
        var bestSum = sum
        var bestStart = 0
        for (i in win until energies.size) {
            sum += energies[i] - energies[i - win]
            if (sum > bestSum) {
                bestSum = sum
                bestStart = i - win + 1
            }
        }
        return (bestStart.toLong() * 1000L) / FRAME_HZ
    }

    private fun averageTopFraction(arr: FloatArray, fraction: Float): Float {
        if (arr.isEmpty()) return 0f
        val sorted = arr.sortedArrayDescending()
        val n = (arr.size * fraction).toInt().coerceAtLeast(1)
        var s = 0f
        for (i in 0 until n) s += sorted[i]
        return s / n
    }

    private fun downsampleWaveform(energies: FloatArray, bars: Int): List<Int> {
        if (energies.isEmpty()) return List(bars) { 40 }
        val maxVal = energies.maxOrNull()?.takeIf { it > 0.001f } ?: 0.1f
        val out = ArrayList<Int>(bars)
        val chunk = max(1, energies.size / bars)
        for (b in 0 until bars) {
            val start = b * chunk
            val end = min(energies.size, if (b == bars - 1) energies.size else start + chunk)
            if (start >= end) {
                out += 25
            } else {
                var peak = 0f
                for (i in start until end) if (energies[i] > peak) peak = energies[i]
                val pct = ((peak / maxVal) * 100f).roundToInt().coerceIn(14, 100)
                out += pct
            }
        }
        return out
    }

    private fun detectIntroEndMs(energies: FloatArray, threshold: Float): Long {
        if (energies.size < 40) return 0L
        var consecutive = 0
        for (i in energies.indices) {
            if (energies[i] >= threshold) {
                consecutive++
                if (consecutive >= 8) { // >= 80ms sustained audio
                    val startFrame = (i - 7).coerceAtLeast(0)
                    val ms = (startFrame.toLong() * 1000L) / FRAME_HZ
                    return if (ms >= 2_500L) (ms - 250L).coerceAtLeast(0L) else 0L
                }
            } else {
                consecutive = 0
            }
        }
        return 0L
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int =
        if (containsKey(key)) getInteger(key) else default
}
