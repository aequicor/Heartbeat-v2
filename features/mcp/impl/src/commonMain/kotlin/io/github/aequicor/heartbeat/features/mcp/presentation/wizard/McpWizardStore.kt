package io.github.aequicor.heartbeat.features.mcp.presentation.wizard

import kotlinx.coroutines.flow.StateFlow
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface McpWizardStore {

    public val state: StateFlow<McpWizardState>

    @Throwable(CancellationException::class)
    public suspend fun dispatch(action: McpWizardAction)
}
