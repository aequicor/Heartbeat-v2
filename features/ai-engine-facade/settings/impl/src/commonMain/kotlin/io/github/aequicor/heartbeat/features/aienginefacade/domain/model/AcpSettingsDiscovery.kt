package io.github.aequicor.heartbeat.features.aienginefacade.domain.model

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings

internal data class AcpSettingsDiscovery(
    val settings: SessionSettings,
    val cleanup: ProbeCleanup,
)
