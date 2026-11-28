package io.github.aequicor.heartbeat.features.mcp.presentation.wizard

import kotlinx.coroutines.CoroutineDispatcher

public fun interface McpWizardStoreFactory {

    public fun create(dispatcher: CoroutineDispatcher): McpWizardStore
}
