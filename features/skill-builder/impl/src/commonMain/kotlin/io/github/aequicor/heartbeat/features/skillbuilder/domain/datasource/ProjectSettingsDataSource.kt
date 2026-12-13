package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import kotlin.Throws as Throwable
import kotlinx.coroutines.CancellationException

internal interface ProjectSettingsDataSource {

    @Throwable(CancellationException::class)
    suspend fun settings(root: String): ProjectSettings

    @Throwable(CancellationException::class)
    suspend fun saveSettings(root: String, settings: ProjectSettings)

    suspend fun exclusions(root: String): Set<String> =
        settings(root).exclusions.mapTo(linkedSetOf()) { it.path }
}
