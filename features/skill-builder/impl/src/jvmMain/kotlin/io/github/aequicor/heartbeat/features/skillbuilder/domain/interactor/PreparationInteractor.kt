package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Authoring sessions share the project guard but never replace a completed run. */
internal class PreparationInteractor(
    private val agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val dao: ExperimentDataSource,
) {

    @Throwable(CancellationException::class)
    suspend fun ask(
        input: Experiment,
        path: String,
        phase: String,
        prompt: PromptMessage,
        guardWrites: Boolean = false,
    ): Result<String> = runCatching {
        if (guardWrites && path.isNotBlank() && path != ":unbound:") proposeInProject(input, path, phase, prompt)
        else agent.ask(input, path, phase, prompt).text
    }.rethrowCancellation()

    private suspend fun proposeInProject(
        input: Experiment,
        path: String,
        phase: String,
        prompt: PromptMessage,
    ): String {
        // The recovery snapshot must retain the actual engine, even when authoring uses the execution profile.
        val owner = input.copy(generation = input.executionProfile)
        val snapshot = ExecutionSnapshot(owner, workspace.fingerprint(path), rubric = Rubric())
        val folder = workspace.temporary(path)
        var retained = false
        var reply = ""
        try {
            workspace.exclusive(folder, path, snapshot.fingerprint, "run") {
                withContext(NonCancellable) {
                    dao.begin(snapshot, path, folder, generation = true)
                    retained = true
                }
                try {
                    // Authoring may be tempted to execute the task; restore the whole tree afterwards.
                    workspace.prepare(folder, path, snapshot.fingerprint, transactional = true)
                    val trial = workspace.variant(folder, mapOf())
                    reply = agent.ask(input, path, phase, prompt, snapshot.id, onEdited = trial::edited).text
                } finally {
                    withContext(NonCancellable) {
                        agent.verifyRelease(snapshot.id)
                        workspace.recover(folder, path, snapshot.fingerprint, applied = false)
                        dao.release(snapshot.id)
                        retained = false
                    }
                }
            }
        } finally {
            if (!retained) withContext(NonCancellable) { workspace.clean(folder) }
        }
        return reply
    }
}
