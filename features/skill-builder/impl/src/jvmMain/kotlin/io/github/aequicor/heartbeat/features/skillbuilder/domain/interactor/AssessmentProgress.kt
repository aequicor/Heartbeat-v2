package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric

/** One execution, one frozen rubric. Never replace a level accepted in an earlier response. */
internal class AssessmentProgress(rubric: Rubric, saved: ExecutionResult? = null) {

    private val counts = rubric.criteria.map { it.levels.size }
    private val previous = saved?.takeIf {
        it.assessmentReady && it.levels.size == counts.size && it.evidence.size == counts.size &&
            it.levels.any { level -> level == null } && it.verification != ExecutionResult.Verification.NotRequired
    }
    private val accepted = MutableList(counts.size) { previous?.levels?.get(it) }
    private val reasons = MutableList(counts.size) { previous?.evidence?.get(it).orEmpty() }
    private var hasAssessmentFields = previous?.verification == ExecutionResult.Verification.Assessed
    private var followUp = previous != null

    val levels: List<Int?> get() = accepted.toList()
    val evidence: List<String> get() = reasons.toList()
    val missing: List<Int> get() = accepted.indices.filter { accepted[it] == null }.map { it + 1 }
    val remainingOnResume: List<Int>? get() = if (previous == null) null else missing

    var problem: String? = null
        private set
    var checks: List<String> = previous?.checks.orEmpty()
        private set
    var regressions: List<String> = previous?.regressions.orEmpty()
        private set
    var report: String = previous?.reportMarkdown.orEmpty()
        private set

    fun include(text: String): AssessmentResponse {
        val response = AssessmentResponse(text, counts, through = true)
        response.fillMissing(accepted, reasons)
        hasAssessmentFields = hasAssessmentFields || response.hasAssessmentFields
        // Keep strict validation of a full first reply. In a follow-up, fewer rows are expected.
        problem = response.problem.takeUnless { hasAssessmentFields && (followUp || accepted.any { it == null }) }
        followUp = true
        checks = (checks + response.checks + listOfNotNull(problem)).distinct()
        regressions = (regressions + response.regressions).distinct()
        if (response.reportMarkdown.isNotBlank()) {
            report = if (report.isBlank()) response.reportMarkdown
            else "$report\n\n### Дооценка критериев\n\n${response.reportMarkdown}"
        }
        return response
    }
}
