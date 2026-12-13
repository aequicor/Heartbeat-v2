package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class CriteriaResponseTest {

    @Test
    fun readsCriteriaWithLevelsWeightAndGate() {
        val json = """
            {"criteria":[
              {"title":"A","description":"d","levels":["a","b","c"],"weight":1.25,"gate":2},
              {"title":"B","levels":["a","b","c","d"]}
            ]}
        """.trimIndent()

        val criteria = CriteriaResponse.parse(json)

        assertEquals(2, criteria.size)
        assertEquals("A", criteria[0].title)
        assertEquals("d", criteria[0].description)
        assertEquals(1.25, criteria[0].weight)
        assertEquals(2, criteria[0].gate)
        assertEquals(1.0, criteria[1].weight)
        assertNull(criteria[1].gate)
        assertEquals(4, criteria[1].levels.size)
    }

    @Test
    fun rejectsMalformedJson() {
        assertFailsWith<IllegalStateException> {
            CriteriaResponse.parse("не json")
        }
    }
}
