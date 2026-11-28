package io.github.aequicor.heartbeat.features.aiengine.api.session

public data class SessionConfig(
    val workingDirectory: String? = null,
    /** A project ID resolved by the caller from Heartbeat's workspace, or null for an unbound session. */
    val projectId: String? = null,
)
