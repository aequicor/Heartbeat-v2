package io.github.aequicor.heartbeat.features.aiengine.api.session

import kotlinx.coroutines.flow.StateFlow
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface Session {
    public val key: SessionKey

    public val supportsEmbeddedResources: Boolean get() = false

    public val supportsImagePrompts: Boolean get() = false

    /** A host tool was attached when opening this session. */
    public val hasSessionTool: Boolean get() = false

    /** The current status and message window. A newly opened session shows its latest partition. */
    public val state: StateFlow<SessionState>

    /** Applies an advertised value and returns all selectors, including dependent choices. */
    @Throwable(Exception::class, CancellationException::class)
    public suspend fun selectSetting(id: String, value: String): SessionSettings =
        throw UnsupportedOperationException("This session has no selectable settings")

    /**
     * Requests an advertised value and returns the agent's updated settings snapshot,
     * which can include changed options and a different value than requested.
     */
    @Throwable(Exception::class, CancellationException::class)
    public suspend fun selectSetting(id: String, value: SessionSettings.Value): SessionSettings = when (value) {
        is SessionSettings.Value.ChoiceId -> selectSetting(id, value.id)
        is SessionSettings.Value.Toggle -> throw UnsupportedOperationException("This session has no boolean settings")
    }

    public fun dispatch(event: SessionEvent)
}
