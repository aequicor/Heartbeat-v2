package io.github.aequicor.heartbeat.features.aienginefacade.api

public sealed interface AcpSettingKey {

    public data class ConfigOption(public val id: String) : AcpSettingKey

    public data object LegacyMode : AcpSettingKey

    public data object LegacyModel : AcpSettingKey
}
