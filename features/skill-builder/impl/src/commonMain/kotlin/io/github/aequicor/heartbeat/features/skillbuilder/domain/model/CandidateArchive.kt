package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

/**
 * Rebuilt from immutable execution rows. Only comparable, fully evaluated rounds can displace a parent.
 * Keep trade-offs between criteria rather than overwriting a strong earlier version with the last one.
 */
internal class CandidateArchive(snapshot: ExecutionSnapshot, environment: String) {

    private data class Candidate(
        val hypothesis: Hypothesis,
        val means: List<Double>,
        val controls: List<Double>,
        val admission: Double,
        val regressions: Double,
        val quality: Double,
    ) {

        val objectives = means + controls + admission + (-regressions)

        fun dominates(other: Candidate): Boolean =
            objectives.indices.all { objectives[it] >= other.objectives[it] } &&
                objectives.indices.any { objectives[it] > other.objectives[it] }
    }

    private val eligible = snapshot.versions.filter { it.environment == environment }
        .mapNotNull { snapshot.candidate(it) }

    private val frontier = eligible.filter { current -> eligible.none { it.dominates(current) } }
        .sortedWith(
            compareByDescending<Candidate> { it.admission }
                .thenByDescending { it.controls.sum() }
                .thenBy { it.regressions }
                .thenByDescending { it.quality }
                .thenBy { it.hypothesis.files.values.sumOf { text -> text.orEmpty().length } }
                .thenBy { it.hypothesis.version },
        )

    private val branches = snapshot.versions.filter { it.environment == environment }
        .mapNotNull { it.hypothesis?.parentVersion }.groupingBy { it }.eachCount()

    // Explore equally admissible trade-offs before repeatedly evolving one parent.
    val parent: Hypothesis? = frontier.takeWhile { it.admission == frontier.first().admission }
        .minByOrNull { branches[it.hypothesis.version] ?: 0 }?.hypothesis
    val versions: List<Int> get() = frontier.map { it.hypothesis.version }

    /** Report only numeric evidence to the author. Never include the hidden cases or their answers. */
    fun feedback(): String = buildString {
        if (frontier.isEmpty()) return@buildString
        appendLine("Кандидаты для доработки. В скобках — номера критериев с лучшим средним уровнем.")
        frontier.forEach { candidate ->
            val winners = candidate.means.indices.filter { index ->
                candidate.means[index] == frontier.maxOf { it.means[index] }
            }
            appendLine("Версия ${candidate.hypothesis.version} (${winners.joinToString { (it + 1).toString() }})")
        }
        append("Сохрани сильные стороны выбранной основы. Исправь одну подтверждённую причину. " +
            "Укажи проверяемый прогноз в description. Не расширяй инструкции без нового наблюдения.")
    }

    private fun ExecutionSnapshot.comparable(row: ExecutionResult): Boolean {
        val complete = row.restored && row.failure == null && row.verification == ExecutionResult.Verification.Assessed
        val assessed = row.quality != null && row.scores.size == criteria.size && row.scores.none { it == null }
        val captured = row.artifacts?.omittedFiles != true && row.artifacts?.compactOmitted != true
        val required = verificationLabels
        val checks = row.finalOutcomes.filter { it.passed != null }.map { it.label }
        val verified = row.gate != null && row.gate != Gate.Undetermined && checks.containsAll(required)
        return complete && assessed && captured && verified
    }

    private fun ExecutionSnapshot.candidate(column: ExecutionVersion): Candidate? {
        val hypothesis = column.hypothesis
        val rows = column.results
        val cases = if (usesOriginalPrompt) verificationLabels.filterNot { it == VerificationOutcome.Automatic }
            else inputs.verificationPlan.cases.map { it.first }
        val full = rows.isNotEmpty() && rows.size == column.planned && rows.all { comparable(it) }
        if (!full || column.number == null || hypothesis == null) return null
        return Candidate(
            hypothesis,
            criteria.indices.map { index -> rows.map { checkNotNull(it.scores[index]) }.average() },
            cases.map { label ->
                rows.count { row -> row.finalOutcomes.any { it.label == label && it.passed == true } }
                    .toDouble() / rows.size
            },
            rows.count { it.gate == Gate.Passed }.toDouble() / rows.size,
            rows.map { it.regressions.size }.average(),
            rows.mapNotNull { it.quality }.average(),
        )
    }
}
