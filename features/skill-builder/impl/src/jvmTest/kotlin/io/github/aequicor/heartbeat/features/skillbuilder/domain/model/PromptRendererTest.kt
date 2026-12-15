package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PromptRendererTest {

    @Test
    fun criteriaPromptCarriesLimitRemainingAndExisting() {
        val rubric = Rubric(
            listOf(
                Criterion(title = "A", generatedByAgent = true),
                Criterion(title = "B", generatedByAgent = true),
            ),
        )
        val input = experiment().copy(rubric = rubric)
        val templates = input.prompts.with(
            PromptStage.Criteria,
            "Лимит \${params.criteria_limit}, осталось \${params.remaining_criteria}.\n\${criteria.existing}",
        )
        val rendered = input.copy(templates = templates).render(
            PromptStage.Criteria,
            PromptContext(existingCriteria = listOf("A", "B")),
        )

        assertTrue("Лимит 12, осталось 10." in rendered.body)
        assertTrue("1. A" in rendered.body)
        assertTrue("массив до 10 объектов" in rendered.contract)
    }

    @Test
    fun evaluationPromptRendersLevelsWeightAndGate() {
        val rubric = Rubric(
            listOf(
                Criterion(
                    title = "Регрессии",
                    description = "Нет регрессий",
                    levels = listOf("a", "b", "c", "d"),
                    weight = 4.0,
                    gate = 4,
                ),
            ),
        )

        val rendered = experiment().render(PromptStage.Evaluation, PromptContext(rubric = rubric))

        assertTrue("1. Регрессии — Нет регрессий" in rendered.body)
        assertTrue("Вес 4, допуск не ниже 4/4" in rendered.body)
        assertTrue("4/4 · 1 — Выполнен: d" in rendered.body)
        assertTrue("level" in rendered.contract)
    }

    @Test
    fun hypothesesContractReachesAnExperimentWithItsOwnTemplate() {
        val legacy = experiment().copy(templates = PromptTemplates("Старый шаблон гипотез", "", "", ""))

        val rendered = legacy.render(PromptStage.Hypotheses)

        assertTrue("Старый шаблон гипотез" in rendered.body)
        assertTrue("Исполнитель получает только дословный текст Задачи" in rendered.contract)
        assertTrue("не сработает ни разу" in rendered.contract)
    }

    @Test
    fun executionPromptIsTheVerbatimTaskWithoutAnAppendix() {
        val rendered = experiment().render(PromptStage.Execution)

        assertEquals("Задача", rendered.text)
        assertTrue(rendered.contract.isEmpty())
    }

    @Test
    fun executionPromptIsTheVerbatimHypothesisTask() {
        val variant = Hypothesis(name = "Вариант", prompt = "Сверстай шапку")

        val rendered = experiment().render(PromptStage.Execution, PromptContext(variant = variant))

        assertEquals("Сверстай шапку", rendered.text)
    }

    private fun experiment(): Experiment = Experiment("project", prompt = "Задача", expected = "Ожидание")
}
