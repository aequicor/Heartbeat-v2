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

/** Authoring runs in a disposable sandbox so stale project files never enter the context. */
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
            // The agent runs in a private scratch directory; the project stays readable at its absolute path.
            val scratch = workspace.scratch(path)
            try {
                val request = prompt.copy(
                    contract = listOf(
                        prompt.contract,
                        "Проект для чтения: $path. Текущая рабочая папка: $scratch. " +
                            "Пиши временные файлы только в текущую рабочую папку и не изменяй проект.",
                    ).filter(String::isNotBlank).joinToString("\n\n"),
                )
                agent.ask(input, scratch, phase, request).text
            } finally {
                withContext(NonCancellable) { workspace.discard(scratch) }
            }
        }
    }.rethrowCancellation()
}
