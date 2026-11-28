package io.github.aequicor.heartbeat.features.mcp.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Provides
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.aienginefacade.api.AiEngineFacade
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedConnections
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.gateway.McpDelegatedConnectionsImpl
import io.github.aequicor.heartbeat.features.mcp.data.gateway.McpDelegatedServerSourceImpl

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultDesktopMcpDelegationBindings {

    public companion object {

        @Provides
        internal fun provideDelegatedConnections(
            storage: McpConfigurationStorage,
            facade: AiEngineFacade,
        ): McpDelegatedConnections = McpDelegatedConnectionsImpl(storage, facade)

        @Provides
        @IntoSet
        internal fun provideDelegatedServerSource(storage: McpConfigurationStorage): McpDelegatedServerSource =
            McpDelegatedServerSourceImpl(storage)
    }
}
