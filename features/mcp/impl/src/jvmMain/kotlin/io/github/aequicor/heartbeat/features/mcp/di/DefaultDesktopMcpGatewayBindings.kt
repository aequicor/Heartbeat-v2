package io.github.aequicor.heartbeat.features.mcp.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoSet
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.github.aequicor.heartbeat.di.AppCoroutineScope
import io.github.aequicor.heartbeat.di.AppScope
import io.github.aequicor.heartbeat.features.mcp.api.McpProjectEndpointFactory
import io.github.aequicor.heartbeat.features.mcp.api.McpToolConfirmations
import io.github.aequicor.heartbeat.features.mcp.data.configuration.McpConfigurationStorage
import io.github.aequicor.heartbeat.features.mcp.data.gateway.LoopbackMcpProjectEndpointFactoryImpl
import io.github.aequicor.heartbeat.features.mcp.data.gateway.DesktopMcpToolConfirmationsImpl
import io.github.aequicor.heartbeat.features.mcp.data.gateway.McpDesktopProjectGatewayDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.http.McpHttpProjectGatewayDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.stdio.McpStdioProjectGatewayDataSourceImpl
import io.github.aequicor.heartbeat.features.mcp.data.stdio.McpStdioProjectSessionsImpl
import io.github.aequicor.heartbeat.features.mcp.domain.datasource.McpProjectGatewayDataSource
import io.github.aequicor.heartbeat.features.mcp.domain.interactor.McpProjectGatewayImpl
import java.util.logging.Logger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@BindingContainer
@ContributesTo(AppScope::class)
public interface DefaultDesktopMcpGatewayBindings {

    public companion object {

        @Provides
        @SingleIn(AppScope::class)
        internal fun provideConfirmations(storage: McpConfigurationStorage): DesktopMcpToolConfirmationsImpl =
            DesktopMcpToolConfirmationsImpl(storage)

        @Provides
        internal fun provideConfirmationControl(impl: DesktopMcpToolConfirmationsImpl): McpToolConfirmations = impl

        @Provides
        @SingleIn(AppScope::class)
        internal fun provideProjectGatewayDataSource(
            appScope: AppCoroutineScope,
            storage: McpConfigurationStorage,
            http: McpHttpProjectGatewayDataSourceImpl,
            @Named("io") ioDispatcher: CoroutineDispatcher,
        ): McpProjectGatewayDataSource {
            val sessions = McpStdioProjectSessionsImpl(appScope, ioDispatcher)
            val stdio = McpStdioProjectGatewayDataSourceImpl(storage, sessions, launcher = null)
            return McpDesktopProjectGatewayDataSourceImpl(storage, http, stdio)
        }

        @Provides
        @IntoSet
        @SingleIn(AppScope::class)
        internal fun provideProjectEndpointFactory(
            appScope: AppCoroutineScope,
            storage: McpConfigurationStorage,
            source: McpProjectGatewayDataSource,
            confirmations: DesktopMcpToolConfirmationsImpl,
        ): McpProjectEndpointFactory {
            val gateway = McpProjectGatewayImpl(
                source,
                confirmation = confirmations,
                resources = { _, policy, _, _ -> policy.resourceScope == JsonObject(emptyMap()) },
                audit = { event ->
                    logger.info {
                        buildJsonObject {
                            put("projectId", event.session.projectId)
                            put("sessionId", event.session.sessionId)
                            put("connectionId", event.connectionId)
                            put("toolName", event.toolName)
                            put("decision", event.decision.name)
                            put("elapsedMillis", event.elapsedMillis)
                        }.toString()
                    }
                },
            )
            return LoopbackMcpProjectEndpointFactoryImpl(appScope, storage, gateway)
        }

        private val logger = Logger.getLogger("heartbeat.mcp.audit")
    }
}
