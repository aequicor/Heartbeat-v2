package io.github.aequicor.heartbeat.features.mcp.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.api.McpConnectionSettingsService
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpAuthorizationRefresherImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpConnectionProbe
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpConnectionProbeImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpConnectionRestorerImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpConnectionSaver
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpConnectionSaverImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpProjectGatewayDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpTransportImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpConnectionSettingsServiceImpl
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthAuthorizationCodeFlowImpl
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthClientRegistration
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthDiscoveryImpl
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthNetworkImpl
import io.github.aequicor.heartbeat.features.mcp.data.oauth.McpOAuthTokenExchangeImpl
import io.github.aequicor.heartbeat.features.mcp.data.oauth.SystemMcpOAuthBrowserImpl
import kotlinx.coroutines.CoroutineDispatcher

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultDesktopMcpHttpBindings {

    public companion object {

        @Provides
        internal fun provideHttpConnectionProbe(
            storage: McpConfigurationStorage,
            @Named("io") ioDispatcher: CoroutineDispatcher,
        ): McpHttpConnectionProbe {
            val network = McpOAuthNetworkImpl(ioDispatcher)
            val exchange = McpOAuthTokenExchangeImpl(network)
            return McpHttpConnectionProbeImpl(
                createTransport = { destination, headers -> McpHttpTransportImpl(destination, headers, ioDispatcher) },
                discovery = McpOAuthDiscoveryImpl(network, McpOAuthClientRegistration(emptyMap(), null)),
                authorizationCodeFlow = McpOAuthAuthorizationCodeFlowImpl(SystemMcpOAuthBrowserImpl(ioDispatcher), ioDispatcher),
                tokenExchange = exchange,
                restorer = McpHttpConnectionRestorerImpl(storage),
                refresher = McpHttpAuthorizationRefresherImpl(storage, exchange),
            )
        }

        @Provides
        internal fun provideHttpConnectionSaver(storage: McpConfigurationStorage): McpHttpConnectionSaver =
            McpHttpConnectionSaverImpl(storage)

        @Provides
        internal fun provideMcpConnectionSettingsService(
            storage: McpConfigurationStorage,
            probe: McpHttpConnectionProbe,
            saver: McpHttpConnectionSaver,
        ): McpConnectionSettingsService = McpConnectionSettingsServiceImpl(storage, probe, saver)

        @Provides
        @SingleIn(AppScope::class)
        internal fun provideHttpProjectGatewayDataSource(
            storage: McpConfigurationStorage,
            @Named("io") ioDispatcher: CoroutineDispatcher,
        ): McpHttpProjectGatewayDataSourceImpl = McpHttpProjectGatewayDataSourceImpl(storage, ioDispatcher)
    }
}
