package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertTrue

class PromptTemplatesTest {

    @Test
    fun hypothesesPromptForbidsExecutingTheTask() {
        val prompt = PromptTemplates.defaults(Experiment("project", prompt = "Build a sandbox")).hypotheses

        assertTrue("НЕ выполняй задачу" in prompt)
        assertTrue("только контекст" in prompt)
        assertTrue("не вызывай инструменты" in prompt)
    }
}
