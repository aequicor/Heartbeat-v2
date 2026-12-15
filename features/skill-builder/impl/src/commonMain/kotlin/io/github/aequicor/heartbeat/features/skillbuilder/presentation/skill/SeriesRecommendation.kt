package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.SeriesRecommendation

/** No automatic choice during a run, while a version is still being refined or for baseline-only runs. */
internal fun ExecutionSnapshot.recommendation(): SeriesRecommendation? {
    val finished = completed == planned && results.all { it.restored }
    if (inputs.selected.isEmpty() || !finished) return null
    val candidates = versions.filter { it.hypothesis != null }
    val baseline = versions.singleOrNull { it.hypothesis == null }?.let { rank(it) }
    val ranked = candidates.mapNotNull { rank(it) }
    val leader = ranked.maxWithOrNull(
        compareBy<RankedVersion> { it.confidence(baseline) }
            .thenBy { it.admission }
            .thenBy { it.controls }
            .thenBy { it.score }
            .thenBy { it.worst }
            .thenByDescending { it.regressions }
            .thenByDescending { it.column.number ?: 0 },
    )
    return if (leader == null) {
        SeriesRecommendation(null, SeriesRecommendation.Verdict.Insufficient, excluded = candidates.size)
    } else {
        describe(leader, baseline, candidates.size - ranked.size)
    }
}

private fun ExecutionSnapshot.describe(
    leader: RankedVersion,
    baseline: RankedVersion?,
    excluded: Int,
): SeriesRecommendation {
    val delta = baseline?.let { leader.score - it.score }
    return SeriesRecommendation(
        leader.column, advice(leader, delta, baseline), leader.score, delta,
        gains = leader.changes(baseline, rubric.criteria, improving = true),
        concerns = leader.concerns(rubric.criteria, baseline),
        declines = leader.changes(baseline, rubric.criteria, improving = false),
        regressions = leader.regressions,
        passed = leader.passed,
        excluded = excluded,
    )
}

private const val ConfirmationRuns = 2
private const val TopInsights = 2

private enum class Confidence { Unconfirmed, Failed, Regressions, Passed }

private data class RankedVersion(
    val column: ExecutionVersion,
    val score: Double,
    val worst: Double,
    val points: List<Double>,
    val passed: Int,
    val controls: Double,
    val regressions: Int,
    val unconfirmed: Boolean,
    val checkIssues: List<String>,
    val failedCriteria: List<Int>,
) {

    val admission: Double get() = passed.toDouble() / column.planned

    /** Gate evidence precedes quality. A version that failed admission can still lead the diagnostic report. */
    fun confidence(baseline: RankedVersion?): Confidence = when {
        unconfirmed -> Confidence.Unconfirmed
        passed < column.planned -> Confidence.Failed
        regressions > 0 || declines(baseline).isNotEmpty() -> Confidence.Regressions
        else -> Confidence.Passed
    }

    fun declines(baseline: RankedVersion?): List<Int> {
        if (baseline == null) return listOf()
        return points.indices.filter { points[it] < baseline.points[it] }
    }

    fun changes(baseline: RankedVersion?, criteria: List<Criterion>, improving: Boolean): List<String> {
        if (baseline == null) return listOf()
        val direction = if (improving) 1 else -1
        val change = points.indices.map { (points[it] - baseline.points[it]) * direction }
        return change.indices.filter { change[it] > 0.0 }
            .sortedByDescending { change[it] * criteria[it].weight }
            .take(TopInsights).map { criteria[it].title }
    }

    fun concerns(criteria: List<Criterion>, baseline: RankedVersion?): List<String> {
        val remaining = points.indices.filter { points[it] < 1.0 }
            .sortedByDescending { (1.0 - points[it]) * criteria[it].weight }
        val declining = declines(baseline).toSet()
        val priorities = (failedCriteria + remaining).filterNot { it in declining }
        return (checkIssues + priorities.map { criteria[it].title }).distinct().take(TopInsights)
    }
}

private fun ExecutionSnapshot.rank(column: ExecutionVersion): RankedVersion? {
    val rows = column.results
    val complete = column.planned > 0 && rows.size == column.planned && criteria.isNotEmpty()
    if (!complete || !rows.all { it.scored(criteria.size) }) return null
    val checks = rows.map { it.finalOutcomes }
    val confirmed = rows.map { it.confirmed(criteria.size, verificationLabels) }
    val labels = inputs.taskChecks.map { it.label }.toSet()
    val controls = checks.flatten().filter { it.label in labels || it.control }
    val controlRate = controls.count { it.passed == true }.toDouble() / controls.size.coerceAtLeast(1)
    val issues = rows.flatMap { it.issues(verificationLabels) }
    val trouble = criteria.indices.filter { index -> rows.any { !it.passes(index, rubric.criteria[index]) } }
    val accepted = rows.indices.count { confirmed[it] && admitted(rows[it]) }
    val qualities = rows.map { checkNotNull(it.quality) }
    return RankedVersion(
        column, qualities.average(), qualities.min(),
        criteria.indices.map { index -> rows.map { checkNotNull(it.scores[index]) }.average() },
        accepted, controlRate, rows.sumOf { it.regressions.size },
        !confirmed.all { it }, issues, trouble,
    )
}

private fun ExecutionResult.issues(required: List<String>): List<String> {
    val labels = finalOutcomes.map { it.label }.toSet()
    val missing = required.filterNot { it in labels }
    return missing + finalOutcomes.filter { it.passed != true }.map { it.label }
}

private fun ExecutionSnapshot.admitted(row: ExecutionResult): Boolean =
    row.gate == Gate.Passed && row.finalOutcomes.all { it.passed == true } &&
        criteria.indices.all { row.passes(it, rubric.criteria[it]) }

private fun ExecutionResult.scored(count: Int): Boolean {
    val total = quality ?: return false
    val measured = scores.size == count && scores.all { it != null && it in 0.0..1.0 }
    val finished = restored && !interrupted && !hasUnmatchedFeedback
    val valid = verification != ExecutionResult.Verification.CompileFailed &&
        verification != ExecutionResult.Verification.Unavailable && total in 0.0..100.0
    return measured && finished && valid
}

private fun ExecutionResult.confirmed(count: Int, required: List<String>): Boolean {
    val checks = finalOutcomes
    if (checks.any { it.passed == null } || !checks.map { it.label }.containsAll(required)) return false
    val decided = gate != null && gate != Gate.Undetermined
    val supported = evidence.size == count && evidence.none(String::isBlank)
    val captured = artifacts?.omittedFiles != true && artifacts?.compactOmitted != true
    return decided && supported && captured
}

private fun ExecutionResult.passes(index: Int, criterion: Criterion): Boolean {
    val gate = criterion.gate ?: return true
    return levels.getOrNull(index)?.let { it in gate..criterion.levels.size } == true
}

private fun ExecutionSnapshot.advice(
    ranked: RankedVersion,
    gain: Double?,
    baseline: RankedVersion?,
): SeriesRecommendation.Verdict = when {
    ranked.column.results.any { it.id in appliedResults } -> SeriesRecommendation.Verdict.AlreadyApplied
    ranked.unconfirmed -> SeriesRecommendation.Verdict.Unconfirmed
    ranked.passed != ranked.column.planned -> SeriesRecommendation.Verdict.Failed
    ranked.regressions > 0 -> SeriesRecommendation.Verdict.Regressions
    gain == null || baseline?.unconfirmed != false -> SeriesRecommendation.Verdict.CheckBaseline
    gain <= 0.0 -> SeriesRecommendation.Verdict.KeepBaseline
    ranked.declines(baseline).isNotEmpty() -> SeriesRecommendation.Verdict.Decline
    ranked.column.planned < ConfirmationRuns -> SeriesRecommendation.Verdict.Repeat
    !hasTransferEvidence() -> SeriesRecommendation.Verdict.CheckTransfer
    ranked.column.hypothesis?.files.isNullOrEmpty() -> SeriesRecommendation.Verdict.Unconfirmed
    ranked.column.results.any { reviewedVariant(it) == null } -> SeriesRecommendation.Verdict.Unconfirmed
    else -> SeriesRecommendation.Verdict.Review
}

private fun ExecutionSnapshot.hasTransferEvidence(): Boolean =
    independentTask != null ||
        inputs.taskChecks.any { it.counterexample } && inputs.taskChecks.any { !it.counterexample }
