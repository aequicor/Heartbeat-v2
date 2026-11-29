package io.github.aequicor.heartbeat.features.aistudio.domain.model

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSessionPreferencesReadException
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingKey
import io.github.aequicor.heartbeat.features.aienginefacade.api.AcpSettingPreference

internal typealias AcpPreferences = Map<AcpSettingKey, AcpSettingPreference>

internal data class SessionSettingsPreparation(
    val settings: SessionSettings,
    val preferences: AcpPreferences,
    val outcomes: List<Outcome>,
    val readFailure: AcpSessionPreferencesReadException? = null,
) {

    fun manages(selectorId: String): Boolean {
        return preferences[keyFor(selectorId)] is AcpSettingPreference.Fixed
    }

    fun keyFor(selectorId: String): AcpSettingKey =
        when {
            settings.options.any { it.id == selectorId } -> AcpSettingKey.ConfigOption(selectorId)
            settings.model?.id == selectorId -> AcpSettingKey.LegacyModel
            settings.securityMode?.id == selectorId -> AcpSettingKey.LegacyMode
            else -> AcpSettingKey.ConfigOption(selectorId)
        }

    data class Outcome(
        val key: AcpSettingKey,
        val name: String?,
        val expected: SessionSettings.Value,
        val actual: SessionSettings.Value?,
        val status: Status,
    )

    sealed interface Status {

        data object Confirmed : Status

        data class Unavailable(val reason: UnavailableReason) : Status

        data class Unconfirmed(val reason: UnconfirmedReason) : Status
    }

    enum class UnavailableReason {

        MissingOption,
        ChangedType,
        MissingValue,
    }

    enum class UnconfirmedReason {

        RequestFailed,
        DifferentResponse,
        ChangedAfterApply,
        DifferentOnResume,
    }
}
