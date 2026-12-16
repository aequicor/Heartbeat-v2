package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionDraft
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import kotlin.uuid.Uuid

/**
 * Единственный владелец правил рубрики: названия, уровни, вес, порог и версия.
 * Любая правка сохраняется целиком и поднимает версию, кроме неизменной карточки.
 */
@Suppress("TooManyFunctions") // One owner keeps the rubric rules and their persistence mapping together.
internal class RubricInteractor {

    fun add(input: Experiment, draft: CriterionDraft): Result<Experiment> = runCatching {
        check(input.remainingCriteria > 0) { "Достигнут лимит критериев. Увеличьте лимит или удалите критерий." }
        val normalized = draft.normalized()
        checkUnique(input.rubric.criteria, normalized.title)
        save(input, input.rubric.criteria + normalized.toCriterion())
    }

    fun update(input: Experiment, id: String, draft: CriterionDraft): Result<Experiment> = runCatching {
        val existing = find(input, id)
        val normalized = draft.normalized()
        checkUnique(input.rubric.criteria, normalized.title, except = id)
        val updated = normalized.toCriterion(existing)
        if (updated == existing) input
        else save(input, input.rubric.criteria.map { if (it.id == id) updated else it })
    }

    fun remove(input: Experiment, id: String): Result<Experiment> = runCatching {
        find(input, id)
        save(input, input.rubric.criteria.filterNot { it.id == id })
    }

    fun setWeight(input: Experiment, id: String, weight: Double): Result<Experiment> = runCatching {
        require(Criterion.isValidWeight(weight)) { WeightError }
        val existing = find(input, id)
        if (existing.weight == weight) input
        else save(input, input.rubric.criteria.map { if (it.id == id) it.copy(weight = weight) else it })
    }

    /** Замена ограничена полным лимитом, дополнение — остатком. */
    fun capacity(input: Experiment, append: Boolean): Int =
        if (append) input.remainingCriteria else input.criteriaLimit

    fun applyGenerated(
        input: Experiment,
        criteria: List<Criterion>,
        append: Boolean,
    ): Result<Experiment> = runCatching {
        require(criteria.isNotEmpty()) { "Агент вернул пустой список критериев." }
        val normalized = criteria.map { it.normalizedGenerated() }
        require(normalized.map { it.title.lowercase() }.distinct().size == normalized.size) {
            "Агент вернул повторяющиеся критерии."
        }
        val additions = if (append) {
            val known = input.rubric.criteria.map { it.title.trim().lowercase() }.toSet()
            normalized.filterNot { it.title.lowercase() in known }
        } else {
            normalized
        }
        if (append) require(additions.isNotEmpty()) { "Агент не предложил новых критериев." }
        require(additions.size <= capacity(input, append)) {
            "Агент вернул больше критериев, чем позволяет лимит."
        }
        val prepared = additions.map {
            it.copy(id = Uuid.random().toString(), generatedByAgent = true)
        }
        val next = if (append) input.rubric.criteria + prepared else prepared
        save(input, next)
    }

    private fun save(input: Experiment, criteria: List<Criterion>): Experiment = input.copy(
        rubric = input.rubric.copy(criteria = criteria, version = input.rubric.version + 1),
    )

    private fun find(input: Experiment, id: String): Criterion =
        input.rubric.criteria.firstOrNull { it.id == id } ?: error("Критерий не найден.")

    private fun checkUnique(criteria: List<Criterion>, title: String, except: String? = null) {
        check(criteria.none { it.id != except && it.title.equals(title, ignoreCase = true) }) {
            "Такой критерий уже есть."
        }
    }

    private fun CriterionDraft.normalized(): CriterionDraft {
        val title = title.trim()
        require(title.isNotEmpty()) { "Введите название критерия." }
        val levels = levels.map(String::trim)
        require(levels.size in Criterion.MinLevels..Criterion.MaxLevels) { LevelsError }
        require(Criterion.isValidWeight(weight)) { WeightError }
        require(gate == null || gate in 2..levels.size) { "Выберите уровень допуска." }
        return copy(title = title, description = description.trim(), levels = levels)
    }

    private fun Criterion.normalizedGenerated(): Criterion {
        val title = title.trim()
        require(title.isNotEmpty()) { "Агент вернул критерий без названия." }
        val levels = levels.map(String::trim)
        require(levels.size in Criterion.MinLevels..Criterion.MaxLevels) { LevelsError }
        require(levels.none(String::isBlank)) { "Агент вернул пустое описание уровня." }
        require(Criterion.isValidWeight(weight)) { WeightError }
        require(gate == null || gate in 2..levels.size) { "Агент вернул недопустимый уровень допуска." }
        return copy(title = title, description = description.trim(), levels = levels)
    }

    private fun CriterionDraft.toCriterion(previous: Criterion? = null): Criterion = Criterion(
        id = previous?.id ?: Uuid.random().toString(),
        title = title,
        description = description,
        levels = levels,
        weight = weight,
        gate = gate,
        generatedByAgent = previous?.generatedByAgent ?: false,
    )
}

private const val LevelsError = "Уровней может быть от 3 до 6."
private const val WeightError = "Вес должен быть от 0,25 до 4 с шагом 0,25."
