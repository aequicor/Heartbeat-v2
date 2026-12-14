package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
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

    @Throwable(CancellationException::class)
    suspend fun generate(
        input: Experiment,
        directory: String,
        append: Boolean = false,
    ): Result<List<Criterion>> = runCatching {
        check(input.prompt.isNotBlank()) { "Укажите задачу." }
        val context = PromptContext(
            existingCriteria = if (append) input.rubric.criteria.map { it.title } else null,
        )
        val message = input.render(PromptStage.Criteria, context)
        check(message.body.isNotBlank()) { "Заполните промпт формирования критериев." }
        val author = input.forCriteria().forStage(PromptStage.Criteria).copy(
            hypotheses = listOf(),
            drafts = mapOf(),
            generation = null,
            executorRules = "",
        )
        val answer = preparation.ask(author, directory, "Критерии", message, guardWrites = true).getOrThrow()
        CriteriaResponse.parse(answer)
    }.rethrowCancellation()
}

internal object CriteriaResponse {

    fun parse(text: String): List<Criterion> {
        val parsed = runCatching { Json.decodeFromString<Proposals>(text.jsonBody()) }
            .getOrElse { cause ->
                throw IllegalStateException("Не удалось прочитать критерии. Повторите запуск.", cause)
            }
        return parsed.criteria.map { proposal ->
            Criterion(
                title = proposal.title,
                description = proposal.description,
                levels = proposal.levels,
                weight = proposal.weight,
                gate = proposal.gate,
            )
        }
    }
}

@Serializable
private data class Proposal(
    val title: String,
    val description: String = "",
    val levels: List<String> = listOf(),
    val weight: Double = 1.0,
    val gate: Int? = null,
)

@Serializable
private data class Proposals(val criteria: List<Proposal>)
