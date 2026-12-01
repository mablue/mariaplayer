package ir.mariaplayer.translate

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Probes the live translation backends used by [OnlineTranslator] in parallel.
 */
object TranslationProbe {

    data class Probe(
        val name: String,
        val ok: Boolean,
        val output: String,
    )

    suspend fun probeAll(
        text: String,
        source: String,
        target: String,
        timeoutMs: Int = 4000,
    ): List<Probe> = coroutineScope {
        OnlineTranslator.Backend.entries.map { backend ->
            async {
                val (ok, output) = OnlineTranslator.probeSingle(
                    backend = backend,
                    text = text,
                    targetLang = target,
                    timeoutMs = timeoutMs,
                )
                Probe(backend.displayName, ok, output)
            }
        }.awaitAll()
    }
}
