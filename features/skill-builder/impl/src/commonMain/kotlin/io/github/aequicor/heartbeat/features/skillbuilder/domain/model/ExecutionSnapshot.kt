package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid

private const val FullQuality = 100.0

public data class ExecutionSnapshot(
    val inputs: Experiment,
    val fingerprint: String,
    val id: String = Uuid.random().toString(),
    val results: List<ExecutionResult> = listOf(),
    val applied: List<String> = listOf(),
    val rubric: Rubric = Rubric(),
    val appliedResults: List<String> = listOf(),
    /** Stable IDs only. Null means automatic discovery did not run, including historic series. */
    val availableChecks: List<String>? = null,
    val usesOriginalPrompt: Boolean = false,
    val independentTask: Experiment? = null,
    /** Frozen at launch. Historical runs never gain an extra model call on resume. */
    val repairCompilation: Boolean = false,
    /** Older snapshots either used the source verbatim or a legacy execution template. */
    val usesVariantPrompt: Boolean = false,
) {

    internal val usesDirectPrompt: Boolean get() = usesOriginalPrompt || usesVariantPrompt

    /** Only the editable cards may diverge. Queue order, selection and all other settings stay pinned. */
    internal fun canResumeWith(current: Experiment?): Boolean {
        if (current == null) return false
        if (inputs.sameInputs(current)) return true
        if (current.resumeSnapshotId != id || current.revision <= inputs.revision) return false
        if (current.hypotheses.map { it.id } != inputs.hypotheses.map { it.id }) return false
        if (current.selected.map { it.id } != inputs.selected.map { it.id }) return false
        return inputs.sameInputs(current.copy(revision = inputs.revision, hypotheses = inputs.hypotheses))
    }

    /** Совместимый вид для отчётов, которые ещё показывают только названия критериев. */
    val criteria: List<String> get() = rubric.criteria.map { it.title }

    val rubricVersion: Int get() = rubric.version

    val completed: Int get() = results.count { it.restored }

    public val planned: Int
        get() = inputs.executionVariants.sumOf { plannedRepeats(it?.id ?: "baseline") }

    public fun plannedRepeats(environment: String): Int {
        val limit = inputs.selected.singleOrNull { it.id == environment }?.throughRepeatLimit
            ?: return inputs.repeats
        val rows = results.filter { it.environment == environment }
        val rounds = rows.count { it.restored } / inputs.repeats
        val finished = rounds >= limit + 1 || isStable(environment)
        return (if (finished) rounds else rounds + 1) * inputs.repeats
    }

    public fun variantFor(result: ExecutionResult): Hypothesis? {
        val original = inputs.selected.singleOrNull { it.id == result.environment } ?: return null
        return if (original.throughRepeatLimit == null) original else result.variant?.takeIf {
            it.id == original.id && it.selected && it.throughRepeatLimit == original.throughRepeatLimit
        }
    }

    /** A perfect single run still needs an independent confirmation of the same configuration. */
    public fun isStable(environment: String): Boolean {
        val series = results.filter { it.environment == environment }
        val required = maxOf(2, inputs.repeats)
        if (series.size < required || series.size % inputs.repeats != 0) return false
        val latest = variantFor(series.last())
        return latest?.throughRepeatLimit != null && series.takeLast(required).all {
            it.variant == latest && isCompleteMatch(it)
        }
    }

    internal fun isCompleteMatch(result: ExecutionResult): Boolean =
        rubric.criteria.isNotEmpty() && result.restored && result.failure == null &&
            result.verification == ExecutionResult.Verification.Assessed && result.gate == Gate.Passed &&
            result.scores.size == rubric.criteria.size && result.scores.all { it == 1.0 } &&
            result.evidence.size == rubric.criteria.size && result.evidence.none(String::isBlank) &&
            verifiedChecks(result) && result.regressions.isEmpty() && result.quality == FullQuality

    public fun executionPrompt(result: ExecutionResult): PromptMessage {
        if (usesDirectPrompt) return taskMessage(variantFor(result), preview = true)
        val context = PromptContext(variant = variantFor(result), criteria = criteria, repeatNumber = result.number)
        val source = inputs.templates?.execution ?: "\${run.prompt}"
        val legacy = inputs.copy(templates = inputs.prompts.with(PromptStage.Execution, source))
        return legacy.renderPrompt(PromptStage.Execution, context, preview = false)
    }

    public val verificationLabels: List<String>
        get() = buildList {
            val legacyChecks = availableChecks != null || inputs.taskChecks.isNotEmpty() ||
                !usesDirectPrompt && inputs.verificationPlan.labels.isNotEmpty()
            if (legacyChecks) {
                if (availableChecks != null) add(VerificationOutcome.Automatic)
                addAll(inputs.taskChecks.map { it.label })
                if (!usesDirectPrompt) addAll(inputs.verificationPlan.labels)
            }
            if (independentTask != null) add(VerificationOutcome.Transfer)
        }

    public val versions: List<ExecutionVersion> by lazy { comparisonVersions() }

    /** Pareto-efficient completed versions in deterministic parent preference order. */
    public fun candidateVersions(environment: String): List<Int> = CandidateArchive(this, environment).versions

    public fun versionOf(result: ExecutionResult): ExecutionVersion? = versions.firstOrNull { column ->
        column.environment == result.environment && column.results.any { it.id == result.id }
    }

    public fun previousVersion(column: ExecutionVersion): ExecutionVersion? {
        val number = column.number ?: return null
        return versions.lastOrNull { it.environment == column.environment && (it.number ?: 0) < number }
    }

    public fun mean(environment: String): Double? = versions.lastOrNull { it.environment == environment }?.let(::mean)

    public fun mean(column: ExecutionVersion): Double? {
        val completed = column.results.filter { it.restored }
        val count = rubric.criteria.size
        if (completed.isEmpty() || completed.any { it.scores.size != count || it.quality == null }) return null
        return completed.mapNotNull { it.quality }.average()
    }

    public fun reviewedVariant(result: ExecutionResult): Hypothesis? {
        val count = rubric.criteria.size
        val eligible = result.verification != ExecutionResult.Verification.CompileFailed &&
            result.verification != ExecutionResult.Verification.Unavailable
        // Legacy results have no gate; new results must pass their mandatory thresholds.
        val verified = result.restored && result.quality != null && result.scores.size == count &&
            (result.gate == null || result.gate == Gate.Passed)
        val complete = result.evidence.size == count &&
            result.evidence.take(count).none(String::isBlank)
        val usable = eligible && verified && complete && verifiedChecks(result)
        if (!usable || result !in results) return null
        return applicableVariant(result)
    }

    /** Apply is never blocked by assessment warnings: only saved configuration and a restored result are required. */
    public fun applicableVariant(result: ExecutionResult): Hypothesis? {
        if (!result.restored || result !in results) return null
        val before = result.artifacts?.configurationBefore ?: return null
        return variantFor(result)?.takeIf { candidate ->
            candidate.id !in applied && candidate.files.isNotEmpty() && candidate.files.keys.all { it in before }
        }
    }
}

internal fun ExecutionSnapshot.taskMessage(variant: Hypothesis?, preview: Boolean): PromptMessage =
    inputs.taskMessage(variant.takeIf { usesVariantPrompt }, preview)

private fun ExecutionSnapshot.verifiedChecks(result: ExecutionResult): Boolean {
    if (result.artifacts?.omittedFiles == true || result.artifacts?.compactOmitted == true) return false
    val required = verificationLabels
    val checks = result.finalOutcomes
    return checks.all { it.passed == true } && checks.map { it.label }.containsAll(required)
}

/** Restore the editable selection without altering which variants were actually evaluated. */
internal fun Experiment.forEditing(): Experiment = if (restoreSelection.isEmpty()) this else copy(
    hypotheses = hypotheses.map { if (it.id in restoreSelection) it.copy(selected = true) else it },
    restoreSelection = setOf(),
)

/** Published trials must contain every planned repeat in order, including all through-hypothesis rounds. */
internal fun ExecutionSnapshot.completeTrial(): Boolean {
    val finished = results.all { it.restored && it.failure == null && !it.assessmentReady }
    if (inputs.repeats < 1 || results.isEmpty() || !finished) return false
    var index = 0
    val ordered = inputs.executionVariants.all { variant ->
        val environment = variant?.id ?: "baseline"
        val end = index + plannedRepeats(environment)
        val matches = end <= results.size && validTrialRows(variant, environment, results.subList(index, end))
        index = end
        matches
    }
    return ordered && index == results.size && results.all { it.completeAssessment(rubric) }
}

private fun ExecutionSnapshot.validTrialRows(
    original: Hypothesis?,
    environment: String,
    rows: List<ExecutionResult>,
): Boolean {
    val consecutive = rows.indices.all { rows[it].environment == environment && rows[it].number == it + 1 }
    if (original?.throughRepeatLimit == null) return consecutive
    return consecutive && rows.indices.all { index ->
        val previous = rows.getOrNull(index - 1)?.variant ?: original
        val actual = variantFor(rows[index])
        val boundary = index > 0 && index % inputs.repeats == 0
        val refined = boundary && actual?.version == previous.version + 1
        actual == previous || refined
    }
}

/** A failed threshold is still a result when all criteria have evidence. */
private fun ExecutionResult.completeAssessment(rubric: Rubric): Boolean {
    val count = rubric.criteria.size
    if (count == 0) return true
    val documented = evidence.size == count && evidence.none(String::isBlank)
    val matched = scores.size == count && !hasUnmatchedFeedback
    return documented && matched && when (verification) {
        // A compiler failure supplies a zero and a diagnostic for each criterion without inventing levels.
        ExecutionResult.Verification.CompileFailed -> gate == Gate.Failed && scores.all { it == 0.0 }
        ExecutionResult.Verification.Assessed -> graded(rubric)
        else -> false
    }
}

private fun ExecutionResult.graded(rubric: Rubric): Boolean {
    val decided = gate == Gate.Passed || gate == Gate.Failed
    return decided && levels.size == rubric.criteria.size && rubric.criteria.indices.all { index ->
        val level = levels[index] ?: 0
        val score = scores[index] ?: Double.NaN
        level in 1..rubric.criteria[index].levels.size && score in 0.0..1.0
    }
}

/** Project the plan after a successful restore without marking the actual result as verified. */
internal fun ExecutionSnapshot.hasMoreAfter(result: ExecutionResult): Boolean {
    val next = copy(results = results + result.copy(restored = true))
    return next.completed < next.planned
}
