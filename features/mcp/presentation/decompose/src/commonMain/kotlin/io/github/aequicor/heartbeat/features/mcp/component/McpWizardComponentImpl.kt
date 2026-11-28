package io.github.aequicor.heartbeat.features.mcp.component

import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardAction
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardStore
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class McpWizardComponentImpl(private val store: McpWizardStore) : McpWizardComponent {

    override val state = store.state

    @Throwable(CancellationException::class)
    override suspend fun dispatch(action: McpWizardAction) = store.dispatch(action)
}
