package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.VerificationPlan
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.hasRunPrompt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BlindAssessmentTest {

    private val first = Hypothesis(
        "LEAK_name", "LEAK_prompt", "LEAK_description", throughRepeatLimit = 2,
        files = mapOf("AGENTS.md" to "LEAK_rule"),
    )
    private val second = first.copy(version = 2, description = "LEAK_update")
    private val input = Experiment(
        "project", prompt = "TASK", expected = "REFERENCE", hypotheses = listOf(first),
        executorDetails = Experiment.Details(mapOf("executor.txt" to "LEAK_executor_attachment")),
    )
    private val frozen = Rubric(listOf(Criterion(title = "CHECK", description = "FULL_DETAIL",
        levels = listOf("LOW", "MID", "TOP"), weight = 2.75, gate = 3)))
    private val context = PromptContext(
        variant = second, repeatNumber = 974, response = "LEAK_answer ![LEAK_path](secret.png)",
        diff = "IMPLEMENTATION", diagnostic = "LEAK_diagnostic", criteria = listOf("LEAK_context"),
    )
    private val old = ExecutionResult(
        "one", first.id, 1, weightedScore = 50.0, scores = listOf(0.5), gate = Gate.Failed, levels = listOf(2),
        variant = first, restored = true, evidence = listOf("LEAK_evidence"),
        checks = listOf("LEAK_check"), regressions = listOf("LEAK_regression"),
        reportMarkdown = "LEAK_old_report", verification = ExecutionResult.Verification.Assessed,
    )
    private val next = old.copy(
        id = "next", number = 2, variant = second, weightedScore = 100.0, gate = Gate.Passed,
        scores = listOf(1.0), levels = listOf(3), regressions = listOf(), restored = false,
        reportMarkdown = "Independent verdict", checks = listOf("PASS"),
    )
    private val run = ExecutionSnapshot(input, "fingerprint", results = listOf(old), rubric = frozen)

    @Test
    fun computesJsonFactsFromTheSavedReplyWithoutGivingCreditForPartialMatches() {
        val rubric = Rubric(
            listOf(
                Criterion(title = "Order", description = "Compare accepted with [2,4,1,7,9]",
                    levels = listOf("Different items", "Same items in a different order", "Exact")),
                Criterion(title = "Pairs", description = "Count exact pairs 5:Y, 6:XZ, 3:X, 8:Y once each",
                    levels = listOf("None", "One", "Two", "Three", "All")),
                Criterion(title = "Stock", description = "Compare stock to [0,0,1] by index",
                    levels = listOf("None", "One", "Two", "All")),
                Criterion(title = "Format", levels = listOf(
                    "Missing", "Extra text", "Single line JSON with accepted, pairs, stock and no extra keys",
                )),
            ),
        )
        val reference = """{"accepted":[2,4,1,7,9],"pairs":["5:Y","6:XZ","3:X","8:Y"],"stock":[0,0,1]}"""
        val answer = """{"accepted":[2,5,6,3,9],"pairs":["6:YZ","3:XZ","8:Y","8:Y"],"stock":[0,0,0]}"""
        val snapshot = run.copy(inputs = input.copy(expected = "Эталон $reference"), rubric = rubric)
        val prompt = snapshot.evaluationPrompt(context, executorResponse = "Расчёт\n$answer")
        val facts = prompt.body.substringAfter("Mechanical checks")
        assertEquals(listOf(1, 2, 3, 2), snapshot.jsonChecks("Расчёт\n$answer").values.map { it.level })
        assertTrue("single-line object alone = false" in facts)
        assertTrue("same items including multiplicities = false" in facts)
        assertTrue("""distinct exact matches = 1 ["8:Y"]""" in facts)
        assertTrue("equal positions = 2" in facts)
        assertFalse("LEAK" in facts)
        assertEquals(prompt, snapshot.evaluationPrompt(context, executorResponse = "Расчёт\n$answer"))
        val retry = snapshot.evaluationPrompt(context, executorResponse = answer, assessmentIds = listOf(2))
        assertTrue("Criterion 2:" in retry.body)
        assertFalse("Criterion 3:" in retry.body)
        assertTrue(snapshot.jsonChecks("No object").isEmpty())
    }

    @Test
    fun jsonComparisonDistinguishesOrderAndMultiplicityAndSkipsAmbiguousObjects() {
        val reference = """{"ids":[1,1,2],"n":35}"""
        val criteria = listOf(
            Criterion(title = "IDs", description = "Сравни ids с [1,1,2]",
                levels = listOf("Состав отличается", "Те же элементы в другом порядке", "Точное совпадение")),
            Criterion(title = "Число", description = "Сравни n с 35",
                levels = listOf("Разница более чем на 1", "Ровно 34 или 36", "Ровно 35")),
            Criterion(title = "Subjective", description = "Check ids with [1,1,2] for usefulness"),
        )
        val snapshot = run.copy(inputs = input.copy(expected = reference), rubric = Rubric(criteria))
        fun compare(response: String) = snapshot.jsonChecks(response).values.map { it.level }
        assertEquals(listOf(2, 2), compare("""{"ids":[1,2,1],"n":36}"""))
        assertEquals(listOf(3, 3), compare(reference))
        assertEquals(listOf(1, 1), compare("""{"ids":[1,2,2],"n":38}"""))
        assertTrue(compare("$reference\n$reference").isEmpty())
        assertTrue(compare("{broken}").isEmpty())
    }

    @Test
    fun currentReplyIsEvidenceEvenForSavedTemplatesWithoutAPlaceholder() {
        val answer = "Finding #1\n" + "Я".repeat(7600) + "\nend of review"
        for (source in listOf("CUSTOM", "CUSTOM \${execution.response}", "CUSTOM \${response}")) {
            val custom = input.copy(templates = input.prompts.with(PromptStage.Evaluation, source))
            val prompt = run.copy(inputs = custom).evaluationPrompt(
                context, executorResponse = "$answer\napi_key=abcdefghijklmnopqrstuv", assessmentIds = listOf(1),
            )
            assertTrue(answer in prompt.text)
            assertEquals(prompt.text.indexOf(answer), prompt.text.lastIndexOf(answer))
            assertFalse("abcdefghijkl" in prompt.text || "LEAK" in prompt.text)
        }
    }

    @Test
    fun baselineOrdinaryAndRevisedSeeExactlyTheSameEvidence() {
        val base = run.copy(results = listOf()).evaluationPrompt(context.copy(variant = null, repeatNumber = 1))
        val ordinary = run.evaluationPrompt(context.copy(variant = first.copy(throughRepeatLimit = null)))
        val through = run.evaluationPrompt(context)
        assertEquals(base, ordinary)
        assertEquals(base, through)
        assertFalse("LEAK" in through.text)
        assertFalse("974" in through.text)
        listOf("TASK", "REFERENCE", "CHECK", "FULL_DETAIL", "TOP", "2.75", "3/3", "IMPLEMENTATION").forEach {
            assertTrue(it in through.body, it)
        }
    }

    @Test
    fun verificationPlanIsNeverRenderedIntoPromptsOrPreviews() {
        val planned = input.copy(
            verificationPlan = VerificationPlan(
                build = "PRIVATE_BUILD",
                tests = "PRIVATE_TEST",
                diagnostics = "PRIVATE_CHECKS",
                task = VerificationPlan.Case("PRIVATE_TASK", "PRIVATE_GOAL"),
                counterexample = VerificationPlan.Case("PRIVATE_COUNTEREXAMPLE", "PRIVATE_EXCEPTION"),
            ),
        )
        for (stage in PromptStage.entries) {
            assertEquals(input.render(stage, context), planned.render(stage, context))
            assertEquals(input.render(stage, preview = true), planned.render(stage, preview = true))
        }
        val snapshot = run.copy(inputs = planned)
        assertEquals(run.evaluationPrompt(context), snapshot.evaluationPrompt(context))
        assertFalse("PRIVATE_" in snapshot.refinementFeedback(first))
    }

    @Test
    fun customTemplatesCannotInterpolateSelfAssessmentOrRunLabels() {
        val source = "CUSTOM \${prompt} \${hypothesis} \${run.repeat} \${repeat} \${execution.response} " +
            "\${response} \${diagnostic} \${run.prompt} \${expected} \${diff} \${criteria}"
        val custom = input.copy(templates = input.prompts.with(PromptStage.Evaluation, source))
        val request = run.copy(inputs = custom).evaluationPrompt(context)
        assertTrue("CUSTOM" in request.body)
        assertFalse("LEAK" in request.text)
        assertFalse("974" in request.text)
        for (value in listOf("REFERENCE", "IMPLEMENTATION", "FULL_DETAIL")) {
            assertTrue(value in request.body)
            assertEquals(request.body.indexOf(value), request.body.lastIndexOf(value))
        }
        assertEquals(source, custom.prompts.evaluation)
        assertFalse("LEAK_answer" in custom.render(PromptStage.Evaluation, context, preview = true).text)
        val workerPrompt = custom.render(PromptStage.Execution, context).body
        assertEquals(second.prompt, workerPrompt)
        assertTrue(custom.forRole(false).attachments.isEmpty())
    }

    @Test
    fun omittedFieldsAreAddedAndOnlyExplicitAttachmentScopesAreAvailable() {
        val custom = input.copy(
            templates = input.prompts.with(PromptStage.Evaluation, "CUSTOM \${params.expected_attachments}"),
            expectedDetails = Experiment.Details(mapOf("target.txt" to "EXPECTED_FILE")),
        )
        val request = run.copy(inputs = custom).evaluationPrompt(
            context, incomplete = true, checks = listOf("GOOD_TEST", "api_key=abcdefghijklmnopqrstuv"),
        )
        listOf("TASK", "REFERENCE", "EXPECTED_FILE", "FULL_DETAIL", "IMPLEMENTATION", "GOOD_TEST", "incomplete")
            .forEach { assertTrue(it in request.body, it) }
        assertFalse("incomplete" in run.copy(inputs = custom).evaluationPrompt(context).body)
        assertFalse("LEAK" in request.text)
        assertFalse("abcdefghijkl" in request.body)
        assertTrue(request.files.isEmpty())
    }

    @Test
    fun clearedTemplateStaysClearedEvenIfVerificationIsAvailable() {
        val cleared = input.copy(templates = input.prompts.with(PromptStage.Evaluation, ""))
        assertFalse(cleared.hasRunPrompt(PromptStage.Evaluation))
        assertTrue(cleared.render(PromptStage.Evaluation, preview = true).body.isBlank())
        assertFailsWith<IllegalStateException> {
            run.copy(inputs = cleared).evaluationPrompt(context, checks = listOf("PASS"))
        }
    }

    @Test
    fun responseOnlyLegacyTemplateGetsRequiredEvidenceAndPreservesSavedText() {
        val source = "\${execution.response}"
        val custom = input.copy(rubric = frozen, templates = input.prompts.with(PromptStage.Evaluation, source))
        val preview = custom.render(PromptStage.Evaluation, preview = true)
        assertTrue("FULL_DETAIL" in preview.body)
        assertTrue(custom.hasRunPrompt(PromptStage.Evaluation))
        val request = run.copy(inputs = custom).evaluationPrompt(context)
        assertFalse("LEAK" in request.text)
        assertTrue("IMPLEMENTATION" in request.body)
        assertEquals(source, custom.prompts.evaluation)
    }

    @Test
    fun comparisonChangesOnlyMarkdownAndExcludesUnrelatedAndInterruptedRuns() {
        val baseline = old.copy(id = "base", environment = "baseline", weightedScore = 20.0, variant = null)
        val unrelated = old.copy(id = "other", environment = "other", weightedScore = 0.0)
        val interrupted = old.copy(id = "aborted", number = 2, restored = false, weightedScore = 10.0)
        val snapshot = run.copy(results = listOf(baseline, unrelated, old, interrupted))
        val current = next.copy(number = 3)
        val answer = snapshot.withComparison(current)
        assertEquals(current, answer.copy(reportMarkdown = current.reportMarkdown))
        assertTrue(answer.reportMarkdown.startsWith("Independent verdict"))
        assertTrue("+80 п.п." in answer.reportMarkdown)
        assertTrue("+50 п.п." in answer.reportMarkdown)
        assertTrue("2 → 3" in answer.reportMarkdown)
        assertFalse("LEAK" in answer.reportMarkdown)
        assertFalse("+90 п.п." in answer.reportMarkdown)
    }

    @Test
    fun comparisonDoesNotRoundBeforeSubtractionOrSubstituteZero() {
        val previous = old.copy(weightedScore = 30.006)
        val current = next.copy(weightedScore = 50.004)
        val report = run.copy(results = listOf(previous)).withComparison(current).reportMarkdown
        assertTrue("+20 п.п." in report)
        val unknown = old.copy(weightedScore = null, scores = listOf(null))
        val incomplete = run.copy(results = listOf(unknown)).withComparison(current)
        assertFalse("п.п." in incomplete.reportMarkdown)
        assertEquals(current, run.copy(results = listOf()).withComparison(current))
    }

    @Test
    fun refinementOfBetterEarlierParentReceivesBothVersionsAndChecks() {
        val latest = next.copy(restored = true, evidence = listOf("latest evidence"), checks = listOf("latest check"))
        val feedback = run.copy(results = listOf(old, latest)).refinementFeedback(first)
        assertTrue(feedback.startsWith("Revise version 1"))
        val selected = feedback.substringAfter("Selected version, run #1").substringBefore("Changes from version 1")
        val newest = feedback.substringAfter("Latest run #2")
        assertTrue("LEAK_evidence" in selected && "LEAK_check" in selected && "LEAK_regression" in selected)
        assertTrue("Changes from version 1 to version 2" in feedback)
        assertTrue("latest evidence" in newest && "latest check" in newest)
        assertFalse("LEAK_evidence" in newest || "latest evidence" in selected)
    }
}
