package io.github.aequicor.heartbeat.features.mcp.component

import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardState
import io.github.aequicor.heartbeat.navigation.decompose.FeatureRoot
import kotlinx.coroutines.flow.StateFlow
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

public interface McpWizardComponent : FeatureRoot {

    public val state: StateFlow<McpWizardState>

    @Throwable(CancellationException::class)
    public suspend fun dispatch(action: McpWizardAction)
}
