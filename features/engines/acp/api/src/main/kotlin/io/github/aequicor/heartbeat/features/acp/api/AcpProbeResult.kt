package io.github.aequicor.heartbeat.features.acp.api

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings

public data class AcpProbeResult(
    public val settings: SessionSettings,
    public val cleanup: ProbeCleanup,
)
