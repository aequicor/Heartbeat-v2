package io.github.aequicor.heartbeat.features.aienginefacade.domain.exception

internal class AcpDiscoveryException(val stage: Stage, cause: kotlin.Throwable? = null) : Exception(cause) {

    enum class Stage {

        Directory,
        LaunchSettings,
        Launch,
        Initialize,
        NewSession,
    }
}
