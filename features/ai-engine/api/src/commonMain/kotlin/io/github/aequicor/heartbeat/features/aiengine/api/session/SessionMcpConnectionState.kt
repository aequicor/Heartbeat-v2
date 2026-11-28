package io.github.aequicor.heartbeat.features.aiengine.api.session

/** The last known result of handing a delegated MCP server to the engine. */
public enum class SessionMcpConnectionState {

    /** The engine has not accepted this server yet, so no result is known. */
    Unknown,

    /** The engine accepted the server configuration in a live session. */
    Connected,

    /** The last attempt to start the server for this engine failed. */
    Disconnected,
}
