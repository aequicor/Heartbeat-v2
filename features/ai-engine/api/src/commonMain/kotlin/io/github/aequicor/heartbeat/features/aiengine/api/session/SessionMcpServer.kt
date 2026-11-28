package io.github.aequicor.heartbeat.features.aiengine.api.session

/** The last connection result known to the engine for a server supplied to the session. */
public data class SessionMcpServer(
    public val id: String,
    public val name: String,
    public val connection: SessionMcpConnectionState = SessionMcpConnectionState.Unknown,
)
