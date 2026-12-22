package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionLevels
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric

internal data class RubricScore(
    val scores: List<Double?>,
    val weightedScore: Double?,
    val gate: Gate,
)

/**
 * Оценка и допуск — независимые функции. Оценка не компенсирует провал порога,
 * а допуск не меняет взвешенный балл.
 */
internal object RubricScoring {

    public fun evaluate(rubric: Rubric, levels: List<Int?>): RubricScore {
        require(levels.size == rubric.criteria.size) {
            "Ожидалось ${rubric.criteria.size} уровней, получено ${levels.size}."
        }
        val scores = rubric.criteria.mapIndexed { index, criterion ->
            val level = levels[index] ?: return@mapIndexed null
            require(level in 1..criterion.levels.size) {
                "Уровень $level вне диапазона критерия ${criterion.title}."
            }
            CriterionLevels.value(criterion.levels.size, level)
        }
        val totalWeight = rubric.criteria.sumOf { it.weight }
        val points = weightedPoints(rubric, scores)
        val weightedScore = if (points.any { it == null } || totalWeight <= 0.0) {
            null
        } else {
            100.0 * points.sumOf { checkNotNull(it) } / totalWeight
        }
        val mandatory = rubric.criteria.indices.filter { rubric.criteria[it].gate != null }
        val gate = when {
            mandatory.isEmpty() -> Gate.Passed
            mandatory.any { index ->
                val level = levels[index]
                val threshold = rubric.criteria[index].gate ?: return@any false
                level != null && level < threshold
            } -> Gate.Failed
            mandatory.any { levels[it] == null } -> Gate.Undetermined
            else -> Gate.Passed
        }
        return RubricScore(scores, weightedScore, gate)
    }

    fun weightedPoints(rubric: Rubric, scores: List<Double?>): List<Double?> =
        rubric.criteria.mapIndexed { index, criterion -> scores.getOrNull(index)?.times(criterion.weight) }
}
