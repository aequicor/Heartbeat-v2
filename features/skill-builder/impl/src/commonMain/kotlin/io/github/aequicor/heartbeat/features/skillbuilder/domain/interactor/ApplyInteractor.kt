package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forEditing
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.matchesReportInputs
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

internal class ApplyInteractor(private val workspace: WorkspaceDataSource) {

    @Throwable(CancellationException::class)
    suspend fun preview(
        current: Experiment,
        snapshot: ExecutionSnapshot,
        result: ExecutionResult,
    ): Result<Hypothesis> = runCatching {
        check(snapshot.matchesReportInputs(current)) { "Эксперимент изменён после проверки" }
        val variant = checkNotNull(snapshot.applicableVariant(result)) {
            "Нет сохранённых настроек для применения. Повторите проверку."
        }
        workspace.validate(variant.files)
        variant
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun confirm(
        folder: String,
        directory: String,
        snapshot: ExecutionSnapshot,
        result: ExecutionResult,
    ): Result<Experiment> = runCatching {
        val variant = checkNotNull(snapshot.applicableVariant(result)) {
            "Нет сохранённых настроек для применения. Повторите проверку."
        }
        workspace.apply(
            folder, directory, snapshot.fingerprint, variant.files, result.artifacts?.configurationBefore.orEmpty(),
        )
        snapshot.inputs.forEditing()
    }.rethrowCancellation()
}
