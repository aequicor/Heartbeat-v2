package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PromptRendererTest {

    @Test
    fun criteriaPromptCarriesLimitRemainingAndExisting() {
        val rubric = Rubric(
            listOf(
                Criterion(title = "A", generatedByAgent = true),
                Criterion(title = "B", generatedByAgent = true),
            ),
        )
        val input = experiment().copy(rubric = rubric)
        val templates = input.prompts.with(
            PromptStage.Criteria,
            "Лимит \${params.criteria_limit}, осталось \${params.remaining_criteria}.\n\${criteria.existing}",
        )
        val rendered = input.copy(templates = templates).render(
            PromptStage.Criteria,
            PromptContext(existingCriteria = listOf("A", "B")),
        )

        assertTrue("Лимит 12, осталось 10." in rendered.body)
        assertTrue("1. A" in rendered.body)
        assertTrue("up to 10 items" in rendered.contract)
    }

    @Test
    fun legacyCriteriaInstructionsReceiveTaskAndObservableCoverageRequirements() {
        val legacy = experiment().copy(templates = PromptTemplates("", "Старая инструкция", "", ""))
        val message = legacy.render(PromptStage.Criteria)
        assertTrue("Старая инструкция" in message.body)
        assertTrue(legacy.prompt in message.body)
        assertTrue(legacy.expected in message.body)
        assertTrue("JSON object" in message.contract)
        assertTrue("checks" !in message.contract)
        assertEquals(legacy.prompt, legacy.render(PromptStage.Execution).text)
    }

    @Test
    fun criteriaAndEvaluationUseTheOriginalTaskEvenWithForeignInstructionsAndPartialResults() {
        val task = "Résume les demandes de mars."
        val foreign = "An English example"
        val input = experiment().copy(
            prompt = task, expected = "Сводка за март",
            instructions = AgentInstructions(criteria = foreign, evaluation = foreign),
        )
        val rubric = Rubric(listOf(Criterion(title = "First"), Criterion(title = "Second")))
        val context = PromptContext(
            rubric = rubric, variant = Hypothesis("Alternative", "Summarize the requests"),
            diff = "Изменения отчёта", existingCriteria = listOf("First"),
        )
        for (source in listOf(input, input.copy(templates = PromptTemplates("", "Дополнить", "", "Оценить")))) {
            val criteria = source.render(PromptStage.Criteria, context)
            assertTrue("<task>\n$task\n</task>" in criteria.body)
            assertTrue("1. First" in criteria.body)
            assertTrue("title, description and all levels in the language of the original prompt" in criteria.contract)
            for (ids in listOf(null, listOf(2))) {
                val review = source.render(PromptStage.Evaluation, context.copy(assessmentIds = ids))
                assertTrue("Limit searches to the current project" in review.contract)
                assertTrue("targeted tool discovery" in review.contract)
                assertTrue("alternativeResult" in review.contract)
                assertTrue("<task>\n$task\n</task>" in review.body)
                assertTrue("Summarize the requests" !in review.body)
                assertTrue("all evaluator prose in the language of the original prompt" in review.contract)
                assertTrue("reportMarkdown and its headings" in review.contract)
                assertTrue("rows[].evidence, checks and regressions" in review.contract)
                assertEquals(ids == null, "1. First" in review.body)
                assertTrue("2. Second" in review.body)
            }
        }
    }

    @Test
    fun evaluationPromptRendersLevelsWeightAndGate() {
        val rubric = Rubric(
            listOf(
                Criterion(
                    title = "Регрессии",
                    description = "Нет регрессий",
                    levels = listOf("a", "b", "c", "d"),
                    weight = 4.0,
                    gate = 4,
                ),
            ),
        )

        val rendered = experiment().render(PromptStage.Evaluation, PromptContext(rubric = rubric))

        assertTrue("1. Регрессии — Нет регрессий" in rendered.body)
        assertTrue("Weight 4, minimum required level 4/4" in rendered.body)
        assertTrue("4/4 · 1 — Выполнен: d" in rendered.body)
        assertTrue("<task>" in rendered.body && "</task>" in rendered.body)
        assertTrue("<criteria>" in rendered.body && "</criteria>" in rendered.body)
        assertTrue("level" in rendered.contract)
        assertTrue("1–2 sentences" in rendered.contract)
    }

    @Test
    fun hypothesesContractReachesAnExperimentWithItsOwnTemplate() {
        val legacy = experiment().copy(templates = PromptTemplates("Старый шаблон гипотез", "", "", ""))

        val rendered = legacy.render(PromptStage.Hypotheses)

        assertTrue("Старый шаблон гипотез" in rendered.body)
        assertTrue("sent verbatim to the execution agent" in rendered.contract)
        assertTrue("Use {} for a prompt-only change" in rendered.contract)
        assertTrue("Write rules that transfer" in rendered.contract)
        assertTrue("Inspect the available project with read-only tools" in rendered.contract)
        assertTrue("You may reference external skills" in rendered.contract)
        assertTrue("one example, failure or personal preference" in rendered.contract)
        assertTrue("another task in the same class" in rendered.contract)
        assertTrue("AGENTS.md gets only the proposed addition" in rendered.contract)
        assertTrue("**Problem:**" in rendered.contract)
        assertTrue("**Scope:**" in rendered.contract)
        assertTrue("at most 100 words" in rendered.contract)
    }

    @Test
    fun executionSendsSelectedTextWithoutExpandingTemplatesOrAddingInstructions() {
        val text = "  Исходная задача \${hypothesis}\nвторая строка  "
        val old = experiment().copy(
            prompt = text, rules = "hidden", executorRules = "override", expected = "evaluation only",
            templates = experiment().prompts.copy(execution = "custom \${run.prompt} \${params.expected}"),
            executorDetails = Experiment.Details(mapOf("secrets.txt" to "private")),
        )
        val alternative = Hypothesis("name", "  changed \n\${params.expected}  ")
        listOf(old, old.copy(templates = null), old.copy(templates = old.prompts.copy(execution = ""))).forEach {
            val rendered = it.render(PromptStage.Execution, PromptContext(variant = alternative))
            assertEquals(PromptMessage(alternative.prompt, ""), rendered)
            assertEquals(PromptMessage(text, ""), it.render(PromptStage.Execution))
            assertEquals(text, it.render(PromptStage.Execution, preview = true).text)
            assertTrue(it.forRole(false).attachments.isEmpty())
        }
    }

    @Test
    fun onlyTaskAttachmentsFollowTheOriginalPrompt() {
        val task = experiment().copy(
            promptDetails = Experiment.Details(mapOf("a" to "own", "b" to "file"), setOf("b")),
            evaluatorDetails = Experiment.Details(mapOf("should-not" to "private")),
            executorDetails = Experiment.Details(mapOf("also-hidden" to "private")),
        )
        val rendered = task.render(PromptStage.Execution)
        assertEquals("Задача", rendered.text)
        assertEquals(setOf("a", "b"), rendered.taskAttachments.values.toSet())
        assertEquals("own", task.forRole(false).attachments["params.prompt_attachments/a"])
        assertTrue("private" !in rendered.body)
        assertEquals(setOf("params.prompt_attachments/b"), rendered.files.keys)
        assertEquals(task.forRole(false).deferred, rendered.files.keys)
        assertTrue(rendered.contract.isBlank())
        val updated = task.render(PromptStage.Execution, PromptContext(variant = Hypothesis("H", "rewritten")))
        assertEquals("rewritten", updated.text)
        assertEquals(rendered.taskAttachments, updated.taskAttachments)
        assertEquals(rendered.files.keys, updated.files.keys)
    }

    @Test
    fun legacyHistoryRetainsTheActualTemplate() {
        val variant = Hypothesis("H", "old task")
        val saved = experiment().copy(
            hypotheses = listOf(variant), templates = experiment().prompts.copy(execution = "custom \${run.prompt}"),
        )
        val row = ExecutionResult("one", variant.id, 1)
        val previous = ExecutionSnapshot(saved, "hash", results = listOf(row))
        assertEquals("custom old task", previous.executionPrompt(row).text)
        assertEquals(saved.prompt, previous.copy(usesOriginalPrompt = true).executionPrompt(row).text)
        assertEquals(variant.prompt, previous.copy(usesVariantPrompt = true).executionPrompt(row).text)
    }

    private fun experiment(): Experiment = Experiment("project", prompt = "Задача", expected = "Ожидание")
}
