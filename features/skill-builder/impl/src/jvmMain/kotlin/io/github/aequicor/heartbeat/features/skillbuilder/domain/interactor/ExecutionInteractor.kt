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
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationOutcome
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.taskMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.compilerDiagnostic
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class ExecutionInteractor(
    private val dao: ExperimentDataSource,
    private val agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val verification: VerificationInteractor,
    private val log: () -> List<String>,
    private val activity: () -> List<ExecutionResult.Activity>,
    private val preview: (ExecutionResult.Artifacts) -> Unit,
    private val evaluating: (Int) -> Unit,
) {

    private val transfer = TransferInteractor(workspace, agent)
    private val repair = BuildRepairInteractor(agent, workspace, verification)

    @Throwable(CancellationException::class)
    @Suppress("LongMethod") // One linear run: prepare, execute, capture, evaluate and persist.
    suspend fun execute(
        snapshot: ExecutionSnapshot,
        trial: WorkspaceDataSource.Trial,
        variant: Hypothesis?,
        number: Int,
    ): Result<ExecutionResult> = runCatching {
        val started = TimeSource.Monotonic.markNow()
        val executor = snapshot.inputs.forRole(evaluating = false)
        val environment = variant?.id ?: "baseline"
        val pendingId = snapshot.results.singleOrNull {
            it.environment == environment && !it.restored && it.number == number
        }?.id
        val id = pendingId ?: Uuid.random().toString()
        val throughVariant = variant?.takeIf { it.throughRepeatLimit != null }
        val context = PromptContext(variant = variant, criteria = snapshot.criteria, repeatNumber = number)
        val prompt = snapshot.taskMessage(variant, preview = false)
        val outcomes = mutableListOf<VerificationOutcome>()
        var checkpoint: ExecutionResult? = null
        var finished = false
        var response = ""
        var artifacts: ExecutionResult.Artifacts? = null
        var stage = ExecutionResult.Failure.Stage.Prepare
        var failure: ExecutionResult.Failure? = null
        try {
            dao.start(snapshot.id, ExecutionResult(id, environment, number, variant = throughVariant))
            val edited: suspend (Set<String>) -> Unit = { files -> updateFiles(trial, files) }
            stage = ExecutionResult.Failure.Stage.Execute
            val independent = transfer.check(snapshot, trial, id).getOrThrow()
            independent?.let { outcomes.add(it.outcome) }
            val worker = agent.ask(executor, trial.directory, "Исполнение", prompt, snapshot.id, id, edited)
            response = worker.text
            stage = ExecutionResult.Failure.Stage.Capture
            artifacts = trial.capture()
            preview(artifacts)
            val evidence = verification.check(snapshot, trial, artifacts).getOrThrow()
            outcomes += evidence.outcomes
            val primary = ExecutionResult(id, environment, number, response,
                log = log(), artifacts = artifacts, activity = activity(), variant = throughVariant,
                outcomes = outcomes.toList(), charges = independent?.charges.orEmpty() + worker.charge,
                elapsedMillis = started.elapsedNow().inWholeMilliseconds, assessmentReady = true,
                pendingImages = evidence.images, pendingCaptions = evidence.captions)
            checkpoint = primary
            stage = ExecutionResult.Failure.Stage.Save
            dao.record(primary, finished = false)
            val sites = CompilerSite.find(snapshot, artifacts, primary.outcomes)
            val pending = if (sites.isEmpty()) primary else {
                val reviewed = repair.correct(snapshot, trial, primary, sites).getOrThrow()
                verifyEvidence(artifacts, trial.capture())
                val saved = reviewed.copy(
                    log = log(), activity = activity(), elapsedMillis = started.elapsedNow().inWholeMilliseconds,
                )
                dao.record(saved, finished = false)
                checkpoint = saved
                preview(checkNotNull(saved.artifacts))
                saved
            }
            stage = ExecutionResult.Failure.Stage.Evaluate
            evaluating(number)
            val assessor = assess(snapshot, trial.directory, pending, context)
            val result = snapshot.withComparison(evaluate(snapshot, pending, worker, assessor))
                .withEvidence(pending.pendingImages, pending.pendingCaptions, started.elapsedNow().inWholeMilliseconds)
            stage = ExecutionResult.Failure.Stage.Capture
            verifyEvidence(artifacts, trial.capture())
            // Persist the report and its referenced images atomically before the checkout is restored.
            stage = ExecutionResult.Failure.Stage.Save
            withContext(NonCancellable) {
                dao.record(result, artifacts = worker.artifacts + assessor.artifacts + pending.pendingImages)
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
                    variant = throughVariant, outcomes = checkpoint?.outcomes ?: outcomes.toList(),
                    buildRepair = checkpoint?.buildRepair,
                    elapsedMillis = started.elapsedNow().inWholeMilliseconds,
                    assessmentReady = checkpoint != null, charges = checkpoint?.charges.orEmpty(),
                    pendingImages = checkpoint?.pendingImages.orEmpty(),
                    pendingCaptions = checkpoint?.pendingCaptions.orEmpty(),
                    scores = List(count) { null },
                    levels = List(count) { null },
                    gate = Gate.Undetermined,
                    evidence = List(count) { "Проверка прервана. Доказательства неполные" },
                    log = log() + listOfNotNull(failure?.logLine, failure?.hint),
                    artifacts = checkpoint?.artifacts ?: artifacts, activity = activity(), failure = failure)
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
        val variant = snapshot.variantFor(pending)
        check(variant != null || pending.environment == "baseline") {
            "Не удалось восстановить проверявшуюся версию гипотезы."
        }
        val context = PromptContext(variant = variant, criteria = snapshot.criteria, repeatNumber = number)
        evaluating(number)
        val before = trial.captureAll()
        check(pending in snapshot.results && !pending.restored) { "Прерванный повтор изменился." }
        val captured = pending.buildRepair?.original ?: pending.artifacts
        val reuse = captured == before && pending.assessmentReady
        val evidence = if (reuse) {
            VerificationInteractor.Evidence(pending.outcomes, pending.pendingImages, pending.pendingCaptions)
        } else verification.check(snapshot, trial, before).getOrThrow()
        val independent = pending.outcomes.filter { it.label == VerificationOutcome.Transfer }
        check(snapshot.independentTask == null || independent.isNotEmpty()) { "Продолжите серию с контрольной задачи." }
        val updated = pending.copy(
            artifacts = if (reuse) pending.artifacts else before,
            buildRepair = pending.buildRepair.takeIf { reuse },
            outcomes = (independent + evidence.outcomes).distinctBy { it.label to it.attempt },
            pendingImages = evidence.images, pendingCaptions = evidence.captions, assessmentReady = true,
        )
        finishAssessment(snapshot, updated, trial.directory, context) {
            verifyEvidence(before, trial.captureAll())
        }
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun resumeAssessment(
        snapshot: ExecutionSnapshot,
        pending: ExecutionResult,
        directory: String,
    ): Result<ExecutionResult> = runCatching {
        check(pending in snapshot.results && !pending.restored)
        check(pending.assessmentReady && pending.artifacts != null)
        evaluating(pending.number)
        finishAssessment(snapshot, pending, directory, PromptContext()) {}
    }.rethrowCancellation()

    private suspend fun finishAssessment(
        snapshot: ExecutionSnapshot,
        checkpoint: ExecutionResult,
        directory: String,
        context: PromptContext,
        verify: suspend () -> Unit,
    ): ExecutionResult {
        val started = TimeSource.Monotonic.markNow()
        val evidence = VerificationInteractor.Evidence(
            checkpoint.outcomes, checkpoint.pendingImages, checkpoint.pendingCaptions,
        ).forAssessment(snapshot, checkNotNull(checkpoint.artifacts))
        val pending = checkpoint.copy(
            outcomes = evidence.outcomes, pendingImages = evidence.images, pendingCaptions = evidence.captions,
        )
        dao.record(pending, finished = false)
        val assessor = assess(snapshot, directory, pending, context)
        verify()
        val assessed = evaluate(snapshot, pending.copy(failure = null), Reply(pending.response), assessor)
        val elapsed = (pending.elapsedMillis ?: 0L) + started.elapsedNow().inWholeMilliseconds
        val result = snapshot.withComparison(assessed)
            .withEvidence(pending.pendingImages, pending.pendingCaptions, elapsed)
        dao.record(result, artifacts = assessor.artifacts + pending.pendingImages)
        return result
    }

    private suspend fun assess(
        snapshot: ExecutionSnapshot,
        directory: String,
        pending: ExecutionResult,
        context: PromptContext,
    ): Reply {
        val artifacts = checkNotNull(pending.artifacts)
        val observations = pending.finalOutcomes
        val checks = observations.filterNot { it.label == VerificationOutcome.Transfer }.map { outcome ->
            val evidence = if (outcome.control) outcome.detail else outcome.buildFailure()
            if (evidence == null) outcome.summary else "${outcome.summary}. $evidence"
        }
        val labels = observations.filter { it.control }.map { it.label }.toSet()
        val frames = pending.pendingImages.filterKeys { path ->
            pending.pendingCaptions[path].orEmpty().lineSequence().any { it in labels }
        }
        val request = snapshot.evaluationPrompt(
            context.copy(diff = artifacts.reviewDiff),
            incomplete = artifacts.incomplete,
            checks = checks,
        ).copy(frames = frames.values.toList())
        return workspace.isolated(directory, copyProject = false) { empty ->
            agent.ask(snapshot.inputs.forRole(evaluating = true), empty, "Оценка", request, snapshot.id, pending.id)
        }
    }

    private fun verifyEvidence(before: ExecutionResult.Artifacts, after: ExecutionResult.Artifacts) {
        check(before == after) { "Изменения проекта во время оценки. Результат не подтверждён." }
    }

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
        val assessment = AssessmentResponse(assessor.text, counts, through = true)
        val failed = pending.compilationFailure(worker, assessor, assessment)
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
            gate = pending.admission(scored.gate, failed, assessment.problem),
            unmatchedScores = if (failed == null) assessment.unmatchedScores else listOf(),
            evidence = if (failed == null) assessment.evidence else List(count) { failed },
            reportMarkdown = pending.buildReport(failed, assessment.reportMarkdown),
            charges = pending.charges + assessor.charge,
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

    private fun ExecutionResult.admission(score: Gate, buildError: String?, assessmentError: String?): Gate = when {
        buildError != null || finalOutcomes.any { it.passed == false } -> Gate.Failed
        assessmentError != null || artifacts?.incomplete == true || finalOutcomes.any { it.passed == null } ->
            Gate.Undetermined
        else -> score
    }

    private fun ExecutionResult.compilationFailure(
        worker: Reply,
        assessor: Reply,
        assessment: AssessmentResponse,
    ): String? {
        val checks = finalOutcomes
        checks.firstNotNullOfOrNull { it.buildFailure() }?.let { return it }
        // A successful host build of the final tree supersedes any intermediate failures during execution.
        if (checks.any { it.passed == true && it.includesBuild() }) return null
        if (assessment.compilerError != null) return assessment.compilerError
        return when (assessor.compiled ?: worker.compiled) {
            false -> assessor.diagnostic ?: worker.diagnostic ?: "Проект не компилируется"
            true -> null
            null -> assessment.compilerError
        }
    }
}

private fun ExecutionResult.buildReport(failure: String?, report: String): String {
    val final = failure?.let { "**Ошибка сборки · 0%**\n\n$it" } ?: report
    val correction = buildRepair ?: return final
    return buildString {
        appendLine("### Проверка сборки")
        appendLine("Первичное решение не скомпилировалось и получило 0 баллов.")
        appendLine()
        if (correction.accepted) {
            val site = correction.diagnostic.filter { !it.isISOControl() && it != '`' }
            appendLine("`$site`")
            appendLine()
        }
        appendLine()
        appendLine(correction.reason)
        if (correction.accepted) appendLine("Оценка ниже относится к исправленной копии.")
        correction.retest.filter { it.passed != true }.forEach { appendLine("- ${it.summary}") }
        appendLine()
        append(final)
    }
}

private const val LegacyBuild = "Сборка"

private fun VerificationOutcome.buildFailure(): String? {
    if (control || passed != false) return null
    return when (label) {
        LegacyBuild -> "Сборка завершилась с ошибкой."
        VerificationOutcome.Automatic -> detail.compilerDiagnostic()?.let { "Ошибка компиляции. $it" }
        else -> null
    }
}

private fun VerificationOutcome.includesBuild(): Boolean =
    !control && (label == LegacyBuild || label == VerificationOutcome.Automatic &&
        (target?.startsWith("gradle:") == true || target?.endsWith(":build") == true))

/** Only trusted captured frames are referenced here. Missing frames never imply that a UI was observed. */
internal fun ExecutionResult.withEvidence(
    images: Map<String, String>,
    captions: Map<String, String>,
    duration: Long,
): ExecutionResult {
    val report = buildString {
        append(reportMarkdown)
        if (images.isNotEmpty()) append("\n\n### Снимки проверок\n")
        images.keys.forEach { path ->
            val caption = captions[path].orEmpty().lineSequence().joinToString(" · ")
                .filter { !it.isISOControl() && it !in "[]()!<>" }
            append("\n![" + caption.ifBlank { "Снимок проверки" } + "](" + path + ")\n")
        }
    }
    return copy(
        reportMarkdown = report.trim(), elapsedMillis = duration, assessmentReady = false,
        pendingImages = mapOf(), pendingCaptions = mapOf(),
    )
}
