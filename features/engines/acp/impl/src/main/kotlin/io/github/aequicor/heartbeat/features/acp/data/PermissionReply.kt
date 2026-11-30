package io.github.aequicor.heartbeat.features.acp.data

import com.agentclientprotocol.model.RequestPermissionOutcome

/** A settled permission request; `answers` carries agent-specific replies to an embedded user question. */
internal data class PermissionReply(
    val outcome: RequestPermissionOutcome,
    val answers: Map<String, String> = emptyMap(),
)
