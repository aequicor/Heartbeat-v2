package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Authoring runs in the project; JSON preimages stay in memory and are restored afterwards. */
internal class PreparationInteractor(
    private val agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
) {

    @Throwable(CancellationException::class)
    suspend fun ask(
        input: Experiment,
        path: String,
        phase: String,
        prompt: PromptMessage,
        guardWrites: Boolean = false,
    ): Result<String> = runCatching {
        if (!guardWrites || path.isBlank() || path == ":unbound:") {
            agent.ask(input, path, phase, prompt).text
        } else {
            // The agent works in the project. JSON preimages stay in memory and are restored afterwards.
            val snapshot = workspace.captureJson(path)
            try {
                val request = prompt.copy(
                    contract = listOf(
                        prompt.contract,
                        "Работай в папке проекта. Верни JSON в ответе, не создавай JSON-файлы " +
                            "и не читай JSON-файлы прошлых запусков.",
                    ).filter(String::isNotBlank).joinToString("\n\n"),
                )
                agent.ask(input, path, phase, request).text
            } finally {
                withContext(NonCancellable) { workspace.restoreJson(path, snapshot) }
            }
        }
    }.rethrowCancellation()
}
