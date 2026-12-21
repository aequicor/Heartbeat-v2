package io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import kotlin.Throws as Throwable
import kotlinx.coroutines.CancellationException

internal interface ProjectSettingsDataSource {

    @Throwable(CancellationException::class)
    suspend fun settings(root: String, repairPrivateIgnore: Boolean = true): ProjectSettings

    @Throwable(CancellationException::class)
    suspend fun saveSettings(root: String, settings: ProjectSettings)

    @Throwable(CancellationException::class)
    suspend fun validateExclusions(root: String, paths: Collection<String>): List<String>

    @Throwable(CancellationException::class)
    suspend fun extendExclusions(
        root: String,
        paths: Collection<String>,
        scope: SnapshotScope = SnapshotScope.Public,
    ): ProjectSettings

    suspend fun exclusions(root: String): Set<String> =
        settings(root).exclusions.mapTo(linkedSetOf()) { it.path }
}
