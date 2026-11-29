package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey

public data class AgentSettings(
    val target: Target,
    val engineId: String,
    val settings: List<Setting>,
    val warnings: List<Warning>,
    val pending: Pending? = null,
    val editError: EditError? = null,
) {

    public data class Target(val chatId: String, val engineSessionId: String, val draft: Boolean)

    public enum class Owner { InChat, Fixed, Unknown }

    public enum class Placement { Mode, Model, Reasoning, Menu }

    public data class Setting(
        val key: AcpSettingKey,
        val name: String,
        val description: String?,
        val category: String?,
        val current: Value,
        val currentConfirmed: Boolean,
        val choices: List<SessionSettings.Choice>,
        val owner: Owner,
        val placement: Placement,
    ) {

        public fun accepts(value: Value): Boolean = when (value) {
            is Value.ChoiceId -> current is Value.ChoiceId && choices.any { it.id == value.id }
            is Value.Toggle -> current is Value.Toggle
        }
    }

    public data class Warning(val name: String?, val expected: String?, val actual: String?, val reason: String)

    public data class Pending(val target: Target, val key: AcpSettingKey, val value: Value)

    public data class EditError(val target: Target, val key: AcpSettingKey, val name: String, val message: String)
}
