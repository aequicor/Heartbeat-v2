package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionDraft
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RubricInteractorTest {

    private val rubric = RubricInteractor()

    @Test
    fun manualCriteriaCanExceedGenerationLimitWithoutChangingAgentCapacity() {
        val input = rubric.applyGenerated(experiment(limit = 1), listOf(generated("A")), append = false).getOrThrow()
        val first = rubric.add(input, draft(title = "B")).getOrThrow()
        val second = rubric.add(first, draft(title = "C")).getOrThrow()

        assertEquals(listOf("A", "B", "C"), second.rubric.criteria.map { it.title })
        assertEquals(listOf(true, false, false), second.rubric.criteria.map { it.generatedByAgent })
        assertEquals(input.rubric.version + 2, second.rubric.version)
        assertEquals(1, rubric.capacity(second, append = false))
        assertTrue(ExperimentInteractor().validate(second).isSuccess)
        assertTrue(rubric.add(second, draft(title = " b ")).isFailure)
        assertTrue(rubric.applyGenerated(second, listOf(generated("D"), generated("E")), append = false).isFailure)
    }

    @Test
    fun addCreatesThreeLevelCriterion() {
        val next = rubric.add(experiment(), draft()).getOrThrow()

        assertEquals(1, next.rubric.criteria.size)
        assertEquals(2, next.rubric.version)
        val criterion = next.rubric.criteria.single()
        assertEquals("Критерий", criterion.title)
        assertEquals(3, criterion.levels.size)
        assertEquals(1.0, criterion.weight)
        assertNull(criterion.gate)
        assertFalse(criterion.generatedByAgent)
    }

    @Test
    fun addRejectsDuplicateTitleIgnoringCase() {
        val input = rubric.add(experiment(), draft(title = "Задача")).getOrThrow()

        val result = rubric.add(input, draft(title = "ЗАДАЧА"))

        assertEquals("Такой критерий уже есть.", result.exceptionOrNull()?.message)
    }

    @Test
    fun addRejectsBlankTitle() {
        val result = rubric.add(experiment(), draft(title = "   "))

        assertEquals("Введите название критерия.", result.exceptionOrNull()?.message)
    }

    @Test
    fun weightMustUseQuarterStep() {
        listOf(0.0, 0.3, 4.25).forEach { weight ->
            val failed = rubric.add(experiment(), draft(weight = weight))
            assertEquals(
                "Вес должен быть от 0,25 до 4 с шагом 0,25.",
                failed.exceptionOrNull()?.message,
                "weight=$weight",
            )
        }
        listOf(0.25, 1.25, 4.0).forEach { weight ->
            assertTrue(rubric.add(experiment(), draft(weight = weight)).isSuccess, "weight=$weight")
        }
    }

    @Test
    fun gateStartsAtSecondLevel() {
        assertEquals(
            "Выберите уровень допуска.",
            rubric.add(experiment(), draft(gate = 1)).exceptionOrNull()?.message,
        )
        assertEquals(
            "Выберите уровень допуска.",
            rubric.add(experiment(), draft(gate = 4)).exceptionOrNull()?.message,
        )
        listOf(2, 3).forEach { gate ->
            assertEquals(gate, rubric.add(experiment(), draft(gate = gate)).getOrThrow().rubric.criteria.single().gate)
        }
    }

    @Test
    fun updateKeepsIdentityAndSource() {
        val next = rubric.add(experiment(), draft()).getOrThrow()
        val original = next.rubric.criteria.single()

        val updated = rubric.update(next, original.id, draft(title = "Новое имя")).getOrThrow()

        val criterion = updated.rubric.criteria.single()
        assertEquals(original.id, criterion.id)
        assertFalse(criterion.generatedByAgent)
        assertEquals("Новое имя", criterion.title)
        assertEquals(3, updated.rubric.version)
    }

    @Test
    fun updateRejectsAnotherTitle() {
        val first = rubric.add(experiment(), draft(title = "Первый")).getOrThrow()
        val second = rubric.add(first, draft(title = "Второй")).getOrThrow()
        val id = second.rubric.criteria.first().id

        val result = rubric.update(second, id, draft(title = "Второй"))

        assertEquals("Такой критерий уже есть.", result.exceptionOrNull()?.message)
    }

    @Test
    fun removeBumpsVersionAndFreesGeneratedSlot() {
        val input = experiment(limit = 2).copy(
            rubric = Rubric(listOf(generated("A").copy(generatedByAgent = true)), version = 1),
        )
        assertEquals(1, input.remainingCriteria)

        val next = rubric.remove(input, input.rubric.criteria.single().id).getOrThrow()

        assertEquals(2, next.remainingCriteria)
        assertEquals(2, next.rubric.version)
        assertTrue(next.rubric.criteria.isEmpty())
    }

    @Test
    fun setWeightChangesVersionOnlyWhenValueChanges() {
        val input = rubric.add(experiment(), draft()).getOrThrow()
        val id = input.rubric.criteria.single().id

        val changed = rubric.setWeight(input, id, 1.25).getOrThrow()
        val same = rubric.setWeight(changed, id, 1.25).getOrThrow()

        assertEquals(1.25, changed.rubric.criteria.single().weight)
        assertEquals(3, changed.rubric.version)
        assertEquals(3, same.rubric.version)
    }

    @Test
    fun levelCountKeepsEdgesAndRemapsTopGate() {
        val criterion = Criterion(
            title = "Критерий",
            levels = listOf("a", "b", "c", "d", "e"),
            gate = 5,
        )

        val resized = criterion.withLevelCount(3)

        assertEquals(listOf("a", "", "e"), resized.levels)
        assertEquals(3, resized.gate)
    }

    @Test
    fun levelCountClampsIntermediateGate() {
        val criterion = Criterion(title = "Критерий", levels = listOf("a", "b", "c", "d", "e"), gate = 4)

        assertEquals(3, criterion.withLevelCount(3).gate)
        assertEquals(2, criterion.copy(gate = 2).withLevelCount(4).gate)
    }

    @Test
    fun replaceRejectsMoreThanLimit() {
        val result = rubric.applyGenerated(
            experiment(limit = 1),
            listOf(generated("A"), generated("B")),
            append = false,
        )

        assertEquals(
            "Агент вернул больше критериев, чем позволяет лимит.",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun replaceDropsManualCriteria() {
        val input = rubric.add(experiment(limit = 2), draft(title = "Ручной")).getOrThrow()

        val next = rubric.applyGenerated(input, listOf(generated("A"), generated("B")), append = false)
            .getOrThrow()

        assertEquals(listOf("A", "B"), next.rubric.criteria.map { it.title })
        assertTrue(next.rubric.criteria.all { it.generatedByAgent })
        assertEquals(3, next.rubric.version)
    }

    @Test
    fun appendDropsExistingTitlesAndRespectsRemaining() {
        val input = experiment(limit = 2).copy(
            rubric = Rubric(listOf(generated("A").copy(generatedByAgent = true))),
        )

        val next = rubric.applyGenerated(input, listOf(generated("a"), generated("B")), append = true)
            .getOrThrow()

        assertEquals(listOf("A", "B"), next.rubric.criteria.map { it.title })
        assertEquals(2, next.rubric.criteria.size)
    }

    @Test
    fun appendFailsWhenNothingNew() {
        val input = experiment(limit = 2).copy(
            rubric = Rubric(listOf(generated("A").copy(generatedByAgent = true))),
        )

        val result = rubric.applyGenerated(input, listOf(generated("A")), append = true)

        assertEquals("Агент не предложил новых критериев.", result.exceptionOrNull()?.message)
    }

    @Test
    fun appendFailsWhenRemainingIsZero() {
        val input = experiment(limit = 1).copy(
            rubric = Rubric(listOf(generated("A").copy(generatedByAgent = true))),
        )

        val result = rubric.applyGenerated(input, listOf(generated("B")), append = true)

        assertEquals(
            "Агент вернул больше критериев, чем позволяет лимит.",
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun generatedCriteriaRequireLevelDescriptions() {
        val result = rubric.applyGenerated(
            experiment(),
            listOf(generated(levels = listOf("a", "", "c"))),
            append = false,
        )

        assertEquals("Агент вернул пустое описание уровня.", result.exceptionOrNull()?.message)
    }

    @Test
    fun generatedCriteriaRejectDuplicateTitles() {
        val result = rubric.applyGenerated(
            experiment(),
            listOf(generated("A"), generated("a")),
            append = false,
        )

        assertEquals("Агент вернул повторяющиеся критерии.", result.exceptionOrNull()?.message)
    }

    @Test
    fun capacityUsesLimitForReplaceAndRemainingForAppend() {
        val input = experiment(limit = 3).copy(
            rubric = Rubric(listOf(generated("A").copy(generatedByAgent = true))),
        )

        assertEquals(3, rubric.capacity(input, append = false))
        assertEquals(2, rubric.capacity(input, append = true))
    }

    @Test
    fun validationRejectsInvalidRubric() {
        val result = ExperimentInteractor().validate(
            experiment().copy(rubric = Rubric(listOf(generated("A").copy(weight = 0.3)))),
        )

        assertTrue(result.isFailure)
    }

    private fun experiment(limit: Int = 12): Experiment =
        Experiment("project", prompt = "task", criteriaLimit = limit)

    private fun draft(
        title: String = "Критерий",
        levels: List<String> = listOf("a", "b", "c"),
        weight: Double = 1.0,
        gate: Int? = null,
    ): CriterionDraft = CriterionDraft(title, levels = levels, weight = weight, gate = gate)

    private fun generated(
        title: String = "Критерий",
        levels: List<String> = listOf("a", "b", "c"),
        weight: Double = 1.0,
        gate: Int? = null,
    ): Criterion = Criterion(title = title, levels = levels, weight = weight, gate = gate)
}
