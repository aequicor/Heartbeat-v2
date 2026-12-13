package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.math.abs
import kotlin.math.round
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable
public data class Criterion(
    val id: String = Uuid.random().toString(),
    val title: String,
    val description: String = "",
    // Описания уровней по возрастанию: от «не выполнен» к «выполнен».
    val levels: List<String> = List(DefaultLevels) { "" },
    val weight: Double = DefaultWeight,
    // Номер минимального уровня допуска, 2..levels.size. Null — критерий необязательный.
    val gate: Int? = null,
    val generatedByAgent: Boolean = false,
) {

    /** Первый и последний уровни сохраняют описание, промежуточные начинаются с пустого. */
    public fun withLevelCount(count: Int): Criterion {
        require(count in MinLevels..MaxLevels) { "Недопустимое число уровней: $count" }
        if (count == levels.size) return this
        return copy(levels = resizeLevels(levels, count), gate = gate?.remap(count, levels.size))
    }

    public companion object {

        public const val DefaultLevels: Int = 3
        public const val DefaultWeight: Double = 1.0
        public const val MinLevels: Int = 3
        public const val MaxLevels: Int = 6
        public const val MinWeight: Double = 0.25
        public const val MaxWeight: Double = 4.0
        public const val WeightStep: Double = 0.25

        public fun isValidWeight(value: Double): Boolean =
            value in MinWeight..MaxWeight &&
                abs(value / WeightStep - round(value / WeightStep)) < WeightEpsilon
    }
}

@Serializable
public data class Rubric(
    val criteria: List<Criterion> = listOf(),
    val version: Int = 1,
)

@Serializable
public enum class Gate { Passed, Failed, Undetermined }

/** Редактор сохраняет карточку целиком: уровни, вес и порог входят в один черновик. */
public data class CriterionDraft(
    val title: String,
    val description: String = "",
    val levels: List<String> = List(Criterion.DefaultLevels) { "" },
    val weight: Double = Criterion.DefaultWeight,
    val gate: Int? = null,
)

/**
 * Подписи и баллы уровней вычисляются по числу уровней критерия.
 * Это данные шкалы, а не отдельная сущность хранения.
 */
public data class CriterionLevels(val count: Int) {

    public fun label(level: Int): String = label(count, level)

    public fun value(level: Int): Double = value(count, level)

    public companion object {

        private val LabelsByCount: Map<Int, List<String>> = mapOf(
            3 to listOf("Не выполнен", "Частично", "Выполнен"),
            4 to listOf("Не выполнен", "Частично", "В основном", "Выполнен"),
            5 to listOf("Не выполнен", "Минимально", "Частично", "В основном", "Выполнен"),
            6 to listOf(
                "Не выполнен", "Минимально", "Частично", "В основном", "Почти полностью", "Выполнен",
            ),
        )

        public fun labels(count: Int): List<String> =
            LabelsByCount[count] ?: error("Недопустимое число уровней: $count")

        public fun label(count: Int, level: Int): String = labels(count)[level - 1]

        public fun value(count: Int, level: Int): Double {
            require(count in Criterion.MinLevels..Criterion.MaxLevels) { "Недопустимое число уровней: $count" }
            require(level in 1..count) { "Недопустимый уровень: $level" }
            return (level - 1).toDouble() / (count - 1)
        }
    }
}

/** Первый и последний уровни сохраняют описание, промежуточные начинаются с пустого. */
internal fun resizeLevels(levels: List<String>, count: Int): List<String> {
    if (levels.size == count) return levels
    val first = levels.firstOrNull().orEmpty()
    val last = levels.lastOrNull().orEmpty()
    return List(count) { index ->
        when (index) {
            0 -> first
            count - 1 -> last
            else -> ""
        }
    }
}

private fun Int.remap(count: Int, previous: Int): Int =
    if (this == previous) count else coerceIn(2, count)

private const val WeightEpsilon = 1e-9
