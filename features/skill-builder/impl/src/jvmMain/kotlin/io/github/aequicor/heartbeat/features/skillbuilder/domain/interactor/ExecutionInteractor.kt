package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ExperimentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Verification
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.RubricScoring
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class ExecutionInteractor(
    private val dao: ExperimentDataSource,
    private val agent: AgentDataSource,
    private val log: () -> List<String>,
    private val activity: () -> List<ExecutionResult.Activity>,
    private val preview: (ExecutionResult.Artifacts) -> Unit,
    private val evaluating: (Int) -> Unit,
) {

    @Throwable(CancellationException::class)
    suspend fun execute(
        snapshot: ExecutionSnapshot,
        trial: WorkspaceDataSource.Trial,
        variant: Hypothesis?,
        number: Int,
    ): Result<ExecutionResult> = runCatching {
        val executor = snapshot.inputs.forRole(evaluating = false)
        val evaluator = snapshot.inputs.forRole(evaluating = true)
        val id = Uuid.random().toString()
        val environment = variant?.id ?: "baseline"
        val context = PromptContext(variant = variant, criteria = snapshot.criteria, repeatNumber = number)
        val prompt = snapshot.inputs.render(PromptStage.Execution, context)
        dao.start(id, snapshot.id, environment, number)
        var finished = false
        var response = ""
        var artifacts: ExecutionResult.Artifacts? = null
        try {
            val edited: suspend (Set<String>) -> Unit = { files -> updateFiles(trial, files) }
            val worker = agent.ask(executor, trial.directory, "Исполнение", prompt, snapshot.id, id, edited)
            response = worker.text
            artifacts = trial.capture()
            preview(artifacts)
            val pending = ExecutionResult(id, environment, number, response,
                log = log(), artifacts = artifacts, activity = activity())
            dao.record(pending, finished = false)
            evaluating(number)
            val review = context.copy(
                diff = artifacts.implementationDiff,
                response = response,
                diagnostic = worker.diagnostic.orEmpty(),
            )
            val request = snapshot.inputs.render(PromptStage.Evaluation, review)
            val assessor = agent.ask(evaluator, trial.directory, "Оценка", request, snapshot.id, id, edited)
            val result = evaluate(snapshot, pending, worker, assessor)
            if (executor.writeInProject || evaluator.writeInProject) trial.capture()
            // Persist the report and its referenced images atomically before the checkout is restored.
            withContext(NonCancellable) {
                dao.record(result, artifacts = worker.artifacts + assessor.artifacts)
                finished = true
            }
            result
        } finally {
            if (!finished) withContext(NonCancellable) {
                if (artifacts == null) {
                    artifacts = runCatching {
                        trial.capture()
                    }.rethrowCancellation().getOrElse {
                        ExecutionResult.Artifacts(missing = listOf("Захват артефактов прерван или недоступен."))
                    }
                }
                val count = snapshot.rubric.criteria.size
                val interrupted = ExecutionResult(id, environment, number, response,
                    scores = List(count) { null },
                    levels = List(count) { null },
                    gate = Gate.Undetermined,
                    evidence = List(count) { "Проверка прервана. Доказательства неполные" },
                    log = log(), artifacts = artifacts, activity = activity())
                dao.record(interrupted)
            }
        }
    }.rethrowCancellation()

    private suspend fun updateFiles(trial: WorkspaceDataSource.Trial, files: Set<String>) {
        trial.edited(files)
        val current = trial.preview()
        if (current != null) preview(current)
    }

    private fun evaluate(
        snapshot: ExecutionSnapshot,
        pending: ExecutionResult,
        worker: Reply,
        assessor: Reply,
    ): ExecutionResult {
        val count = snapshot.rubric.criteria.size
        val assessment = AssessmentResponse(assessor.text, count)
        val failed = compilationFailure(worker, assessor, assessment)
        val levels = if (failed == null) assessment.scores.map { it.asLevel() } else List(count) { null }
        val scored = RubricScoring.evaluate(snapshot.rubric, levels)
        val checks = buildList {
            if (failed != null) add(failed)
            assessment.problem?.let { add(it) }
            addAll(assessment.checks)
        }.distinct()
        return pending.copy(
            scores = if (failed == null) scored.scores else List(count) { 0.0 },
            levels = levels,
            weightedScore = if (failed == null) scored.weightedScore else 0.0,
            gate = when {
                failed != null -> Gate.Failed
                assessment.problem != null -> Gate.Undetermined
                else -> scored.gate
            },
            unmatchedScores = if (failed == null) assessment.unmatchedScores else listOf(),
            evidence = if (failed == null) assessment.evidence else List(count) { failed },
            reportMarkdown = assessment.reportMarkdown,
            regressions = assessment.regressions,
            activity = activity(),
            checks = checks,
            log = log(),
            verification = when {
                failed != null -> Verification.CompileFailed
                assessment.problem != null -> Verification.Unavailable
                else -> Verification.Assessed
            },
        )
    }

    private fun Double?.asLevel(): Int? = when (this) {
        0.0 -> 1
        0.5 -> 2
        1.0 -> 3
        else -> null
    }

    private fun compilationFailure(worker: Reply, assessor: Reply, assessment: AssessmentResponse): String? =
        when (assessor.compiled ?: worker.compiled) {
            false -> assessor.diagnostic ?: worker.diagnostic ?: "Проект не компилируется"
            true -> null
            null -> assessment.compilerError
        }
}
