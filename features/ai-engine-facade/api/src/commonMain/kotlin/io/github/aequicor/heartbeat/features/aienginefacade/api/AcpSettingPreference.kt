package io.github.aequicor.heartbeat.features.aienginefacade.api

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings

public sealed interface AcpSettingPreference {

    public data object InChat : AcpSettingPreference

    public data class Fixed(public val value: SessionSettings.Value) : AcpSettingPreference
}
