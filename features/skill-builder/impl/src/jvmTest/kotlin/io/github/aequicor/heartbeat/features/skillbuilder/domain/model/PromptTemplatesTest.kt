package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PromptTemplatesTest {

    @Test
    fun hypothesesPromptForbidsExecutingTheTask() {
        val prompt = Experiment("project", prompt = "Build a sandbox").render(PromptStage.Hypotheses).text

        assertTrue("НЕ выполняй задачу" in prompt)
        assertTrue("не вызывай инструменты" in prompt)
        assertTrue("# Задача" in prompt)
        assertTrue("# Ожидаемый результат" in prompt)
        assertTrue("класс задач" in prompt)
        assertTrue("КРИТИЧЕСКИ ВАЖНО" in prompt)
        assertTrue("Первый символ ответа" in prompt)
    }

    @Test
    fun hypothesesUseTheExpectedResultAsEvidenceForAGeneralRule() {
        val prompt = Experiment(
            "project",
            prompt = "Build a sandbox",
            expected = "Match https://example.dev/menu",
        ).render(PromptStage.Hypotheses).body

        assertTrue("Можно уточнить исходный промпт" in prompt)
        assertTrue("Если меняешь только файлы, оставь промпт без изменений" in prompt)
        assertTrue("Match https://example.dev/menu" in prompt)
        assertTrue("Не переноси в файлы решение примера" in prompt)
        assertTrue("случай, когда правило применять нельзя" in prompt)
        assertFalse("впиши конкретные требования" in prompt)
    }

    @Test
    fun criteriaPromptListsTheVariants() {
        val input = Experiment(
            "project",
            prompt = "Build a sandbox",
            hypotheses = listOf(
                Hypothesis(
                    name = "Reuse the shared module",
                    prompt = "Build a sandbox",
                    description = "Keep the common implementation shared.",
                    files = mapOf("AGENTS.md" to "Use shared."),
                ),
            ),
        )

        val prompt = input.render(PromptStage.Criteria).text

        assertTrue("# Гипотезы" in prompt)
        assertTrue("Reuse the shared module" in prompt)
        assertTrue("Keep the common implementation shared." in prompt)
        assertTrue("AGENTS.md" in prompt)
    }
}
