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
        assertTrue("массив до 10 объектов" in rendered.contract)
    }

    @Test
    fun legacyCriteriaInstructionsReceiveTaskAndObservableCoverageRequirements() {
        val legacy = experiment().copy(templates = PromptTemplates("", "Старая инструкция", "", ""))
        val message = legacy.render(PromptStage.Criteria)
        assertTrue("Старая инструкция" in message.body)
        assertTrue(legacy.prompt in message.body)
        assertTrue(legacy.expected in message.body)
        assertTrue("JSON-объект" in message.contract)
        assertTrue("checks" !in message.contract)
        assertEquals(legacy.prompt, legacy.render(PromptStage.Execution).text)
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
        assertTrue("Вес 4, допуск не ниже 4/4" in rendered.body)
        assertTrue("4/4 · 1 — Выполнен: d" in rendered.body)
        assertTrue("<задача>" in rendered.body && "</задача>" in rendered.body)
        assertTrue("<критерии>" in rendered.body && "</критерии>" in rendered.body)
        assertTrue("level" in rendered.contract)
        assertTrue("1–2 предложениях" in rendered.contract)
    }

    @Test
    fun hypothesesContractReachesAnExperimentWithItsOwnTemplate() {
        val legacy = experiment().copy(templates = PromptTemplates("Старый шаблон гипотез", "", "", ""))

        val rendered = legacy.render(PromptStage.Hypotheses)

        assertTrue("Старый шаблон гипотез" in rendered.body)
        assertTrue("Агент исполнения получит prompt дословно" in rendered.contract)
        assertTrue("пустой объект files" in rendered.contract)
        assertTrue("только переносимые инструкции" in rendered.contract)
        assertTrue("Изучи проект доступными инструментами чтения и поиска" in rendered.contract)
        assertTrue("Не ссылайся на них" in rendered.contract)
        assertTrue("проверочный пример класса задач" in rendered.contract)
        assertTrue("тот же навык должен применяться к другому примеру той же области" in rendered.contract)
        assertTrue("AGENTS.md верни только добавку" in rendered.contract)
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
