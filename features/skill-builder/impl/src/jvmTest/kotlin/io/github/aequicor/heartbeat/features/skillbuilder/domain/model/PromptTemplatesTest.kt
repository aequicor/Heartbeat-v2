package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertTrue

class PromptTemplatesTest {

    @Test
    fun hypothesesPromptForbidsExecutingTheTask() {
        val prompt = Experiment("project", prompt = "Build a sandbox").render(PromptStage.Hypotheses).text

        assertTrue("НЕ выполняй задачу" in prompt)
        assertTrue("не вызывай инструменты" in prompt)
        assertTrue("# Задача" in prompt)
        assertTrue("# Ожидаемый результат" in prompt)
        assertTrue("превращать выполнение Задачи в Ожидаемый результат" in prompt)
        assertTrue("КРИТИЧЕСКИ ВАЖНО" in prompt)
        assertTrue("Первый символ ответа" in prompt)
    }

    @Test
    fun hypothesesPromptCarriesTheExpectedResultIntoTheHarness() {
        val prompt = Experiment(
            "project",
            prompt = "Build a sandbox",
            expected = "Match https://example.dev/menu",
        ).render(PromptStage.Hypotheses).body

        assertTrue("Исполнитель получает только дословный текст Задачи" in prompt)
        assertTrue("впиши конкретные требования Ожидаемого результата и ссылку на референс" in prompt)
        assertTrue("не сработает ни разу" in prompt)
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
