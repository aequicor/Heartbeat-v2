package io.github.aequicor.heartbeat.features.aienginefacade.api

import io.github.aequicor.heartbeat.features.aiengine.api.AiEngine
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineKey
import io.github.aequicor.heartbeat.features.aiengine.api.AiEngineState
import kotlinx.coroutines.flow.StateFlow

public interface AiEngineFacade {

    /** Registered engine keys, including engines that have no runtime instance. */
    public val availableEngines: StateFlow<List<AiEngineKey>>

    /** Aggregated states. Changes can take up to 500 ms to appear while observation is active. */
    public val engines: StateFlow<Map<AiEngineKey, AiEngineState>>

    /**
     * Returns the engine for [key]'s ID and creates it on first access.
     * A successful [AiEngine.dispose] allows the next call to create a new instance.
     *
     * @throws IllegalArgumentException if the ID is unknown.
     * @throws IllegalStateException if engine disposal is pending or the facade is closed.
     */
    public fun getEngine(key: AiEngineKey): AiEngine

    /**
     * Returns the current engine runtime for [key]'s ID. If the provider configuration changed, waits
     * for active turns of the old runtime to finish and creates the next runtime with the latest
     * provider.
     */
    public suspend fun acquireEngine(key: AiEngineKey): AiEngine = getEngine(key)

    /**
     * Creates a dedicated runtime for a disposable workspace, or returns null if isolation is unsupported.
     * With [analysisDirectory], the provider must disable terminal access for the lifetime of the runtime.
     * Its state is private to the caller, who must call [AiEngine.dispose] in a finally block.
     */
    public fun createIsolatedEngine(key: AiEngineKey, analysisDirectory: String? = null): AiEngine? = null

    /**
     * Closes the facade and releases its shared runtimes. Call before ending the owning scope.
     * If cleanup fails, call again to release the remaining runtimes.
     */
    public suspend fun dispose()
}
