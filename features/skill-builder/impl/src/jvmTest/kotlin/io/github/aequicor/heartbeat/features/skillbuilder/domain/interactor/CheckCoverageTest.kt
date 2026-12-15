package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.CriteriaResponse.Plan
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CheckCoverageTest {

    private val path = "shop/src/jvmTest/kotlin/cart/CartTest.kt"
    private val index = mapOf(
        path to listOf("cart", "empty"),
        "account/src/jvmTest/kotlin/profile/ProfileTest.kt" to listOf("unrelated"),
    )
    private val coverage = CheckCoverage(index)
    private val primary = TaskCheck("Discount", path, "Applied", 1, fixture = "cart")
    private val alternate = TaskCheck("Empty", path, "Add items", 1, true, fixture = "empty")
    private val plan = Plan(listOf(Criterion(title = "Correct price")), listOf(primary))

    @Test
    fun improvesOneStateOnceWithoutReplacingRubricOrInventingMethods() = runBlocking {
        var requests = 0
        val result = coverage.review(plan) { prompt ->
            requests++
            assertTrue("empty" in prompt)
            assertFalse("unrelated" in prompt)
            """{"criteria":[{"title":"Changed"}],"checks":[
                {"title":"Other text","path":"$path","fixture":"cart","text":"Skip","count":1},
                {"title":"Invented","path":"$path","fixture":"madeUp","text":"Skip","count":1},
                {"title":"Empty","path":"$path","fixture":"empty","text":"Add items","count":1,
                 "counterexample":true}
            ]}"""
        }
        assertEquals(1, requests)
        assertEquals(plan.criteria, result.criteria)
        assertEquals(listOf(primary, alternate), result.checks)
    }

    @Test
    fun freshTaskCanDiscoverItsScreenByAnExactSharedLabel() {
        val previews = mapOf(path to """Cart(banner = "Shipping unavailable")""")
        val matching = CheckCoverage(index, previews = previews, task = "Fix Shipping unavailable")
        assertTrue("CartTest.kt" in matching.context())
        assertFalse("ProfileTest" in matching.context())
        val unrelated = CheckCoverage(index, previews = previews, task = "Filter products")
        assertTrue(unrelated.context().isEmpty())
    }

    @Test
    fun previewOnlyUsesConfirmedNeighboursAndHidesSecrets() {
        val neighbour = path.replace("CartTest", "InvoiceTest")
        val fixtures = index + (neighbour to listOf("invoice"))
        val previews = mapOf(
            path to "Cart(items = sample)",
            neighbour to "api_key=abcdefghijklmnop",
            index.keys.last() to "Profile(user)",
        )
        val request = CheckCoverage(fixtures, listOf(primary), previews).context()
        assertTrue("Cart(items = sample)" in request)
        assertFalse("abcdefghijklmnop" in request)
        assertFalse("Profile(user)" in request)
    }

    @Test
    fun onlySuggestsTestFilesAlongsideAnExistingFixtureAndDropsUnknownPaths() = runBlocking {
        val adjacent = path.replace("CartTest", "DeliveryTest")
        val same = primary.copy(title = "Price", text = "Total")
        val local = CheckCoverage(index + (adjacent to listOf("shipping")), listOf(primary, same))
        val text = local.context()
        assertTrue(adjacent in text)
        assertTrue("shipping" in text)
        assertFalse("profile" in text)
        val invalid = primary.copy(path = "not-in-project.kt")
        val result = coverage.review(plan.copy(checks = listOf(invalid))) { message ->
            assertFalse(adjacent in message)
            """{"checks":[]}"""
        }
        assertTrue(result.checks.single().uncovered)
    }

    @Test
    fun malformedCorrectionRetainsAvailableCheckAndDropsUnsupportedFixture() = runBlocking {
        val invalid = primary.copy(title = "Unknown", fixture = "missing")
        val result = coverage.review(plan.copy(checks = listOf(primary, invalid))) { "bad response" }
        assertEquals(primary, result.checks.first())
        assertTrue(result.checks.last().uncovered)
        assertEquals("Unknown", result.checks.last().title)
    }

    @Test
    fun noSecondRequestForAValidPairSingleAvailableFixtureOrFileChecks() = runBlocking {
        val ready = plan.copy(checks = listOf(primary, alternate))
        val file = plan.copy(checks = listOf(TaskCheck("Code", "message.txt", "price", 1)))
        val single = CheckCoverage(mapOf(path to listOf("cart")))
        assertEquals(ready, coverage.review(ready) { error("Already covered") })
        assertEquals(file, coverage.review(file) { error("No Compose test needed") })
        assertEquals(plan, single.review(plan) { error("One available state") })
    }

    @Test
    fun evidenceFromAnotherViewCannotReplaceTheMissingMainTask() = runBlocking {
        val first = CriteriaResponse.plan(
            """{"checks":[{"title":"Empty","path":"$path","fixture":"empty","text":"Add items","count":1,
              "counterexample":true}],"uncovered":["Checkout with expired coupon"]}""",
        )
        val reviewed = coverage.review(first) {
            """{"checks":[{"title":"Cart","path":"$path","fixture":"cart","text":"Total","count":1}]}"""
        }
        assertEquals(2, reviewed.checks.count { !it.uncovered })
        assertEquals("Checkout with expired coupon", reviewed.checks.single { it.uncovered }.title)
    }

    @Test
    fun emptyPlanRecordsAnUnconfirmedScenario() = runBlocking {
        val result = CheckCoverage(emptyMap()).review(plan.copy(checks = listOf())) { error("No test project") }
        val gap = result.checks.single()
        assertTrue(gap.uncovered)
        assertTrue(gap.path.isEmpty() && gap.text.isEmpty())
    }

    @Test
    fun appendingOnlyNewCriteriaRetainsPriorChecksButFreshGenerationMarksTheGap() = runBlocking {
        val empty = plan.copy(checks = emptyList())
        val saved = listOf(primary, alternate)
        val appended = coverage.review(empty, appendTo = saved) { error("Appending only criteria") }
        assertEquals(saved, appended.checks)
        assertEquals(plan.criteria, appended.criteria)
        val fresh = coverage.review(empty) { error("No confirmed test folder") }
        assertTrue(fresh.checks.single().uncovered)
    }

    @Test
    fun aSingleViewWithoutASecondReproducibleStateIsNotFullEvidence() = runBlocking {
        val reviewed = coverage.review(plan) { """{"checks":[]}""" }
        assertEquals(primary, reviewed.checks.first())
        assertTrue(reviewed.checks.last().uncovered)
    }

    @Test
    fun cancellationIsNotTreatedAsAValidFirstProposal() = runBlocking {
        val reason = CancellationException("cancelled")
        val actual = assertFailsWith<CancellationException> { coverage.review(plan) { throw reason } }
        assertSame(reason, actual)
    }
}
