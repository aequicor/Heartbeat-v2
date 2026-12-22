package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric

/** One execution, one frozen rubric. Never replace a level accepted in an earlier response. */
internal class AssessmentProgress(
    rubric: Rubric,
    saved: ExecutionResult? = null,
    private val comparisons: Map<Int, JsonComparison> = emptyMap(),
) {

    private val counts = rubric.criteria.map { it.levels.size }
    private val previous = saved?.takeIf {
        it.assessmentReady && it.levels.size == counts.size && it.evidence.size == counts.size &&
            it.verification != ExecutionResult.Verification.NotRequired &&
            (null in it.levels || it.verification == ExecutionResult.Verification.Unavailable)
    }
    private val accepted = MutableList(counts.size) { previous?.levels?.get(it) }
    private val reasons = MutableList(counts.size) { previous?.evidence?.get(it).orEmpty() }
    private var hasAssessmentFields = previous?.verification == ExecutionResult.Verification.Assessed
    private var followUp = previous != null
    private var needsRegressions = previous != null && null !in accepted

    val levels: List<Int?> get() = accepted.toList()
    val evidence: List<String> get() = reasons.toList()

    // Null means complete. An empty list requests only the missing regression list, without regrading.
    val followUpIds: List<Int>?
        get() = accepted.indices.filter { accepted[it] == null }.map { it + 1 }
            .takeIf { it.isNotEmpty() || needsRegressions }
    val remainingOnResume: List<Int>? get() = if (previous == null) null else followUpIds

    var problem: String? = null
        private set
    var checks: List<String> = previous?.checks.orEmpty()
        private set
    var regressions: List<String> = previous?.regressions.orEmpty()
        private set
    var report: String = previous?.reportMarkdown.orEmpty()
        private set

    fun include(text: String): AssessmentResponse {
        val response = AssessmentResponse(text, counts, through = true, comparisons = comparisons)
        if (needsRegressions) {
            problem = if (response.hasRegressions) null else "Оценщик повторно не вернул массив regressions."
            regressions = (regressions + response.regressions).distinct()
            needsRegressions = !response.hasRegressions
            return response
        }
        response.fillMissing(accepted, reasons)
        hasAssessmentFields = hasAssessmentFields || response.hasAssessmentFields
        // Keep strict validation of a full first reply. In a follow-up, fewer rows are expected.
        needsRegressions = !hasAssessmentFields && response.hasFullRowCount && null !in accepted
        problem = response.problem.takeUnless {
            response.conflicts.isEmpty() && hasAssessmentFields && (followUp || null in accepted)
        }
        followUp = true
        checks = (checks + response.checks).distinct()
        regressions = (regressions + response.regressions).distinct()
        if (response.conflicts.isEmpty() && response.reportMarkdown.isNotBlank()) {
            report = if (report.isBlank()) response.reportMarkdown
            else "$report\n\n---\n\n${response.reportMarkdown}"
        }
        return response
    }
}
