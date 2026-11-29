package io.github.aequicor.heartbeat.features.aienginefacade.domain.model

import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference

internal data class ChatEngine(
    val id: String,
    val name: String,
    val connectionId: String,
    val localSettings: Map<String, String> = mapOf(),
    val rules: String = "",
    val acpSessionPreferences: Map<AcpSettingKey, AcpSettingPreference> = emptyMap(),
)
