package io.github.aequicor.heartbeat.features.acp.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Multibinds
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpointFactory
import io.github.aequicor.heartbeat.features.mcp.api.McpDelegatedServerSource

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultAcpMcpBindings {

    @Multibinds(allowEmpty = true)
    public fun projectEndpointFactories(): Set<McpProjectEndpointFactory>

    @Multibinds(allowEmpty = true)
    public fun delegatedServerSources(): Set<McpDelegatedServerSource>
}
