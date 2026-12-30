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
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.taskMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.compilerDiagnostic
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val PreviewIntervalMillis = 1_500L

internal class ExecutionInteractor(
    private val dao: ExperimentDataSource,
    private val agent: AgentDataSource,
    private val workspace: WorkspaceDataSource,
    private val verification: VerificationInteractor,
    private val events: Events = Events(),
    private val evaluating: (Int) -> Unit,
) {

    class Events(
        val log: () -> List<String> = { listOf() },
        val activity: () -> List<ExecutionResult.Activity> = { listOf() },
        val preview: (ExecutionResult.Artifacts) -> Unit = {},
        val onMissing: (List<Int>) -> Unit = {},
        val onCapture: () -> Unit = {},
        val shouldPause: suspend (String, Int) -> Boolean = { _, _ -> false },
    )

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
            stage = ExecutionResult.Failure.Stage.Execute
            val independent = transfer.check(snapshot, trial, id).getOrThrow()
            independent?.let { outcomes.add(it.outcome) }
            val worker = withLivePreview(trial) { edited ->
                agent.ask(
                    executor, trial.directory, "Исполнение", prompt, snapshot.id, id, edited,
                    hasExecutionChanges = {
                        stage = ExecutionResult.Failure.Stage.Capture
                        val changed = trial.capture().reviewDiff.isNotBlank()
                        stage = ExecutionResult.Failure.Stage.Execute
                        changed
                    },
                )
            }
            response = worker.text
            stage = ExecutionResult.Failure.Stage.Capture
            events.onCapture()
            artifacts = trial.capture()
            events.preview(artifacts)
            val evidence = if (snapshot.availableChecks != null) {
                verification.check(snapshot, trial, artifacts).getOrThrow()
                    .withIllustrations(worker.illustrations, "Изображение из ответа исполнителя")
            } else {
                VerificationInteractor.Evidence(listOf())
                    .withIllustrations(worker.illustrations, "Изображение из ответа исполнителя")
            }
            outcomes += evidence.outcomes
            val primary = ExecutionResult(id, environment, number, response,
                log = events.log(), artifacts = artifacts, activity = events.activity(), variant = throughVariant,
                outcomes = outcomes.toList(), charges = independent?.charges.orEmpty() + worker.charge,
                elapsedMillis = started.elapsedNow().inWholeMilliseconds, assessmentReady = true,
                pendingImages = evidence.images, pendingCaptions = evidence.captions)
            checkpoint = primary
            stage = ExecutionResult.Failure.Stage.Save
            dao.record(primary, finished = false)
            val sites = CompilerSite.find(
                snapshot, artifacts, primary.outcomes, trial.directory,
                workerDiagnostic = if (snapshot.repairCompilation) primary.repairHint(worker) else null,
            )
            val pending = if (sites.isEmpty()) primary else {
                val reviewed = repair.correct(snapshot, trial, primary, sites).getOrThrow()
                verifyEvidence(artifacts, trial.capture())
                val saved = reviewed.copy(
                    log = events.log(), activity = events.activity(),
                    elapsedMillis = started.elapsedNow().inWholeMilliseconds,
                )
                dao.record(saved, finished = false)
                checkpoint = saved
                events.preview(checkNotNull(saved.artifacts))
                saved
            }
            if (events.shouldPause(environment, number)) {
                val waiting = pending.copy(review = ExecutionResult.Review.Waiting)
                withContext(NonCancellable) {
                    dao.record(waiting, finished = false)
                    finished = true
                }
                return@runCatching waiting
            }
            stage = ExecutionResult.Failure.Stage.Evaluate
            evaluating(number)
            val review = assess(snapshot, trial.directory, pending, context) { checkpoint = it }
            val evaluatorImages = VerificationInteractor.Evidence(listOf())
                .withIllustrations(review.illustrations, "Изображение от оценщика")
            val images = pending.pendingImages + evaluatorImages.images
            val captions = pending.pendingCaptions + evaluatorImages.captions
            val result = snapshot.withComparison(review.result)
                .withEvidence(images, captions, started.elapsedNow().inWholeMilliseconds)
            stage = ExecutionResult.Failure.Stage.Capture
            verifyEvidence(artifacts, trial.captureAfterAssessment(artifacts))
            // Persist the report and its referenced images atomically before the checkout is restored.
            stage = ExecutionResult.Failure.Stage.Save
            withContext(NonCancellable) {
                dao.record(result, artifacts = worker.artifacts + review.artifacts + images)
                finished = true
            }
            result
        } catch (cause: kotlin.Throwable) {
            failure = failureOf(stage, cause)
            throw cause.asStructuredFailure(failure)
        } finally {
            if (!finished) withContext(NonCancellable) {
                artifacts = trial.captureInterrupted(artifacts, stage)
                val count = snapshot.rubric.criteria.size
                val captured = checkpoint ?: ExecutionResult(
                    id, environment, number, response, variant = throughVariant,
                    outcomes = outcomes.toList(), artifacts = artifacts,
                )
                val interrupted = captured.copy(
                    elapsedMillis = started.elapsedNow().inWholeMilliseconds,
                    scores = captured.scores.ifEmpty { List(count) { null } },
                    levels = captured.levels.ifEmpty { List(count) { null } },
                    gate = Gate.Undetermined,
                    evidence = captured.evidence.ifEmpty {
                        List(count) { "Проверка прервана. Доказательства неполные" }
                    },
                    log = events.log() + listOfNotNull(failure?.logLine, failure?.hint),
                    activity = events.activity(), failure = failure,
                )
                // Preserve the original failure even when the interrupted row cannot be written.
                runCatching { dao.record(interrupted, finished = captured.levels.isEmpty()) }
                    .rethrowCancellation().onFailure { cause ->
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
        retainedPatchHash: String? = null,
        feedback: String = "",
    ): Result<ExecutionResult> = runCatching {
        val variant = snapshot.variantFor(pending)
        check(variant != null || pending.environment == "baseline") {
            "Не удалось восстановить проверявшуюся версию гипотезы."
        }
        val context = PromptContext(variant = variant, criteria = snapshot.criteria, repeatNumber = number)
        evaluating(number)
        check(pending in snapshot.results && !pending.restored) { "Прерванный повтор изменился." }
        val before = trial.interruptedChanges(pending, retainedPatchHash)
        val captured = pending.buildRepair?.original ?: pending.artifacts
        val reuse = captured == before && pending.assessmentReady
        val evidence = when {
            reuse -> VerificationInteractor.Evidence(pending.outcomes, pending.pendingImages, pending.pendingCaptions)
            snapshot.availableChecks != null -> verification.check(snapshot, trial, before).getOrThrow()
            else -> VerificationInteractor.Evidence(listOf())
        }
        val independent = pending.outcomes.filter { it.label == VerificationOutcome.Transfer }
        check(snapshot.independentTask == null || independent.isNotEmpty()) { "Продолжите серию с контрольной задачи." }
        val updated = pending.withResumedEvidence(feedback, before, reuse, independent, evidence)
        finishAssessment(snapshot, updated, trial.directory, context) {
            val after = if (trial.directory == trial.sourceDirectory || retainedPatchHash != null) {
                trial.interruptedChanges(pending, retainedPatchHash)
            } else trial.captureAfterAssessment(before)
            verifyEvidence(before, after)
        }
    }.rethrowCancellation()

    @Throwable(CancellationException::class)
    suspend fun resumeSaved(
        snapshot: ExecutionSnapshot,
        pending: ExecutionResult,
        path: String,
        folder: String,
    ): Result<ExecutionResult> = runCatching {
        check(pending in snapshot.results && !pending.restored)
        workspace.withRestoredResult(snapshot, pending, path, folder) { trial ->
            resumeAssessment(snapshot, pending, trial.directory) {
                agent.verifyReplay(snapshot, pending, trial)
            }.getOrThrow()
        }
    }.rethrowCancellation()

    /** The caller supplies an isolated assessment directory, never the original project. */
    @Throwable(CancellationException::class)
    suspend fun resumeAssessment(
        snapshot: ExecutionSnapshot,
        pending: ExecutionResult,
        directory: String,
        verify: suspend () -> Unit = {},
    ): Result<ExecutionResult> = runCatching {
        check(pending in snapshot.results && !pending.restored)
        val saved = snapshot.forAssessment(pending)
        evaluating(saved.number)
        finishAssessment(snapshot, saved, directory, PromptContext(), verify)
    }.rethrowCancellation()

    /** Both first assessment after editing and filling gaps use the same frozen result and private view. */
    @Throwable(CancellationException::class)
    suspend fun assessSavedResult(
        snapshot: ExecutionSnapshot,
        row: ExecutionResult,
        path: String,
        trial: WorkspaceDataSource.Trial,
    ): Result<Unit> = runCatching {
        check(row in snapshot.results && row.restored)
        check(row.review == ExecutionResult.Review.Editing || row.missingGrades)
        val captured = checkNotNull(row.artifacts)
        verifyEvidence(captured, trial.capture())
        val pending = snapshot.forAssessment(row.copy(
            review = null, restored = false, assessmentReady = true, reportMarkdown = row.evaluatorReport(),
        ))
        evaluating(row.number)
        val started = TimeSource.Monotonic.markNow()
        val review = assess(snapshot, trial.directory, pending, PromptContext(), null)
        check(review.result.verification != Verification.Unavailable) {
            "Оценщик не вернул корректный отчёт. Сохранённый результат можно оценить повторно."
        }
        agent.verifyRelease(snapshot.id)
        verifyEvidence(captured, trial.captureAfterAssessment(captured))
        val evidence = VerificationInteractor.Evidence(row.outcomes, row.pendingImages, row.pendingCaptions)
            .withIllustrations(review.illustrations, "Изображение от оценщика")
        val duration = (row.elapsedMillis ?: 0L) + started.elapsedNow().inWholeMilliseconds
        val result = snapshot.withComparison(review.result)
            .withEvidence(evidence.images, evidence.captions, duration).copy(restored = true)
        if (row.missingGrades) {
            check(row.levels.indices.all { row.levels[it] == null || row.levels[it] == result.levels.getOrNull(it) }) {
                "Изменились уже подтверждённые уровни. Сохранённый отчёт оставлен без изменений."
            }
            check(result.levels != row.levels || result.evidence != row.evidence) {
                "Оценщик не получил новых данных. Предыдущий отчёт сохранён."
            }
        }
        val previous = if (row.missingGrades) dao.reportImages(snapshot.inputs.id, row.id).orEmpty() else mapOf()
        val sources = review.artifacts + evidence.images + previous
        val images = dao.captureReportImages(result.reportMarkdown, trial.directory, sources)
        dao.replaceAssessments(snapshot, snapshot.worktree?.project ?: path, listOf(result), mapOf(row.id to images))
    }.rethrowCancellation()

    /** Work from frozen evidence only. Keep every old grade visible in storage until the whole batch succeeds. */
    @Throwable(CancellationException::class)
    suspend fun reassess(
        snapshot: ExecutionSnapshot,
        directory: String,
        folder: String,
        onStart: (ExecutionResult) -> Unit,
    ): Result<Unit> = runCatching {
        val graded = mutableListOf<ExecutionResult>()
        val images = mutableMapOf<String, Map<String, String>>()
        val replies = snapshot.results.map { row ->
            check(row.response.isNotBlank()) { "Отсутствует сохранённый ответ исполнителя." }
            snapshot.forAssessment(row.copy(assessmentReady = true))
        }
        for (saved in replies) {
            val pending = ExecutionResult(
                saved.id, saved.environment, saved.number, saved.response,
                variant = saved.variant, artifacts = saved.artifacts, outcomes = saved.outcomes,
                buildRepair = saved.buildRepair, charges = saved.charges, elapsedMillis = saved.elapsedMillis,
                pendingImages = saved.pendingImages, pendingCaptions = saved.pendingCaptions,
                activity = saved.activity.filterNot { it.phase == "Оценка" }, log = saved.log,
            )
            onStart(pending)
            evaluating(pending.number)
            val started = TimeSource.Monotonic.markNow()
            workspace.withRestoredResult(snapshot, saved, directory, folder) { trial ->
                val review = assess(snapshot, trial.directory, pending, PromptContext(), null)
                check(review.result.verification != Verification.Unavailable) {
                    "Оценщик не вернул корректный отчёт. Прежние оценки сохранены."
                }
                agent.verifyReplay(snapshot, saved, trial)
                val evidence = VerificationInteractor.Evidence(
                    saved.outcomes, saved.pendingImages, saved.pendingCaptions,
                ).withIllustrations(review.illustrations, "Изображение от оценщика")
                val duration = (saved.elapsedMillis ?: 0L) + started.elapsedNow().inWholeMilliseconds
                val result = snapshot.copy(results = graded).withComparison(review.result)
                    .withEvidence(evidence.images, evidence.captions, duration)
                graded += result.copy(restored = true)
                images[saved.id] = dao.captureReportImages(
                    result.reportMarkdown, trial.directory, review.artifacts + evidence.images,
                )
            }
        }
        dao.replaceAssessments(snapshot, snapshot.worktree?.project ?: directory, graded, images)
    }.rethrowCancellation()

    private suspend fun finishAssessment(
        snapshot: ExecutionSnapshot,
        checkpoint: ExecutionResult,
        directory: String,
        context: PromptContext,
        verify: suspend () -> Unit,
    ): ExecutionResult {
        val started = TimeSource.Monotonic.markNow()
        val evidence = if (snapshot.availableChecks != null) {
            VerificationInteractor.Evidence(
                checkpoint.outcomes, checkpoint.pendingImages, checkpoint.pendingCaptions,
            ).forAssessment(snapshot, checkNotNull(checkpoint.artifacts))
        } else {
            VerificationInteractor.Evidence(
                checkpoint.outcomes, checkpoint.pendingImages, checkpoint.pendingCaptions,
            ).distinctFrames()
        }
        val pending = checkpoint.copy(
            outcomes = evidence.outcomes, pendingImages = evidence.images, pendingCaptions = evidence.captions,
        )
        dao.record(pending, finished = false)
        val review = assess(snapshot, directory, pending.copy(failure = null), context) {}
        verify()
        val elapsed = (pending.elapsedMillis ?: 0L) + started.elapsedNow().inWholeMilliseconds
        val result = snapshot.withComparison(review.result.copy(review = null))
            .withEvidence(pending.pendingImages, pending.pendingCaptions, elapsed)
        dao.record(result, artifacts = review.artifacts + pending.pendingImages)
        return result
    }

    private data class Review(
        val result: ExecutionResult,
        val artifacts: Map<String, String>,
        val illustrations: List<String>,
    )

    private suspend fun assess(
        snapshot: ExecutionSnapshot,
        directory: String,
        pending: ExecutionResult,
        context: PromptContext,
        onPartial: ((ExecutionResult) -> Unit)?,
    ): Review {
        val progress = AssessmentProgress(snapshot.rubric, pending, snapshot.jsonChecks(pending.response))
        val resumed = progress.remainingOnResume
        val first = askEvaluator(snapshot, directory, pending, context, progress, resumed)
        val result = evaluate(snapshot, pending, first, progress)
        val missing = progress.retryIds
        // One targeted follow-up per assessment. Missing evidence must never cause an unbounded agent loop.
        if (missing == null || result.verification == Verification.CompileFailed) {
            return Review(result, first.artifacts, first.illustrations)
        }
        val partial = result.copy(
            gate = null, weightedScore = null, reportMarkdown = progress.report, assessmentReady = true,
            checks = progress.checks,
        )
        if (onPartial != null) {
            onPartial(partial)
            dao.record(partial, finished = false)
        }
        val next = askEvaluator(snapshot, directory, partial, context, progress, missing)
        val completed = evaluate(snapshot, partial, next, progress)
        progress.requireVerifiedAttempts()
        return Review(completed, first.artifacts + next.artifacts, first.illustrations + next.illustrations)
    }

    private suspend fun askEvaluator(
        snapshot: ExecutionSnapshot,
        directory: String,
        pending: ExecutionResult,
        context: PromptContext,
        progress: AssessmentProgress,
        ids: List<Int>?,
    ): Reply {
        if (ids != null) events.onMissing(ids)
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
            checks = checks, assessmentIds = ids,
            executorResponse = pending.response,
        ).copy(frames = frames.values.toList())
        val targeted = progress.withGaps(request, ids)
        val guided = snapshot.preparation?.advise(targeted) ?: targeted
        suspend fun review(folder: String) = agent.ask(
            snapshot.inputs.forRole(evaluating = true), folder, "Оценка", guided, snapshot.id, pending.id,
            isolatedReview = true,
        )
        // A run can keep the executor's changes in the checkout. Protect those from evaluator writes.
        return if (workspace.isExecutionView(directory)) review(directory)
        else workspace.assessCopy(directory, ::review)
    }

    private suspend fun withLivePreview(
        trial: WorkspaceDataSource.Trial,
        execute: suspend (onEdited: suspend (Set<String>) -> Unit) -> Reply,
    ): Reply = coroutineScope {
        val updates = Mutex()
        val watcher = launch {
            while (true) {
                delay(PreviewIntervalMillis)
                updates.withLock { trial.preview()?.let(events.preview) }
            }
        }
        try {
            execute { files ->
                trial.edited(files)
                updates.withLock { trial.preview(refresh = false)?.let(events.preview) }
            }
        } finally {
            // The scope joins the watcher before final capture, recovery or the next repeat.
            watcher.cancel()
        }
    }

    private fun evaluate(
        snapshot: ExecutionSnapshot,
        pending: ExecutionResult,
        assessor: Reply,
        progress: AssessmentProgress,
    ): ExecutionResult {
        val count = snapshot.rubric.criteria.size
        val assessment = progress.include(
            assessor.text, assessor.assessmentActions, projectCheck = !pending.artifacts?.changedFiles.isNullOrEmpty(),
        )
        val failed = pending.compilationFailure(assessment)
        val levels = if (failed == null) progress.levels else List(count) { null }
        val usable = if (progress.problem == null) levels else List(count) { null }
        val scored = RubricScoring.evaluate(snapshot.rubric, usable)
        val checks = buildList {
            if (failed != null) add(failed)
            addAll(progress.checks)
            progress.problem?.let { add(it) }
        }.distinct()
        return pending.copy(
            scores = if (failed == null) scored.scores else List(count) { 0.0 },
            levels = levels,
            weightedScore = if (failed == null) scored.weightedScore else 0.0,
            gate = pending.admission(scored.gate, failed, progress.problem),
            unmatchedScores = if (failed == null && progress.problem != null) assessment.unmatchedScores else listOf(),
            evidence = if (failed == null) progress.evidence else List(count) { failed },
            reportMarkdown = pending.buildReport(failed, progress.report),
            charges = pending.charges + assessor.charge,
            regressions = progress.regressions,
            activity = events.activity(),
            checks = checks,
            log = events.log(),
            verification = when {
                failed != null -> Verification.CompileFailed
                progress.problem != null -> Verification.Unavailable
                else -> Verification.Assessed
            },
        )
    }

}

private fun ExecutionResult.admission(score: Gate, buildError: String?, assessmentError: String?): Gate = when {
    buildError != null || finalOutcomes.any { it.passed == false } -> Gate.Failed
    assessmentError != null || artifacts?.incomplete == true || finalOutcomes.any { it.passed == null } ->
        Gate.Undetermined
    else -> score
}

private fun ExecutionResult.compilationFailure(assessment: AssessmentResponse): String? {
    // Only legacy snapshots have host build checks. Tool calls describe attempts, not the final result.
    val checks = finalOutcomes
    val failure = checks.firstNotNullOfOrNull { it.buildFailure() }
    return when {
        failure != null -> failure
        checks.any { it.passed == true && it.includesBuild() } -> null
        else -> assessment.compilerError
    }
}

private suspend fun WorkspaceDataSource.Trial.captureInterrupted(
    artifacts: ExecutionResult.Artifacts?,
    stage: ExecutionResult.Failure.Stage,
): ExecutionResult.Artifacts {
    // A failed capture already tried to read the partial edits.
    val captured = if (artifacts == null && stage != ExecutionResult.Failure.Stage.Capture) {
        runCatching { capture() }.rethrowCancellation().getOrNull()
    } else artifacts
    return captured ?: ExecutionResult.Artifacts(missing = listOf("Захват артефактов прерван или недоступен."))
}

private fun ExecutionResult.withResumedEvidence(
    feedback: String,
    before: ExecutionResult.Artifacts,
    reuse: Boolean,
    independent: List<VerificationOutcome>,
    verified: VerificationInteractor.Evidence,
): ExecutionResult = copy(
    feedback = feedback,
    artifacts = if (reuse) artifacts else before,
    buildRepair = buildRepair.takeIf { reuse },
    levels = if (reuse) levels else listOf(),
    scores = if (reuse) scores else listOf(),
    evidence = if (reuse) evidence else listOf(),
    outcomes = (independent + verified.outcomes).distinctBy { it.label to it.attempt },
    pendingImages = verified.images, pendingCaptions = verified.captions, assessmentReady = true,
)

private suspend fun WorkspaceDataSource.Trial.interruptedChanges(
    pending: ExecutionResult,
    retainedPatchHash: String?,
): ExecutionResult.Artifacts {
    val current = when {
        retainedPatchHash != null -> captureRecorded()
        pending.failure?.stage == ExecutionResult.Failure.Stage.Execute -> capture()
        else -> return captureAll()
    }
    val matches = if (retainedPatchHash != null) current.sha256 == retainedPatchHash
    else pending.hasSavedChanges && current == pending.artifacts
    check(matches) {
        "Текущие изменения не совпадают с сохранённым результатом исполнителя."
    }
    return current
}

/** A restored checkout is not the executor's tree. Never run missing checks against that checkout. */
private fun ExecutionSnapshot.forAssessment(pending: ExecutionResult): ExecutionResult {
    val artifacts = checkNotNull(pending.artifacts) { "Нет сохранённых изменений для оценки." }
    if (artifacts.sha256 != null) {
        val digest = MessageDigest.getInstance("SHA-256").digest(artifacts.implementationDiff.encodeToByteArray())
        check(HexFormat.of().formatHex(digest) == artifacts.sha256) { "Сохранённые изменения повреждены." }
    }
    val recorded = pending.finalOutcomes.map { it.label }.toSet()
    val missing = verificationLabels.filterNot { it in recorded }
    if (pending.assessmentReady && missing.isEmpty()) return pending
    check(pending.interrupted && pending.hasSavedChanges) { "Нет сохранённых изменений для оценки." }
    val unknown = missing.map { label ->
        VerificationOutcome(label, null, "Проверка не завершилась до прерывания. Результат не подтверждён.",
            control = label != VerificationOutcome.Automatic)
    }
    return pending.copy(assessmentReady = true, outcomes = pending.outcomes + unknown, gate = null)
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

// Legacy repair may use a source location only after the frozen host check has independently failed.
// This hint never determines compilation status or grades.
private fun ExecutionResult.repairHint(worker: Reply): String? =
    worker.diagnostic?.takeIf { worker.compiled == false } ?: activity.asReversed()
        .firstNotNullOfOrNull { event ->
            if (event.phase == "Исполнение" && event.kind == "tool" && event.status == "failed") {
                event.detail.compilerDiagnostic()
            } else null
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

internal fun VerificationOutcome.includesBuild(): Boolean =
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
