package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withExecution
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
        workspace.isolated(trial.directory, copyProject = true) { directory ->
            val worker = task.copy(
                expected = "", expectedDetails = Experiment.Details(), rubric = Rubric(),
                instructions = AgentInstructions(),
            )
            val reply = agent.ask(
                worker.forRole(evaluating = false), directory, "Перенос",
                worker.render(PromptStage.Execution), snapshot.id, execution,
                hasExecutionChanges = { trial.compareCopy(directory).reviewDiff.isNotBlank() },
            )
            agent.verifyRelease(snapshot.id)
            val artifacts = trial.compareCopy(directory)
            if (artifacts.incomplete || artifacts.reviewDiff.isBlank()) {
                val outcome = VerificationOutcome(
                    VerificationOutcome.Transfer, null,
                    "Нет полного набора изменений для независимой оценки.", control = true,
                )
                Check(outcome, listOf(reply.charge))
            } else assess(task, directory, snapshot.id, execution, artifacts.reviewDiff, reply.charge)
        }
    }.rethrowCancellation()

    private suspend fun assess(
        task: Experiment,
        directory: String,
        snapshot: String,
        execution: String,
        diff: String,
        charge: ExecutionResult.Charge,
    ): Check {
        val judge = task.withEvaluationMaterials()
        val progress = AssessmentProgress(task.rubric)
        val charges = mutableListOf(charge)
        suspend fun review(ids: List<Int>?): AssessmentResponse {
            val context = PromptContext(rubric = task.rubric, diff = diff, assessmentIds = ids)
            val request = progress.withGaps(judge.render(PromptStage.Evaluation, context), ids)
            val reply = workspace.assessCopy(directory) { copy ->
                val review = agent.ask(
                    judge.forRole(evaluating = true), copy, "Оценка переноса", request, snapshot, execution,
                    isolatedReview = true,
                )
                agent.verifyRelease(snapshot)
                review
            }
            charges.add(reply.charge)
            return progress.include(reply.text, reply.assessmentActions, projectCheck = true)
        }
        val initial = review(null)
        val missing = progress.retryIds
        val final = if (missing != null && initial.compilerError == null) review(missing) else initial
        progress.requireVerifiedAttempts()
        return Check(task.rubric.transferOutcome(progress, final.compilerError), charges.toList())
    }

    private fun Experiment.independentInput(selected: Experiment): Experiment {
        val distinct = selected.prompt.isNotBlank() && prompt.trim() != selected.prompt.trim()
        require(project == selected.project && distinct) {
            "Для проверки нужна другая задача из этого проекта."
        }
        require(selected.rubric.criteria.isNotEmpty()) { "У другой задачи нет критериев проверки." }
        return Experiment(
            project = project, id = id, prompt = selected.prompt, promptDetails = selected.promptDetails,
            expected = selected.expected, expectedDetails = selected.expectedDetails, rubric = selected.rubric,
            assessment = assessmentProfile, instructions = selected.instructions,
        ).withExecution(executionProfile)
    }

    private fun Experiment.withEvaluationMaterials(): Experiment {
        val source = buildString {
            append(prompts.evaluation)
            if (promptDetails.attachments.isNotEmpty() || promptDetails.files.isNotEmpty()) {
                append("\n\nTask materials\n\${params.prompt_attachments}")
            }
            if (expectedDetails.attachments.isNotEmpty() || expectedDetails.files.isNotEmpty()) {
                append("\n\nReference material\n\${params.expected_attachments}")
            }
        }
        return copy(templates = prompts.with(PromptStage.Evaluation, source))
    }
}

private fun Rubric.transferOutcome(judgement: AssessmentProgress, compilerError: String?): VerificationOutcome {
    val score = RubricScoring.evaluate(this, judgement.levels)
    val passed = when {
        judgement.problem != null -> null
        compilerError != null || judgement.regressions.isNotEmpty() || score.gate == Gate.Failed -> false
        score.weightedScore == null || score.gate == Gate.Undetermined -> null
        criteria.none { it.gate != null } -> score.scores.all { it == 1.0 }
        else -> true
    }
    val reason = judgement.problem ?: compilerError ?: judgement.regressions.firstOrNull()
        ?: judgement.evidence.joinToString("\n")
    return VerificationOutcome(
        VerificationOutcome.Transfer, passed, reason.redactSecrets().take(MaxReason), control = true,
    )
}
