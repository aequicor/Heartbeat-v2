package io.github.aequicor.heartbeat.features.aienginefacade.domain.datasource

import io.github.aequicor.heartbeat.features.aienginefacade.domain.exception.AcpConnectionCheckException
import io.github.aequicor.heartbeat.features.aienginefacade.domain.exception.AcpDiscoveryException
import io.github.aequicor.heartbeat.features.aienginefacade.domain.model.AcpSettingsDiscovery
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal interface AcpConnectionCheckDataSource {

    @Throwable(AcpConnectionCheckException::class, CancellationException::class)
    suspend fun initialize(command: String, arguments: List<String>, environment: Map<String, String>): Int

    @Throwable(AcpDiscoveryException::class, CancellationException::class)
    suspend fun discoverSettings(
        command: String,
        arguments: List<String>,
        environment: Map<String, String>,
        workingDirectory: String,
    ): AcpSettingsDiscovery
}
