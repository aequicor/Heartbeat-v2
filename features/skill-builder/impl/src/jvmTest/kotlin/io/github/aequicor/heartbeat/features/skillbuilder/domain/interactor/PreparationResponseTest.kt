package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PreparationResponseTest {

    @Test
    fun readsDistinctPathsFromFencedJson() {
        val reply = """
            Готово:
            ```json
            {"paths":[" build ", "tmp", "build", ""]}
            ```
        """.trimIndent()

        assertEquals(listOf("build", "tmp"), PreparationResponse.parse(reply))
    }

    @Test
    fun rejectsMalformedPreparationReply() {
        assertFailsWith<IllegalStateException> {
            PreparationResponse.parse("not a json reply")
        }
    }
}
