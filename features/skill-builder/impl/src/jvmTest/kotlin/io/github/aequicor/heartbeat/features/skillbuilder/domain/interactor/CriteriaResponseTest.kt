package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun checksAreBoundedAndNeverAcceptEscapingOrRedundantObservations() {
        val result = CriteriaResponse.plan(
            """{"checks":[
                {"title":"first","path":"card.kt","text":"Save","count":1},
                {"title":"duplicate","path":"card.kt","text":"Save","count":0,"counterexample":true},
                {"title":"unsafe","path":"../outside","text":"abc","count":1},
                {"title":"other","path":"a/Test.kt","fixture":"other","text":"cancel","count":1,"counterexample":true},
                {"title":"negative","path":"a.kt","text":"no","count":-1}
            ]}""",
        )
        assertEquals(listOf("Сценарий · first", "Контрпример · other"), result.checks.map { it.label })
    }

    @Test
    fun severalLabelsInOneViewAreOneScenarioButAnActionChangesTheState() {
        val initial = TaskCheck("Cart", "Cart.kt", "Discount", 1, fixture = "cart")
        val checks = listOf(
            initial,
            initial.copy(title = "Price", text = "Price"),
            initial.copy(title = "Coupon", text = "Coupon", counterexample = true),
            initial.copy(title = "Options", text = "Options"),
            initial.copy(title = "Redeem", click = "Redeem", text = "Applied"),
            initial.copy(title = "Empty cart", fixture = "empty", count = 0, counterexample = true),
        )
        val plan = CriteriaResponse.independent(checks)

        assertEquals(listOf("Cart", "Redeem", "Empty cart"), plan.map { it.title })
        assertTrue(CriteriaResponse.needsPlanning(checks.take(4)))
        assertFalse(CriteriaResponse.needsPlanning(plan))
    }

    @Test
    fun recordsAtMostTwoSafeGapsOutsideTheObservationBudget() {
        val plan = CriteriaResponse.plan(
            """{"criteria":[],"checks":[
                {"title":"a","path":"labels.txt","text":"first","count":1},
                {"title":"b","path":"labels.txt","text":"second","count":1},
                {"title":"c","path":"labels.txt","text":"third","count":1},
                {"title":"d","path":"labels.txt","text":"fourth","count":1},
                {"title":"e","path":"labels.txt","text":"fifth","count":1}
            ],"uncovered":["", "api_key=abcdefghijklmnop", "Offline", "offline", "Expired", "Other"]}""",
        )
        assertEquals(4, plan.checks.count { !it.uncovered })
        assertEquals(listOf("Offline", "Expired"), plan.checks.filter { it.uncovered }.map { it.title })
        assertTrue(CriteriaResponse.needsPlanning(plan.checks))
    }

    @Test
    fun retainsARealCounterexampleWhenTruncatingAndRejectsClickWithoutFixture() {
        val file = TaskCheck("First", "messages.txt", "Open", 1)
        val checks = listOf(
            file.copy(title = "Not a screen", click = "Click"),
            file,
            file.copy(title = "Second", text = "Closed"),
            file.copy(title = "Third", text = "Cancelled"),
            file.copy(title = "Fourth", text = "Pending"),
            file.copy(title = "Protected", text = "Archived", counterexample = true),
        )
        val plan = CriteriaResponse.independent(checks)
        assertEquals(listOf("First", "Second", "Third", "Protected"), plan.map { it.title })
        assertFalse(CriteriaResponse.needsPlanning(plan))
    }
}
