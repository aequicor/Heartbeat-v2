package io.github.aequicor.heartbeat.features.aienginefacade.data.entity

import io.github.aequicor.heartbeat.features.aienginefacade.db.Chat_engine
import io.github.aequicor.heartbeat.features.aienginefacade.domain.model.ChatEngine
import kotlinx.serialization.json.Json

internal fun Chat_engine.toDomain(): ChatEngine {
    val settings = Json.decodeFromString<Map<String, String>>(local_settings_json)
    val preferences = settings[AcpSessionPreferencesKey]?.let { encoded ->
        runCatching { decodeAcpPreferences(encoded) }.getOrDefault(emptyMap())
    }.orEmpty()
    return ChatEngine(id, name, connection_id, settings - AcpSessionPreferencesKey, chat_rules, preferences)
}

internal fun ChatEngine.toEntity(): Chat_engine {
    val settings = if (acpSessionPreferences.isEmpty()) localSettings - AcpSessionPreferencesKey
    else localSettings + (AcpSessionPreferencesKey to encodeAcpPreferences(acpSessionPreferences))
    return Chat_engine(id, name, connectionId, Json.encodeToString(settings), rules)
}
