package io.github.aequicor.heartbeat.features.aienginefacade.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.components.HbAuroraFieldSelect
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings.Value
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.AcpDiscoveryEditor
import io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines.EngineSettingsScreenAction as Action

@Composable
internal fun AcpSessionPreferences(state: AcpDiscoveryEditor, editing: Boolean, onAction: (Action) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HbSpacing.S)) {
        ProjectDiscovery(state, onAction)
        state.message?.let { SettingsText(it, style = HbTypography.Caption, color = HbTheme.colors.text.secondary) }
        if (state.options?.isEmpty() == true) {
            SettingsText("Агент не объявил настройки для этого проекта", style = HbTypography.Caption)
        }
        val options = state.options.orEmpty().associateBy { it.key }
        val settings = options.keys + state.preferences.keys + state.awaitingValue
        for (setting in settings) {
            key(setting) {
                val option = options[setting]
                AcpPreferenceRow(
                    setting, option, state.preferences[setting], setting in state.awaitingValue, editing,
                    discovered = state.options != null, onAction,
                )
            }
        }
    }
}

@Composable
private fun ProjectDiscovery(state: AcpDiscoveryEditor, onAction: (Action) -> Unit) {
    val projects = state.projects
    val projectError = state.projectError
    when {
        projectError != null -> Row(
            horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingsText(projectError, style = HbTypography.Caption)
            SettingsButton("Повторить", { onAction(Action.LoadAcpProjects) })
        }
        projects == null -> SettingsText("Загружаются проекты…", style = HbTypography.Caption)
        projects.isEmpty() -> SettingsText("Нет проектов с локальным каталогом", style = HbTypography.Caption)
        else -> Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HbAuroraFieldSelect(
                projects,
                projects.firstOrNull { it.id == state.projectId },
                { onAction(Action.SelectAcpProject(it.id)) },
                "Проект для пробной сессии",
                Modifier.weight(1f),
                placeholder = "Выберите проект",
                optionLabel = { it.title },
            )
            SettingsButton(
                if (state.discovering) "Обнаружение…" else "Обнаружить настройки",
                { onAction(Action.DiscoverAcpSettings) }, enabled = state.projectId != null && !state.discovering,
            )
        }
    }
}

@Composable
private fun AcpPreferenceRow(
    key: AcpSettingKey,
    option: AcpDiscoveryEditor.Option?,
    preference: AcpSettingPreference?,
    awaitingValue: Boolean,
    editing: Boolean,
    discovered: Boolean,
    onAction: (Action) -> Unit,
) {
    val name = option?.name ?: when (key) {
        is AcpSettingKey.ConfigOption -> key.id
        AcpSettingKey.LegacyMode -> "Режим агента"
        AcpSettingKey.LegacyModel -> "Модель"
    }
    val value = (preference as? AcpSettingPreference.Fixed)?.value
    val fixed = value != null || awaitingValue
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HbSpacing.Xs)) {
        SettingsRule()
        SettingsText(name, style = HbTypography.Label)
        option?.description?.takeIf { it.isNotBlank() }?.let {
            SettingsText(it, style = HbTypography.Caption, color = HbTheme.colors.text.secondary)
        }
        if (editing && (option != null || fixed)) {
            HbAuroraFieldSelect(
                if (option == null) listOf(false) else listOf(false, true), fixed,
                { onAction(Action.SetAcpControl(key, it)) }, "Управление настройкой «$name»",
                Modifier.fillMaxWidth(), optionLabel = ::controlLabel,
            )
        } else {
            SettingsText(controlLabel(fixed), style = HbTypography.Caption)
        }
        if (fixed) {
            if (editing && option != null) {
                PreferenceValueSelect(option, value, onAction)
            } else if (value != null) {
                SettingsText(valueLabel(option, value), style = HbTypography.Caption)
            }
            if (discovered && value != null && option?.accepts(value) != true) {
                SettingsText(
                    "Недоступно в этом проекте: ${valueLabel(option, value)}",
                    style = HbTypography.Caption, color = HbTheme.colors.status.error.foreground,
                )
            }
        }
    }
}

@Composable
private fun PreferenceValueSelect(
    option: AcpDiscoveryEditor.Option,
    current: Value?,
    onAction: (Action) -> Unit,
) {
    val values = when (option.current) {
        is Value.ChoiceId -> option.choices.map { Value.ChoiceId(it.id) }
        is Value.Toggle -> listOf(Value.Toggle(false), Value.Toggle(true))
    }
    HbAuroraFieldSelect(
        values, current?.takeIf(option::accepts), { onAction(Action.SetAcpValue(option.key, it)) },
        "Значение настройки «${option.name}»", Modifier.fillMaxWidth(), placeholder = "Выберите значение",
        optionLabel = { valueLabel(option, it) },
    )
}

private fun controlLabel(inEngine: Boolean): String = if (inEngine) "Задать в движке" else "Менять в чате"

private fun valueLabel(option: AcpDiscoveryEditor.Option?, value: Value): String = when (value) {
    is Value.ChoiceId -> option?.choices?.firstOrNull { it.id == value.id }?.let { choice ->
        choice.groupName?.let { "$it · ${choice.name}" } ?: choice.name
    } ?: value.id
    is Value.Toggle -> if (value.enabled) "Включено" else "Выключено"
}
