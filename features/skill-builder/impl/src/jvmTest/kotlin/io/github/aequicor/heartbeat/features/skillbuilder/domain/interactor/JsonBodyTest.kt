package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlin.test.Test
import kotlin.test.assertEquals

class JsonBodyTest {

    @Test
    fun jsonExamplesInsideInstructionsDoNotReplaceTheActualResponse() {
        val response = """[{"name":"A","prompt":"Check the sample ```json []```"}]"""
        assertEquals(response, response.jsonBody())
    }

    @Test
    fun extractsAnArrayFromAgentProse() {
        val text = "# Классификация\n\nВот гипотезы:\n[{\"name\":\"A\",\"prompt\":\"p\"}]"

        assertEquals("[{\"name\":\"A\",\"prompt\":\"p\"}]", text.jsonBody())
    }

    @Test
    fun extractsFencedJson() {
        val text = "```json\n[{\"name\":\"A\"}]\n```"

        assertEquals("[{\"name\":\"A\"}]", text.jsonBody())
    }

    @Test
    fun keepsTextWhenNoJsonIsPresent() {
        assertEquals("# Только текст", "# Только текст".jsonBody())
    }
}
