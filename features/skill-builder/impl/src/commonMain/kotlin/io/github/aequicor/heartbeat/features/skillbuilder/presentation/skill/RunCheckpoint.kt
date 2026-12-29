package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.canResumeWith
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.follows
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.isCompleteMatch

/** One cursor for the live queue and for a restored queue. Only a verified, contiguous prefix is reusable. */
internal data class RunCheckpoint(
    val variant: Hypothesis?,
    val number: Int,
    val refine: Boolean,
)

public val SkillState.canResumeRun: Boolean
    get() {
        val snapshot = run ?: return false
        if (busy != null || blocked || !snapshot.canResumeWith(current)) return false
        if (!snapshot.usesDirectPrompt || snapshot.applied.isNotEmpty()) return false
        return snapshot.nextCheckpoint() != null
    }

internal fun ExecutionSnapshot.nextCheckpoint(): RunCheckpoint? {
    val review = results.lastOrNull()?.review
    val stopped = review != null && review != ExecutionResult.Review.Skipped
    val confirmed = results.takeWhile { it.restored }
    if (stopped || results.size - confirmed.size > 1) return null
    val verified = copy(results = confirmed)
    val pending = results.getOrNull(confirmed.size)
    val variants = inputs.executionVariants
    val keys = variants.map { it?.id ?: "baseline" }
    val groups = confirmed.groupBy { it.environment }
    val index = keys.indexOfFirst { key -> groups[key].orEmpty().size != verified.plannedRepeats(key) }
    return if (index >= 0 && verified.ordered(keys.take(index + 1), groups, pending)) {
        nextInEnvironment(variants[index], groups[keys[index]].orEmpty(), pending)
    } else null
}

/** A pending refinement is work for the author. Reserve its repeats only after it yields a new version. */
internal fun ExecutionSnapshot.visibleRepeats(environment: String): Int {
    val cursor = nextCheckpoint()
    return if (cursor?.refine == true && cursor.variant?.id == environment) {
        results.count { it.environment == environment && it.restored }
    } else {
        plannedRepeats(environment)
    }
}

private fun ExecutionSnapshot.ordered(
    prefix: List<String>,
    grouped: Map<String, List<ExecutionResult>>,
    pending: ExecutionResult?,
): Boolean {
    val expected = prefix.flatMap { grouped[it].orEmpty() }
    val key = prefix.last()
    val done = grouped[key].orEmpty().size
    val contiguous = grouped.values.all { rows -> rows.indices.all { index -> rows[index].number == index + 1 } }
    val current = pending == null || pending.environment == key && pending.number == done + 1
    val valid = expected == results && contiguous
    return valid && current && done < plannedRepeats(key)
}

private fun ExecutionSnapshot.nextInEnvironment(
    initial: Hypothesis?,
    rows: List<ExecutionResult>,
    pending: ExecutionResult?,
): RunCheckpoint? {
    val next = rows.size + 1
    if (initial?.throughRepeatLimit == null) return RunCheckpoint(initial, next, refine = false)
    val previous = rows.lastOrNull()?.let(::variantFor) ?: initial
    val boundary = rows.isNotEmpty() && rows.size % inputs.repeats == 0
    val needsRefinement = boundary && !rows.takeLast(inputs.repeats).all { isCompleteMatch(it) }
    val exact = pending?.let(::variantFor)
    return when {
        rows.isNotEmpty() && variantFor(rows.last()) == null -> null
        pending?.variant == null -> RunCheckpoint(previous, next, needsRefinement)
        exact == null -> null
        needsRefinement && !exact.follows(previous) -> null
        !needsRefinement && exact != previous -> null
        else -> RunCheckpoint(exact, next, refine = false)
    }
}

/** Keep the recovery choice bound to the same slot and exact version as normal queue resumption. */
internal fun ExecutionSnapshot.pendingEvaluation(): ExecutionResult? {
    val cursor = nextCheckpoint()?.takeUnless { it.refine } ?: return null
    return savedAssessment(cursor.variant, cursor.number)
}

/** The editor can have an unsaved draft. Only a saved change to the tested harness replaces this decision. */
internal val SkillState.canResumeEditedResult: Boolean
    get() {
        val row = editingResult ?: return false
        val snapshot = run ?: return false
        val original = snapshot.variantFor(row) ?: return false
        val selected = current?.hypotheses?.singleOrNull { it.id == original.id } ?: return false
        val ready = row.restored && row.failure == null && row.artifacts != null
        return ready && !blocked && snapshot.applied.isEmpty() &&
            !selected.changesExecution(original) && snapshot.canResumeWith(current)
    }

public val SkillState.continuation: SkillState.Continuation?
    get() = when {
        busy == null && (canResumeEditedResult || canResumeGuardedEvaluation) ->
            SkillState.Continuation("Продолжить исполнение", SkillAction.ResumeEvaluation)
        step == SkillState.Step.Inputs && generationRetry != null && !blocked && busy == null &&
            preparation == null && !assistant.running ->
            SkillState.Continuation("Продолжить создание гипотез", generationRetry)
        !canResumeRun -> null
        run?.pendingEvaluation() != null -> SkillState.Continuation("Продолжить оценку", SkillAction.ResumeEvaluation)
        else -> SkillState.Continuation("Продолжить серию", SkillAction.ResumeRun)
    }

/** A resumed evaluation can move on to the queue: its failure is repeated by what the queue offers then. */
internal fun SkillState.retryAfter(retry: SkillAction): SkillAction {
    val offered = copy(busy = null).continuation?.action
    return if (retry == SkillAction.ResumeEvaluation && offered == SkillAction.ResumeRun) offered else retry
}

public val SkillState.reassessment: SkillState.Continuation?
    get() = if (step == SkillState.Step.Queue && run != null && canReassess) {
        SkillState.Continuation("Переоценить все ответы", SkillAction.Reassess(run.id))
    } else null

internal val SkillState.canReassess: Boolean
    get() {
        val snapshot = run ?: return false
        if (busy != null || blocked) return false
        if (snapshot.applied.isNotEmpty() || !snapshot.canResumeWith(current)) return false
        val rows = snapshot.results
        if (rows.any { it.review != null }) return false
        if (rows.isEmpty() || rows.none { it.restored } || rows.size != snapshot.planned) return false
        val pending = snapshot.pendingEvaluation()
        return rows.all { row ->
            row.response.isNotBlank() && row.artifacts != null &&
                (row.restored || row == pending) && (row.environment == "baseline" || snapshot.variantFor(row) != null)
        }
    }

public val SkillState.canResumeGuardedEvaluation: Boolean
    get() = run?.canResumeGuardedEvaluation(current, blocked, retainedPatchHash) == true

internal fun ExecutionSnapshot.canResumeGuardedEvaluation(
    current: Experiment?,
    blocked: Boolean,
    retainedPatchHash: String?,
): Boolean {
    val pending = results.singleOrNull { !it.restored } ?: return false
    val currentRun = blocked && canResumeWith(current) && applied.isEmpty()
    return currentRun && canEvaluateTrial(pending, retainedPatchHash)
}

private fun ExecutionSnapshot.canEvaluateTrial(pending: ExecutionResult, retainedPatchHash: String?): Boolean {
    val cursor = nextCheckpoint() ?: return false
    val exact = pending.number == cursor.number && pending.environment == (cursor.variant?.id ?: "baseline") &&
        variantFor(pending) == cursor.variant
    val resumable = when (pending.failure?.stage) {
        ExecutionResult.Failure.Stage.Capture, ExecutionResult.Failure.Stage.Evaluate ->
            pending.response.isNotBlank() || pending.hasSavedChanges
        ExecutionResult.Failure.Stage.Execute -> pending.hasSavedChanges || retainedPatchHash != null
        else -> retainedPatchHash != null || pending.assessmentReady && pending.artifacts != null
    }
    return !cursor.refine && exact && resumable
}

/** A saved patch can be evaluated even when the executor stopped before running the checks. */
internal fun ExecutionSnapshot.savedAssessment(variant: Hypothesis?, number: Int): ExecutionResult? {
    val pending = results.singleOrNull { !it.restored } ?: return null
    val sameSlot = pending.environment == (variant?.id ?: "baseline") && pending.number == number
    val exact = variant == variantFor(pending)
    val ready = pending.assessmentReady && pending.artifacts != null
    val checked = pending.finalOutcomes.map { it.label }.containsAll(verificationLabels)
    val reusable = ready && checked || pending.hasSavedChanges && pending.interrupted
    return pending.takeIf { sameSlot && exact && reusable }
}
