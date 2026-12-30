package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.draft

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * ACP helpers can retain their working directory after session/close. Own the process for the
 * lifetime of a disposable draft, including profile discovery, the actual turn and reconnects.
 * No shared engine is ever registered for disposal here.
 */
internal class DraftEngineLease private constructor(
    private val analysisDirectory: String?,
    private val assistant: Boolean,
) : AbstractCoroutineContextElement(Key) {

    private val owned = mutableMapOf<String, AiEngine>()

    private fun acquire(facade: AiEngineFacade, key: AiEngineKey): AiEngine? = synchronized(owned) {
        owned[key.id] ?: facade.createIsolatedEngine(key, analysisDirectory).also { engine ->
            check(engine != null || analysisDirectory == null) { "Движок не поддерживает отдельную сессию диалога." }
            if (engine != null) owned[key.id] = engine
        }
    }

    private suspend fun release() {
        var failure: Throwable? = null
        for (engine in owned.values) {
            val error = runCatching { engine.dispose() }.exceptionOrNull() ?: continue
            val previous = failure
            if (previous == null) failure = error else previous.addSuppressed(error)
        }
        if (failure != null) throw failure
    }

    companion object Key : CoroutineContext.Key<DraftEngineLease> {

        suspend fun engine(facade: AiEngineFacade, key: AiEngineKey): AiEngine? =
            currentCoroutineContext()[Key]?.acquire(facade, key)

        suspend fun isAnalysis(directory: String): Boolean =
            currentCoroutineContext()[Key]?.analysisDirectory == directory

        suspend fun isAssistant(): Boolean = currentCoroutineContext()[Key]?.assistant == true

        suspend fun <T> use(
            analysisDirectory: String? = null,
            assistant: Boolean = false,
            action: suspend () -> T,
        ): T {
            val lease = DraftEngineLease(analysisDirectory, assistant)
            val result = runCatching { withContext(lease) { action() } }
            val cleanup = runCatching { withContext(NonCancellable) { lease.release() } }
            return result.afterCleanup(cleanup)
        }
    }
}

/** Keep the original turn error (including cancellation) when releasing a resource also fails. */
internal fun <T> Result<T>.afterCleanup(cleanup: Result<Unit>): T {
    val primary = exceptionOrNull()
    val secondary = cleanup.exceptionOrNull()
    if (primary != null && secondary != null) primary.addSuppressed(secondary)
    if (primary == null) cleanup.getOrThrow()
    return getOrThrow()
}
