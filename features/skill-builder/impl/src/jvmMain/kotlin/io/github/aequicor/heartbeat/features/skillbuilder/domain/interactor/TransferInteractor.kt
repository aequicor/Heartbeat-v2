package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

private const val MaxReason = 1_200

/** Run the selected independent task with the exact installed candidate before the primary worker starts. */
internal class TransferInteractor(
    private val workspace: WorkspaceDataSource,
    private val agent: AgentDataSource,
) {

    data class Check(val outcome: VerificationOutcome, val charges: List<ExecutionResult.Charge>)

    @Throwable(CancellationException::class)
    suspend fun check(
        snapshot: ExecutionSnapshot,
        trial: WorkspaceDataSource.Trial,
        execution: String,
    ): Result<Check?> = runCatching {
        val selected = snapshot.independentTask ?: return@runCatching null
        val task = snapshot.inputs.independentInput(selected)
        val (artifacts, charge) = workspace.isolated(trial.directory, copyProject = true) { directory ->
            val worker = task.copy(
                expected = "", expectedDetails = Experiment.Details(), rubric = Rubric(), examples = "",
            )
            val reply = agent.ask(
                worker.forRole(evaluating = false), directory, "Перенос",
                worker.render(PromptStage.Execution), snapshot.id, execution,
            )
            agent.verifyRelease(snapshot.id)
            trial.compareCopy(directory) to reply.charge
        }
        if (artifacts.incomplete || artifacts.reviewDiff.isBlank()) {
            val outcome = VerificationOutcome(
                VerificationOutcome.Transfer, null,
                "Нет полного набора изменений для независимой оценки.", control = true,
            )
            return@runCatching Check(outcome, listOf(charge))
        }
        val judge = task.withEvaluationMaterials()
        val request = judge.render(
            PromptStage.Evaluation, PromptContext(rubric = task.rubric, diff = artifacts.reviewDiff),
        )
        val review = workspace.isolated(trial.directory, copyProject = false) { empty ->
            val reply = agent.ask(
                judge.forRole(evaluating = true), empty, "Оценка переноса", request, snapshot.id, execution,
            )
            agent.verifyRelease(snapshot.id)
            reply
        }
        Check(task.rubric.transferOutcome(review.text), listOf(charge, review.charge))
    }.rethrowCancellation()

    private fun Experiment.independentInput(selected: Experiment): Experiment {
        val distinct = selected.prompt.isNotBlank() && prompt.trim() != selected.prompt.trim()
        require(project == selected.project && distinct) {
            "Для проверки нужна другая задача из этого проекта."
        }
        require(selected.rubric.criteria.isNotEmpty()) { "У другой задачи нет критериев проверки." }
        return Experiment(
            project = project, id = id, prompt = selected.prompt, promptDetails = selected.promptDetails,
            expected = selected.expected, expectedDetails = selected.expectedDetails, rubric = selected.rubric,
            assessment = assessmentProfile, examples = selected.examples,
        ).withExecution(executionProfile)
    }

    private fun Experiment.withEvaluationMaterials(): Experiment {
        val source = buildString {
            append(prompts.evaluation)
            if (promptDetails.attachments.isNotEmpty()) append("\n\nМатериалы задачи\n\${params.prompt_attachments}")
            if (expectedDetails.attachments.isNotEmpty()) append("\n\nЭталон\n\${params.expected_attachments}")
        }
        return copy(templates = prompts.with(PromptStage.Evaluation, source))
    }
}

private fun Rubric.transferOutcome(response: String): VerificationOutcome {
    val judgement = AssessmentResponse(response, criteria.map { it.levels.size }, through = true)
    val score = RubricScoring.evaluate(this, judgement.levels)
    val passed = when {
        judgement.problem != null -> null
        judgement.compilerError != null || judgement.regressions.isNotEmpty() || score.gate == Gate.Failed -> false
        score.weightedScore == null || score.gate == Gate.Undetermined -> null
        criteria.none { it.gate != null } -> score.scores.all { it == 1.0 }
        else -> true
    }
    val reason = judgement.problem ?: judgement.compilerError ?: judgement.regressions.firstOrNull()
        ?: judgement.evidence.joinToString("\n")
    return VerificationOutcome(
        VerificationOutcome.Transfer, passed, reason.redactSecrets().take(MaxReason), control = true,
    )
}
