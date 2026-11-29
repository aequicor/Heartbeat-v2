package io.github.aequicor.heartbeat.features.aistudio.domain.model

internal data class ChatAgentSettings(
    val engineId: String,
    val sessionId: String,
    val preparation: SessionSettingsPreparation,
)
