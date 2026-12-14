package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class HypothesisInteractor(
    agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val domain: ExperimentInteractor,
    dao: ExperimentDataSource,
) {

    private val preparation = PreparationInteractor(agent, workspace, dao)

    @Throwable(CancellationException::class)
    suspend fun refine(input: Experiment, draft: Hypothesis, directory: String?): Result<Hypothesis> = runCatching {
        val context = input.copy(hypotheses = listOf(draft))
        generate(context, draft.id, directory).getOrThrow().single()
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun generate(
        input: Experiment,
        refine: String?,
        directory: String?,
    ): Result<List<Hypothesis>> = runCatching {
        check(input.prompt.isNotBlank())
        val generator = input.forGeneration().forStage(PromptStage.Hypotheses)
        check(!generator.writeInProject || directory != null) { "Для записи выберите папку проекта." }
        val folder = directory ?: workspace.temporary()
        try {
            val prompt = domain.generation(input, refine).getOrThrow()
            val response = preparation.ask(
                generator, folder, "Гипотезы", prompt, guardWrites = directory != null,
            ).getOrThrow()
            val proposals = domain.proposals(input, response, refine).getOrElse { cause ->
                throw IllegalStateException("Не удалось распознать гипотезы. Повторите запрос.", cause)
            }
            val prepared = if (directory == null) proposals else preserveInstructions(directory, proposals)
            if (refine == null) input.hypotheses + prepared else prepared
        } finally {
            if (directory == null) withContext(NonCancellable) { workspace.clean(folder) }
        }
    }.rethrowCancellation()

    private suspend fun preserveInstructions(directory: String, proposals: List<Hypothesis>): List<Hypothesis> {
        val filename = "AGENTS.md"
        if (proposals.none { filename in it.files }) return proposals
        val before = workspace.project(directory, index = false, reviewed = setOf(filename)).before
        check(filename in before) { "Не удалось безопасно прочитать AGENTS.md." }
        val original = before[filename].orEmpty().trimEnd()
        return proposals.map { proposal ->
            val section = proposal.files[filename]
            if (original.isBlank() || section == null || section.startsWith(original)) proposal
            else proposal.copy(files = proposal.files + (filename to "$original\n\n$section"))
        }
    }
}
