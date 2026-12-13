package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.uuid.Uuid

public data class ExecutionSnapshot(
    val inputs: Experiment,
    val fingerprint: String,
    val id: String = Uuid.random().toString(),
    val results: List<ExecutionResult> = listOf(),
    val applied: List<String> = listOf(),
    val rubric: Rubric = Rubric(),
) {

    /** Совместимый вид для отчётов, которые ещё показывают только названия критериев. */
    val criteria: List<String> get() = rubric.criteria.map { it.title }

    val rubricVersion: Int get() = rubric.version

    val completed: Int get() = results.count { it.restored }

    public fun mean(environment: String): Double? {
        val completed = results.filter { it.environment == environment && it.restored }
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
        val usable = eligible && verified && complete
        if (!usable || result !in results) return null
        val before = result.artifacts?.configurationBefore.orEmpty()
        return inputs.selected.singleOrNull { candidate ->
            candidate.id == result.environment && candidate.id !in applied && candidate.files.keys.all { it in before }
        }
    }
}
