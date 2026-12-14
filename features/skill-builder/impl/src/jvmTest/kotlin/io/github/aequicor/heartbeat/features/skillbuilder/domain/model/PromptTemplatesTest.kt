package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertTrue

class PromptTemplatesTest {

    @Test
    fun hypothesesPromptForbidsExecutingTheTask() {
        val prompt = PromptTemplates.defaults(Experiment("project", prompt = "Build a sandbox")).hypotheses

        assertTrue("НЕ выполняй задачу" in prompt)
        assertTrue("не вызывай инструменты" in prompt)
        assertTrue("# Задача" in prompt)
        assertTrue("# Ожидаемый результат" in prompt)
        assertTrue("превращать выполнение Задачи в Ожидаемый результат" in prompt)
    }
}
