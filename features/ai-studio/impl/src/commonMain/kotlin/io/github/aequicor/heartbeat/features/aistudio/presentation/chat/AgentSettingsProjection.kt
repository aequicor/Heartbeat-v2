package io.github.aequicor.heartbeat.features.aistudio.presentation.chat

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.domain.model.ChatAgentSettings
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.Status
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.UnavailableReason
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation.UnconfirmedReason
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AgentSettings.Owner
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AgentSettings.Placement

internal fun ChatAgentSettings.toScreen(chatId: String, draft: Boolean): AgentSettings {
    val snapshot = preparation.settings
    val projected = buildList {
        snapshot.options.forEach {
            val placement = when (it.id) {
                snapshot.securityMode?.id -> Placement.Mode
                snapshot.model?.id -> Placement.Model
                snapshot.reasoning?.id -> Placement.Reasoning
                else -> Placement.Menu
            }
            add(AgentSettings.Setting(
                AcpSettingKey.ConfigOption(it.id), it.name, it.description, it.category,
                it.current, it.currentConfirmed, it.choices, preparation.owner(it.id), placement,
            ))
        }
        fun legacy(selector: SessionSettings.Selector?, name: String, placement: Placement) {
            if (selector == null || snapshot.options.any { it.id == selector.id }) return
            add(AgentSettings.Setting(
                preparation.keyFor(selector.id), name, null, null, Value.ChoiceId(selector.current),
                selector.currentConfirmed, selector.choices, preparation.owner(selector.id), placement,
            ))
        }
        legacy(snapshot.securityMode, "Режим агента", Placement.Mode)
        legacy(snapshot.model, "Модель", Placement.Model)
        legacy(snapshot.reasoning, "Уровень рассуждения", Placement.Reasoning)
    }
    val warnings = preparation.outcomes.mapNotNull { outcome ->
        val reason = outcome.status.warning() ?: return@mapNotNull null
        val setting = projected.firstOrNull { it.key == outcome.key }
        AgentSettings.Warning(
            setting?.name ?: outcome.name ?: outcome.key.displayName(),
            outcome.expected.settingLabel(setting?.choices.orEmpty()),
            outcome.actual?.settingLabel(setting?.choices.orEmpty()),
            reason,
        )
    }
    val readWarning = preparation.readFailure?.let {
        AgentSettings.Warning(
            null, null, null, "Не удалось прочитать предпочтения движка. Изменение настроек недоступно",
        )
    }
    return AgentSettings(
        AgentSettings.Target(chatId, sessionId, draft), engineId, projected, warnings + listOfNotNull(readWarning),
    )
}

private fun SessionSettingsPreparation.owner(id: String): Owner = when {
    readFailure != null -> Owner.Unknown
    manages(id) -> Owner.Fixed
    else -> Owner.InChat
}

private fun AcpSettingKey.displayName(): String = when (this) {
    is AcpSettingKey.ConfigOption -> id
    AcpSettingKey.LegacyMode -> "Режим агента"
    AcpSettingKey.LegacyModel -> "Модель"
}

internal fun Value.settingLabel(choices: List<SessionSettings.Choice>): String = when (this) {
    is Value.ChoiceId -> choices.firstOrNull { it.id == id }?.name ?: id
    is Value.Toggle -> if (enabled) "Включено" else "Выключено"
}

private fun Status.warning(): String? = when (this) {
    Status.Confirmed -> null
    is Status.Unavailable -> when (reason) {
        UnavailableReason.MissingOption -> "Агент не предоставил настройку"
        UnavailableReason.ChangedType -> "Агент изменил тип настройки"
        UnavailableReason.MissingValue -> "Заданное значение недоступно"
    }
    is Status.Unconfirmed -> when (reason) {
        UnconfirmedReason.RequestFailed -> "Не удалось применить заданное значение"
        UnconfirmedReason.DifferentResponse -> "Агент не подтвердил заданное значение"
        UnconfirmedReason.ChangedAfterApply -> "Агент изменил значение после применения"
        UnconfirmedReason.DifferentOnResume -> "В этой сессии действует другое значение"
    }
}
