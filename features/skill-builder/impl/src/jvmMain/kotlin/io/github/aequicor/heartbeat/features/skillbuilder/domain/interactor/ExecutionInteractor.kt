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
    @Suppress("LongMethod") // One linear run: prepare, execute, capture, evaluate and persist.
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
        var finished = false
        var response = ""
        var artifacts: ExecutionResult.Artifacts? = null
        var stage = ExecutionResult.Failure.Stage.Prepare
        var failure: ExecutionResult.Failure? = null
        try {
            dao.start(id, snapshot.id, environment, number)
            val edited: suspend (Set<String>) -> Unit = { files -> updateFiles(trial, files) }
            stage = ExecutionResult.Failure.Stage.Execute
            val worker = agent.ask(executor, trial.directory, "Исполнение", prompt, snapshot.id, id, edited)
            response = worker.text
            stage = ExecutionResult.Failure.Stage.Capture
            artifacts = trial.capture()
            preview(artifacts)
            val pending = ExecutionResult(id, environment, number, response,
                log = log(), artifacts = artifacts, activity = activity())
            stage = ExecutionResult.Failure.Stage.Save
            dao.record(pending, finished = false)
            stage = ExecutionResult.Failure.Stage.Evaluate
            evaluating(number)
            val review = context.copy(
                diff = artifacts.implementationDiff,
                response = response,
                diagnostic = worker.diagnostic.orEmpty(),
            )
            val request = snapshot.inputs.render(PromptStage.Evaluation, review)
            val assessor = agent.ask(evaluator, trial.directory, "Оценка", request, snapshot.id, id, edited)
            val result = evaluate(snapshot, pending, worker, assessor)
            // The engine is not required to expose a reliable read-only mode; always verify the tree.
            stage = ExecutionResult.Failure.Stage.Capture
            trial.capture()
            // Persist the report and its referenced images atomically before the checkout is restored.
            stage = ExecutionResult.Failure.Stage.Save
            withContext(NonCancellable) {
                dao.record(result, artifacts = worker.artifacts + assessor.artifacts)
                finished = true
            }
            result
        } catch (cause: kotlin.Throwable) {
            failure = failureOf(stage, cause)
            throw cause.asStructuredFailure(failure)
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
                    log = log() + listOfNotNull(failure?.logLine, failure?.hint),
                    artifacts = artifacts, activity = activity(), failure = failure)
                // Preserve the original failure even when the interrupted row cannot be written.
                runCatching { dao.record(interrupted) }.rethrowCancellation().onFailure { cause ->
                    System.err.println(
                        "heartbeat.skill: не удалось сохранить прерванный повтор $id: ${cause.message}",
                    )
                }
            }
        }
    }.rethrowCancellation()

    /** Runs only the evaluator over a stopped execution whose response and tree are still available. */
    @Throwable(CancellationException::class)
    suspend fun resume(
        snapshot: ExecutionSnapshot,
        trial: WorkspaceDataSource.Trial,
        pending: ExecutionResult,
        number: Int,
    ): Result<ExecutionResult> = runCatching {
        val evaluator = snapshot.inputs.forRole(evaluating = true)
        val variant = snapshot.inputs.hypotheses.firstOrNull { it.id == pending.environment }
        val context = PromptContext(variant = variant, criteria = snapshot.criteria, repeatNumber = number)
        evaluating(number)
        val before = trial.captureAll()
        val request = snapshot.inputs.render(
            PromptStage.Evaluation,
            context.copy(diff = before.implementationDiff, response = pending.response, diagnostic = ""),
        )
        val assessor = agent.ask(evaluator, trial.directory, "Оценка", request, snapshot.id, pending.id) {}
        val after = trial.captureAll()
        val worker = Reply(pending.response)
        val result = evaluate(
            snapshot,
            pending.copy(artifacts = after, failure = null),
            worker,
            assessor,
        )
        dao.record(result, artifacts = assessor.artifacts)
        result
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
        val counts = snapshot.rubric.criteria.map { it.levels.size }
        val count = counts.size
        val assessment = AssessmentResponse(assessor.text, counts)
        val failed = compilationFailure(worker, assessor, assessment)
        val levels = if (failed == null) assessment.levels else List(count) { null }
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

    private fun compilationFailure(worker: Reply, assessor: Reply, assessment: AssessmentResponse): String? =
        when (assessor.compiled ?: worker.compiled) {
            false -> assessor.diagnostic ?: worker.diagnostic ?: "Проект не компилируется"
            true -> null
            null -> assessment.compilerError
        }
}
