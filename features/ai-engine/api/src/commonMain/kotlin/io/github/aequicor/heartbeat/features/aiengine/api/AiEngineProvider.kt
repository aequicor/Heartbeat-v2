package io.github.aequicor.heartbeat.features.aiengine.api

public interface AiEngineProvider {
    public val key: AiEngineKey

    /**
     * Opaque runtime configuration revision. When it changes for the same engine ID, the facade
     * releases the current runtime after active turns finish and creates the next one with the new
     * provider.
     */
    public val configurationVersion: String get() = ""

    /** Creates a runtime for [key] without opening a connection. */
    public fun create(): AiEngine

    /**
     * Dedicated chat runtime for a dialog without a terminal. Never substitute an ordinary runtime.
     * The runtime never adapts to a particular agent: it starts the connection's own launch and
     * leaves every permission request to the client.
     */
    public fun createForAnalysis(directory: String): AiEngine =
        error("Движок не поддерживает диалог без терминала.")
}
