package io.github.aequicor.heartbeat.features.aistudio.data.datasource

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aistudio.domain.exception.ChatTurnException
import io.github.aequicor.heartbeat.features.aistudio.domain.model.SessionSettingsPreparation

internal fun SessionSettingsPreparation.additionalSettingId(key: AcpSettingKey, value: Value): String {
    if (readFailure != null) throw readFailure
    val id = (key as? AcpSettingKey.ConfigOption)?.id
        ?: throw ChatTurnException("Настройка больше недоступна")
    if (manages(id)) throw ChatTurnException("Настройка задана в движке")
    val option = settings.options.firstOrNull { it.id == id }
        ?: throw ChatTurnException("Настройка больше недоступна")
    if (id == settings.securityMode?.id || id == settings.model?.id || id == settings.reasoning?.id) {
        throw ChatTurnException("Настройку нужно изменить в её селекторе")
    }
    val valid = when (value) {
        is Value.ChoiceId -> option.current is Value.ChoiceId && option.choices.any { it.id == value.id }
        is Value.Toggle -> option.current is Value.Toggle
    }
    if (!valid) throw ChatTurnException("Значение больше недоступно")
    return id
}

internal fun SessionSettings.confirmAdditionalSetting(id: String, value: SessionSettings.Value) {
    if (options.none { it.id == id && it.current == value && it.currentConfirmed }) {
        throw ChatTurnException("Агент не подтвердил значение")
    }
}
