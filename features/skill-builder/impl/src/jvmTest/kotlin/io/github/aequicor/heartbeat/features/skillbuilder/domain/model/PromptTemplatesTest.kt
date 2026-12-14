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
}
