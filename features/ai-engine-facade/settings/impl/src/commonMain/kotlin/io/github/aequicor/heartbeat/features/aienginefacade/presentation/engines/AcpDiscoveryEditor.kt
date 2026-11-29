package io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference

public data class AcpDiscoveryEditor(
    val projects: List<Project>? = null,
    val projectId: String? = null,
    val projectError: String? = null,
    val discovering: Boolean = false,
    val options: List<Option>? = null,
    val message: String? = null,
    val preferences: Map<AcpSettingKey, AcpSettingPreference> = emptyMap(),
    val awaitingValue: Set<AcpSettingKey> = emptySet(),
) {

    public data class Project(val id: String, val title: String)

    public data class Option(
        val key: AcpSettingKey,
        val name: String,
        val description: String?,
        val current: SessionSettings.Value,
        val choices: List<SessionSettings.Choice>,
    ) {

        public fun accepts(value: SessionSettings.Value): Boolean = when (value) {
            is SessionSettings.Value.ChoiceId ->
                current is SessionSettings.Value.ChoiceId && choices.any { it.id == value.id }
            is SessionSettings.Value.Toggle -> current is SessionSettings.Value.Toggle
        }
    }
}

internal fun SessionSettings.discoveryOptions(): List<AcpDiscoveryEditor.Option> = buildList {
    options.forEach { option ->
        add(AcpDiscoveryEditor.Option(
            AcpSettingKey.ConfigOption(option.id), option.name, option.description, option.current, option.choices,
        ))
    }
    model?.takeUnless { selector -> options.any { it.id == selector.id && it.category == "model" } }?.let {
        add(AcpDiscoveryEditor.Option(
            AcpSettingKey.LegacyModel, "Модель", null, SessionSettings.Value.ChoiceId(it.current), it.choices,
        ))
    }
    securityMode?.takeUnless { selector -> options.any { it.id == selector.id && it.category == "mode" } }?.let {
        add(AcpDiscoveryEditor.Option(
            AcpSettingKey.LegacyMode, "Режим агента", null, SessionSettings.Value.ChoiceId(it.current), it.choices,
        ))
    }
}
