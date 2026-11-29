package io.github.aequicor.heartbeat.features.aienginefacade.data.datasource

import dev.zacsweers.metro.Inject
import io.github.aequicor.heartbeat.features.acp.api.AcpProbeApi
import io.github.aequicor.heartbeat.features.acp.api.AcpProbeException
import io.github.aequicor.heartbeat.features.aienginefacade.domain.datasource.AcpConnectionCheckDataSource
import io.github.aequicor.heartbeat.features.aienginefacade.domain.exception.AcpConnectionCheckException
import io.github.aequicor.heartbeat.features.aienginefacade.domain.exception.AcpDiscoveryException
import io.github.aequicor.heartbeat.features.aienginefacade.domain.model.AcpSettingsDiscovery
import io.github.aequicor.heartbeat.features.aienginefacade.domain.model.ProbeCleanup
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

@Inject
internal class AcpConnectionCheckDataSourceImpl(private val api: AcpProbeApi) : AcpConnectionCheckDataSource {

    @Throwable(AcpConnectionCheckException::class, CancellationException::class)
    override suspend fun initialize(command: String, arguments: List<String>, environment: Map<String, String>): Int =
        try {
            api.initialize(command, arguments, environment)
        } catch (failure: AcpProbeException) {
            throw AcpConnectionCheckException(failure.started, failure.message, failure)
        }

    @Throwable(AcpDiscoveryException::class, CancellationException::class)
    override suspend fun discoverSettings(
        command: String,
        arguments: List<String>,
        environment: Map<String, String>,
        workingDirectory: String,
    ): AcpSettingsDiscovery = try {
        val result = api.discoverSettings(command, arguments, environment, workingDirectory)
        AcpSettingsDiscovery(result.settings, ProbeCleanup.valueOf(result.cleanup.name))
    } catch (failure: AcpProbeException) {
        val stage = when (failure.stage) {
            AcpProbeException.Stage.Directory -> AcpDiscoveryException.Stage.Directory
            AcpProbeException.Stage.Launch -> AcpDiscoveryException.Stage.Launch
            AcpProbeException.Stage.Initialize -> AcpDiscoveryException.Stage.Initialize
            AcpProbeException.Stage.NewSession -> AcpDiscoveryException.Stage.NewSession
        }
        throw AcpDiscoveryException(stage, failure)
    }
}
