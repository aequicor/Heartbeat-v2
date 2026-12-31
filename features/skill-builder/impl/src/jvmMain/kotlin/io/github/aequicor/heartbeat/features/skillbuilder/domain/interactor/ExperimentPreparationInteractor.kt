package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.PreparationPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectSettingsDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.SnapshotExclusions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forPreparation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One agent turn prepares the exclusion config, but only the operator confirms what is saved. */
internal class ExperimentPreparationInteractor(
    private val agent: AgentDataSource,
    private val settings: ProjectSettingsDataSource,
    private val workspace: WorkspaceDataSource,
) {

    @Throwable(CancellationException::class)
    suspend fun propose(input: Experiment, directory: String): Result<List<String>> = runCatching {
        check(input.prompt.isNotBlank()) { "Укажите задачу." }
        val existing = settings.settings(directory, repairPrivateIgnore = false).exclusions.map { it.path }
        val context = PromptContext(existingExclusions = existing)
        val author = input.forPreparation().copy(
            hypotheses = listOf(),
            drafts = mapOf(),
        )
        val message = author.render(PromptStage.Preparation, context)
        check(message.body.isNotBlank()) { "Заполните промпт подготовки эксперимента." }
        val answer = agent.askReader(
            author, input.preparationProfile, directory, PromptStage.Preparation, PreparationPhase, message,
            workspace,
        )
        val proposed = PreparationResponse.parse(answer)
        val validated = settings.validateExclusions(directory, proposed)
        val rules = SnapshotExclusions(existing.toSet())
        validated.filterNot(rules::overlaps).take(MaxPreparationPaths)
    }.rethrowCancellation()
}

internal object PreparationResponse {

    private val json = Json { ignoreUnknownKeys = true }

    fun formatProblem(text: String): String? = try {
        json.decodeFromString<Proposal>(text.jsonBody())
        null
    } catch (_: kotlinx.serialization.SerializationException) {
        "Ожидался объект с массивом строк paths. Если исключений нет, верните пустой массив paths."
    }

    fun parse(text: String): List<String> {
        val parsed = runCatching { json.decodeFromString<Proposal>(text.jsonBody()) }
            .rethrowCancellation()
            .getOrElse { cause ->
                throw IllegalStateException("Не удалось прочитать список исключений. Повторите запуск.", cause)
            }
        return parsed.paths.map(String::trim).filter(String::isNotEmpty).distinct()
    }

    @Serializable
    private data class Proposal(val paths: List<String>)
}

private const val MaxPreparationPaths = 16
