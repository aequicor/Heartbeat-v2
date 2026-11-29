package io.github.aequicor.heartbeat.features.aienginefacade.api

import io.github.aequicor.heartbeat.features.settings.api.SettingsRoutes
import io.github.aequicor.heartbeat.navigation.api.AppRoute

public object EngineSettingsRoutes {

    public const val PAGE_ID: String = "engines"
    public const val ENGINE_ID: String = "acpEngineId"

    public fun acpSessionSettings(engineId: String): AppRoute =
        SettingsRoutes.page(PAGE_ID).copy(parameters = mapOf(ENGINE_ID to engineId))
}
