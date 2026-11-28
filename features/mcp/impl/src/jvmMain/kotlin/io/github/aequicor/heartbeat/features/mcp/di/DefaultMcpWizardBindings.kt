package io.github.aequicor.heartbeat.features.mcp.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettingsService
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnections
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectCatalog
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardStoreFactory
import io.github.aequicor.heartbeat.features.mcp.presentation.wizard.McpWizardStoreImpl
import kotlinx.coroutines.CoroutineDispatcher

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultMcpWizardBindings {

    public companion object {

        @Provides
        internal fun provideWizardStoreFactory(
            settings: McpConnectionSettingsService,
            projects: McpProjectCatalog,
            @Named("mcp-default") worker: CoroutineDispatcher,
            delegated: McpDelegatedConnections,
        ): McpWizardStoreFactory = McpWizardStoreFactory { dispatcher ->
            McpWizardStoreImpl(settings, projects, dispatcher, worker, delegated)
        }
    }
}
