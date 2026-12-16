package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class GenerationJournal(
    private val dao: ExperimentDataSource,
    private val workspace: WorkspaceDataSource,
) {

    @Throwable(CancellationException::class)
    suspend operator fun invoke(
        input: Experiment,
        path: String,
        request: suspend (snapshot: String) -> Unit,
    ) {
        val folder = workspace.temporary(path)
        val snapshot = ExecutionSnapshot(input.forSnapshot(), workspace.fingerprint(path))
        dao.begin(snapshot, path, folder, generation = true)
        try {
            workspace.exclusive(folder, path, snapshot.fingerprint, GenerationOperation) {
                request(snapshot.id)
            }
        } finally {
            withContext(NonCancellable) {
                dao.release(snapshot.id)
                workspace.clean(folder)
            }
        }
    }
}

private const val GenerationOperation = "generate"
