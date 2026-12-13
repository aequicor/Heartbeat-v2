package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

public data class RubricScore(
    val scores: List<Double?>,
    val weightedScore: Double?,
    val gate: Gate,
)

/**
 * Оценка и допуск — независимые функции. Оценка не компенсирует провал порога,
 * а допуск не меняет взвешенный балл.
 */
public object RubricScoring {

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
        val weightedScore = if (scores.any { it == null } || totalWeight <= 0.0) {
            null
        } else {
            100.0 * rubric.criteria.indices.sumOf { index ->
                rubric.criteria[index].weight * scores[index]!!
            } / totalWeight
        }
        val mandatory = rubric.criteria.indices.filter { rubric.criteria[it].gate != null }
        val gate = when {
            mandatory.isEmpty() -> Gate.Passed
            mandatory.any { index ->
                val level = levels[index]
                level != null && level < rubric.criteria[index].gate!!
            } -> Gate.Failed
            mandatory.any { levels[it] == null } -> Gate.Undetermined
            else -> Gate.Passed
        }
        return RubricScore(scores, weightedScore, gate)
    }
}
