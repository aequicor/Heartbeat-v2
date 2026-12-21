package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectSettingsDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One agent turn prepares the exclusion config, but only the operator confirms what is saved. */
internal class ExperimentPreparationInteractor(
    agent: AgentDataSource,
    journal: GenerationJournal,
    private val settings: ProjectSettingsDataSource,
) {

    companion object {

        const val PreparationPhase = "Подготовка эксперимента"
    }

    private val preparation = PreparationInteractor(agent, journal)

    @Throwable(CancellationException::class)
    suspend fun propose(input: Experiment, directory: String): Result<List<String>> = runCatching {
        check(input.prompt.isNotBlank()) { "Укажите задачу." }
        val existing = settings.settings(directory).exclusions.map { it.path }
        val context = PromptContext(existingExclusions = existing)
        val author = input.forPreparation().forStage(PromptStage.Preparation).copy(
            hypotheses = listOf(),
            drafts = mapOf(),
        )
        val message = author.render(PromptStage.Preparation, context)
        check(message.body.isNotBlank()) { "Заполните промпт подготовки эксперимента." }
        val answer = preparation.ask(author, directory, PreparationPhase, message, guardWrites = true)
            .getOrThrow()
        val proposed = PreparationResponse.parse(answer)
        val validated = settings.validateExclusions(directory, proposed)
        validated.filterNot { path ->
            existing.any { old -> path == old || path.startsWith("$old/") || old.startsWith("$path/") }
        }.take(MaxPreparationPaths)
    }.rethrowCancellation()
}

internal object PreparationResponse {

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): List<String> {
        val parsed = runCatching { json.decodeFromString<Proposal>(text.jsonBody()) }
            .rethrowCancellation()
            .getOrElse { cause ->
                throw IllegalStateException("Не удалось прочитать список исключений. Повторите запуск.", cause)
            }
        return parsed.paths.map(String::trim).filter(String::isNotEmpty).distinct()
    }

    @Serializable
    private data class Proposal(val paths: List<String> = listOf())
}

private const val MaxPreparationPaths = 16
