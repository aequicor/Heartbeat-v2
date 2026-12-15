package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** Authoring runs in the project; stage payloads travel through the experiment database, not files. */
internal class PreparationInteractor(
    private val agent: AgentDataSource,
    private val journal: GenerationJournal,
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
            val request = prompt.copy(
                contract = listOf(
                    prompt.contract,
                    "Работай в папке проекта. Верни JSON в ответе, не создавай JSON-файлы " +
                        "и не читай JSON-файлы прошлых запусков.",
                ).filter(String::isNotBlank).joinToString("\n\n"),
            )
            if (input.writeInProject) {
                var answer = ""
                journal(input, path) { snapshot -> answer = agent.ask(input, path, phase, request, snapshot).text }
                answer
            } else {
                agent.ask(input, path, phase, request).text
            }
        }
    }.rethrowCancellation()
}
