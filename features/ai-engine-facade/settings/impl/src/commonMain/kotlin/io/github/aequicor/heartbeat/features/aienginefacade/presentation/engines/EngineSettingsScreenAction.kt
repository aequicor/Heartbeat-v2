package io.github.aequicor.heartbeat.features.aienginefacade.presentation.engines

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey

public sealed interface EngineSettingsScreenAction {

    public data object Load : EngineSettingsScreenAction

    public data class Select(val id: String) : EngineSettingsScreenAction

    public data object AddConnection : EngineSettingsScreenAction

    public data class EditConnection(val change: AcpConnectionFormChange) : EngineSettingsScreenAction

    public data object OpenEngineSettings : EngineSettingsScreenAction

    public data class OpenEngineAcpSettings(val engineId: String) : EngineSettingsScreenAction

    public data object OpenConnection : EngineSettingsScreenAction

    public data class SetResponseFormat(val format: String) : EngineSettingsScreenAction

    public data class SetRules(val rules: String) : EngineSettingsScreenAction

    public data object LoadAcpProjects : EngineSettingsScreenAction

    public data class SelectAcpProject(val id: String) : EngineSettingsScreenAction

    public data object DiscoverAcpSettings : EngineSettingsScreenAction

    public data class SetAcpControl(val key: AcpSettingKey, val inEngine: Boolean) : EngineSettingsScreenAction

    public data class SetAcpValue(val key: AcpSettingKey, val value: SessionSettings.Value) : EngineSettingsScreenAction

    public data class StartRename(val id: String) : EngineSettingsScreenAction

    public data class ConfirmRename(val id: String, val name: String) : EngineSettingsScreenAction

    public data object CancelRename : EngineSettingsScreenAction

    public data class Copy(val id: String) : EngineSettingsScreenAction

    public data class Delete(val id: String) : EngineSettingsScreenAction

    public data class ConfirmDelete(val id: String) : EngineSettingsScreenAction

    public data object Check : EngineSettingsScreenAction

    public data object Save : EngineSettingsScreenAction

    public data class LeavePage(val leave: () -> Unit) : EngineSettingsScreenAction

    public data object BackToList : EngineSettingsScreenAction

    public data object Discard : EngineSettingsScreenAction

    public data object DismissDialog : EngineSettingsScreenAction

    public data class FindSetting(val field: EngineSettingField) : EngineSettingsScreenAction

    public data object CancelFieldSearch : EngineSettingsScreenAction
}
