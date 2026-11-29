package ir.mariaplayer.audio

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import ir.mariaplayer.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import org.json.JSONArray
import org.json.JSONObject

private val Context.audioProfileDataStore by preferencesDataStore(name = "audio_profiles_v1")

object AudioProfileStore {
    private val KEY_PROFILES = stringPreferencesKey("profiles_json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _profiles = MutableStateFlow<Map<Long, AudioProfile>>(emptyMap())
    val profiles: StateFlow<Map<Long, AudioProfile>> = _profiles.asStateFlow()

    private val _progress = MutableStateFlow(AnalysisProgress())
    val progress: StateFlow<AnalysisProgress> = _progress.asStateFlow()

    private var loaded = false
    private var scanJob: Job? = null

    suspend fun ensureLoaded(context: Context) {
        if (loaded) return
        val raw = runCatching { context.audioProfileDataStore.data.first()[KEY_PROFILES] }.getOrNull()
        if (!raw.isNullOrBlank()) {
            _profiles.value = decode(raw)
        }
        loaded = true
    }

    fun startBackgroundAnalysis(context: Context, tracks: List<Track>, forceRescan: Boolean = false) {
        if (tracks.isEmpty()) return
        if (scanJob?.isActive == true && !forceRescan) return
        scanJob?.cancel()
        val appCtx = context.applicationContext
        scanJob = scope.launch {
            ensureLoaded(appCtx)
            val currentMap = _profiles.value.toMutableMap()
            // Focus on music tracks up to 20 minutes; long audiobooks/podcasts don't need BPM
            val candidates = tracks.filter { t ->
                t.durationMs in 5_000L..20 * 60_000L &&
                    (forceRescan || currentMap[t.id]?.durationMs != t.durationMs)
            }
            if (candidates.isEmpty()) {
                _progress.value = AnalysisProgress(active = false, done = tracks.size, total = tracks.size)
                return@launch
            }
            _progress.value = AnalysisProgress(active = true, done = 0, total = candidates.size)
            var done = 0
            var dirty = 0
            for (track in candidates) {
                if (!isActive) break
                val profile = AudioAnalyzer.analyze(appCtx, track)
                if (profile != null) {
                    currentMap[track.id] = profile
                    _profiles.value = currentMap.toMap()
                    dirty++
                }
                done++
                _progress.value = AnalysisProgress(active = true, done = done, total = candidates.size)
                if (dirty >= 6) {
                    persist(appCtx, currentMap)
                    dirty = 0
                }
                yield()
            }
            if (dirty > 0) persist(appCtx, currentMap)
            _progress.value = AnalysisProgress(active = false, done = candidates.size, total = candidates.size)
        }
    }

    suspend fun analyzeSingleIfNeeded(context: Context, track: Track): AudioProfile? {
        ensureLoaded(context)
        val existing = _profiles.value[track.id]
        if (existing != null && existing.durationMs == track.durationMs) return existing
        val analyzed = AudioAnalyzer.analyze(context.applicationContext, track) ?: return null
        val updated = _profiles.value.toMutableMap().apply { put(track.id, analyzed) }
        _profiles.value = updated
        persist(context.applicationContext, updated)
        return analyzed
    }

    private suspend fun persist(context: Context, map: Map<Long, AudioProfile>) {
        runCatching {
            val encoded = encode(map)
            context.audioProfileDataStore.edit { it[KEY_PROFILES] = encoded }
        }
    }

    private fun encode(map: Map<Long, AudioProfile>): String {
        val arr = JSONArray()
        map.values.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.trackId)
                put("dur", p.durationMs)
                put("bpm", p.bpm)
                put("eng", p.energy)
                put("brt", p.brightness)
                put("hook", p.hookMs)
                put("intro", p.introEndMs)
                put("wf", JSONArray(p.waveform))
            })
        }
        return arr.toString()
    }

    private fun decode(raw: String): Map<Long, AudioProfile> = runCatching {
        val arr = JSONArray(raw)
        val out = HashMap<Long, AudioProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getLong("id")
            val wfArr = o.optJSONArray("wf")
            val wf = if (wfArr != null) {
                List(wfArr.length()) { idx -> wfArr.optInt(idx, 40) }
            } else emptyList()
            out[id] = AudioProfile(
                trackId = id,
                durationMs = o.optLong("dur", 0L),
                bpm = o.optInt("bpm", 105),
                energy = o.optInt("eng", 50),
                brightness = o.optInt("brt", 50),
                hookMs = o.optLong("hook", 0L),
                waveform = wf,
                introEndMs = o.optLong("intro", 0L),
            )
        }
        out
    }.getOrDefault(emptyMap())
}
