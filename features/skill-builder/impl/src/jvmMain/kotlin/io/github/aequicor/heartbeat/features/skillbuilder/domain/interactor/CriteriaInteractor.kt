package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class CriteriaInteractor(
    agent: AgentDataSource,
    workspace: WorkspaceDataSource,
    dao: ExperimentDataSource,
) {

    private val preparation = PreparationInteractor(agent, workspace, dao)

    @Serializable
    private data class Rubric(val criteria: List<String>)

    @Throwable(CancellationException::class)
    suspend fun generate(input: Experiment, directory: String): Result<List<String>> = runCatching {
        check(input.prompt.isNotBlank()) { "Укажите задачу." }
        val message = input.render(PromptStage.Criteria)
        val author = input.forStage(PromptStage.Criteria).copy(
            hypotheses = listOf(),
            drafts = mapOf(),
            generation = null,
            executorRules = "",
        )
        val answer = preparation.ask(author, directory, "Критерии", message).getOrThrow()
        val parsed = runCatching { Json.decodeFromString<Rubric>(answer.jsonBody()) }
            .rethrowCancellation().getOrElse { cause ->
                throw IllegalStateException("Не удалось прочитать критерии. Повторите запуск.", cause)
            }
        val points = parsed.criteria.map { it.trim().replace(Whitespace, " ") }
        check(points.isNotEmpty() && points.none(String::isBlank)) { "Агент вернул пустые критерии. Повторите запуск." }
        check(points.distinctBy(String::lowercase).size == points.size) {
            "Агент вернул повторяющиеся критерии. Повторите запуск."
        }
        points
    }.rethrowCancellation()
}

private val Whitespace = Regex("\\s+")
