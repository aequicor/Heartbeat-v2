package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class PromptTemplatesTest {

    @Test
    fun englishInstructionsKeepTheTaskLiteralAndTheReferenceOutOfExecution() {
        val task = "Сверь факты в отчёте \${params.expected}"
        val expected = "Каждое число подтверждено источником"
        val instructions = AgentInstructions(
            hypotheses = "Инструкция для гипотез", criteria = "Инструкция для критериев",
            preparation = "Инструкция для подготовки", evaluation = "Инструкция для оценки",
        )
        val input = Experiment("project", prompt = task, expected = expected, instructions = instructions)
        val draft = Hypothesis("Проверка", task, draft = "Проверь также даты")
        for (stage in PromptStage.entries - PromptStage.Execution) {
            val request = input.render(stage, PromptContext(refinement = draft))
            assertTrue(request.body.startsWith("You are "), stage.name)
            assertTrue("<task>\n$task\n</task>" in request.body, stage.name)
            assertTrue("<expected_result>\n$expected\n</expected_result>" in request.body, stage.name)
            // Only the agent of the stage receives its own text.
            for (agent in InstructionAgent.entries) {
                val block = "<additional_instructions>\n${instructions[agent]}\n</additional_instructions>"
                assertEquals(agent == InstructionAgent.forStage(stage), block in request.body, stage.name)
            }
            assertTrue(request.substitutions.none { it.kind == PromptMessage.Kind.Unknown })
        }
        assertEquals(PromptMessage(task, ""), input.render(PromptStage.Execution))
    }

    @Test
    fun editingAndDiscussingReceiveTheSameSkillWritingRulesWithoutLeakingGenerationInstructions() {
        val draft = Hypothesis("Проверка", "Задача", draft = "Уточни границы")
        val input = Experiment("project", hypotheses = listOf(draft))
        val chat = input.hypothesisChatPrompt(draft, "Почему?")
        val generation = input.render(PromptStage.Hypotheses)
        val revision = input.render(PromptStage.Refinement, PromptContext(refinement = draft))
        for (request in listOf(chat, generation, revision)) {
            assertTrue("skill metadata in English" in request.contract)
            assertTrue("skills/<name>/SKILL.md" in request.contract)
            assertTrue("AGENTS.md gets only the proposed addition" in request.contract)
            assertTrue("References to skills in AGENTS.md are optional" in request.contract)
            assertTrue("is created with the proposed contents" in request.contract)
            assertTrue("proposed contents in full" in request.contract)
            assertFalse("retain the original text" in request.contract)
            assertFalse("Keep existing project text intact" in request.contract)
            assertFalse("When <specific task>" in request.contract)
            assertFalse("6 nonblank lines" in request.contract)
            assertFalse("600 characters" in request.contract)
        }
        assertFalse("<feedback>" in chat.body)
        assertFalse("<task>" in chat.body)
        assertFalse("<hypothesis>" in generation.body)
        assertFalse("\"reply\"" in generation.contract)
    }

    @Test
    fun hypothesesPromptForbidsExecutingTheTask() {
        val prompt = Experiment("project", prompt = "Build a sandbox").render(PromptStage.Hypotheses).text

        assertTrue(prompt.startsWith("You are the hypothesis agent"))
        assertTrue("# Constraints" in prompt)
        assertTrue("Do not perform the task" in prompt)
        assertTrue("with read-only tools" in prompt)
        assertTrue("edit files or run mutating commands" in prompt)
        assertTrue("<task>" in prompt)
        assertTrue("<expected_result>" in prompt)
        assertTrue("distinct hypotheses" in prompt)
        assertTrue("Return only a nonempty JSON array" in prompt)
        assertTrue("Start with [ and end with ]" in prompt)
    }

    @Test
    fun hypothesesPromptBuildsPortableRulesForTheTaskClass() {
        val prompt = Experiment("project", prompt = "Реализуй dropdown menu").render(PromptStage.Hypotheses)

        assertTrue("class of work" in prompt.body)
        assertTrue("test case" in prompt.body)
        assertTrue("different task in the same class" in prompt.body)
        assertTrue("another task in the same class" in prompt.contract)
        assertTrue("Do not copy example-specific answers" in prompt.contract)
    }

    @Test
    fun hypothesesPromptRequiresExecutorSelfVerificationWithoutProgrammingOnlyWording() {
        val prompt = Experiment("project", prompt = "Напиши научный обзор").render(PromptStage.Hypotheses)

        assertEquals(1, prompt.text.split("self-check").size - 1)
        assertTrue("self-check" in prompt.contract)
        assertTrue("visual inspection for visual results" in prompt.contract)
        assertFalse("component" in prompt.body || "component" in prompt.contract)
    }

    @Test
    fun refinementKeepsRulesPortableForTheTaskClass() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", hypotheses = listOf(draft))

        val prompt = input.render(PromptStage.Refinement, PromptContext(refinement = draft))

        assertTrue("another task in the same class" in prompt.contract)
        assertTrue("retain working behavior" in prompt.body.lowercase())
        assertTrue("<feedback>\n${draft.draft}\n</feedback>" in prompt.body)
    }

    @Test
    fun refinementMovesTheFunctionTowardItsIdealState() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", hypotheses = listOf(draft))
        val refinement = input.prompts.hypothesis(HypothesisPromptPart.Refinement)

        assertTrue("Refine the supplied hypothesis" in refinement)
        assertTrue("which function fell short of ideal" in refinement)
        assertTrue("Find the cause in the harness" in refinement)
        assertTrue("smallest change that moves the whole function toward its ideal state" in refinement)
        assertTrue("Rewrite in place the rule that fell short" in refinement)
        assertTrue("examples file in the skill" in refinement)
        assertFalse("narrowest" in refinement)
        val rendered = input.render(PromptStage.Refinement, PromptContext(refinement = draft))
        assertTrue("<hypothesis>" in rendered.body)
        assertTrue("<feedback>\n${draft.draft}\n</feedback>" in rendered.body)
    }

    @Test
    fun systemPromptTreatsReportedErrorsAsHarnessTestCases() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", prompt = "Build", expected = "Match", hypotheses = listOf(draft))
        val rule = "Treat a reported error as a test case for the harness"
        val cause = "When the evidence points elsewhere, say what it points to before proposing anything"
        val rewrite = "rewrite that rule where it stands: a second rule beside it leaves the weak"

        assertTrue(rule in input.prompts.hypothesis(HypothesisPromptPart.System))
        val generation = input.render(PromptStage.Hypotheses)
        val revision = input.render(PromptStage.Refinement, PromptContext(refinement = draft))
        val chat = input.hypothesisChatPrompt(draft, "Ошибка: README не обновлён")
        for (request in listOf(generation, revision, chat)) {
            assertTrue(rule in request.body)
            assertTrue(cause in request.body)
            assertTrue(rewrite in request.body)
            assertTrue("Add a rule only where none covers the function" in request.body)
            assertEquals(1, request.text.split(rule).size - 1)
            assertEquals(1, request.text.split("self-check").size - 1)
            assertFalse("narrowest" in request.text)
        }
    }

    @Test
    fun hypothesesPromptKeepsMarkdownBlocksAndConstraintsSeparate() {
        val body = Experiment("project", prompt = "Build", expected = "Match")
            .render(PromptStage.Hypotheses).body

        val source = body.indexOf("<task>")
        val expected = body.indexOf("<expected_result>")
        val constraints = body.indexOf("# Constraints")
        assertTrue(constraints in 0..<source && source < expected)
    }

    @Test
    fun hypothesesUseTheExpectedResultAsEvidenceForAGeneralRule() {
        val prompt = Experiment(
            "project",
            prompt = "Build a sandbox",
            expected = "Match https://example.dev/menu",
        ).render(PromptStage.Hypotheses).body

        assertTrue("gap between the original prompt and the expected result" in prompt)
        assertTrue("Match https://example.dev/menu" in prompt)
        assertTrue("nearby case where it should stay inactive" in prompt)
        assertFalse("https://example.dev/menu" in prompt.substringBefore("<task>"))
    }

    @Test
    fun hypothesisDescriptionUsesFourQuestionTemplateWithinLimits() {
        val rendered = Experiment("project", prompt = "Build", expected = "Match").render(PromptStage.Hypotheses)
        val expected = listOf(
            "**Problem:**", "**Change:**", "**Expected effect:**", "**Scope:**",
            "1–2 sentences per item", "at most 100 words",
        )

        expected.forEach { fragment ->
            assertFalse(fragment in rendered.body, "Duplicated in user template: $fragment")
            assertTrue(fragment in rendered.contract, "contract: $fragment")
        }
        assertTrue("10–15 seconds" in rendered.contract)
        assertTrue("success criteria" in rendered.contract)
        assertTrue("test scenarios, file lists and implementation plans" in rendered.contract)
    }

    @Test
    fun descriptionLanguageFollowsTheOriginalPromptAcrossRewritesAndFeedback() {
        val task = "Résumé des ventes de mars\n\${params.expected}"
        val draft = Hypothesis("Продажи", "Summarize March sales", draft = "Обнови описание")
        val input = Experiment("project", prompt = task, expected = "PRIVATE_REFERENCE", hypotheses = listOf(draft))
        val generation = input.render(PromptStage.Hypotheses)
        val refinement = input.render(PromptStage.Refinement, PromptContext(refinement = draft))
        val chat = input.hypothesisChatPrompt(draft, "Обнови описание")
        for (request in listOf(generation, refinement, chat)) {
            assertTrue("hypothesis name and the entire description" in request.contract)
            assertTrue("including all four headings" in request.contract)
            assertTrue("skill metadata in English" in request.contract)
        }
        assertTrue("<task>\n$task\n</task>" in generation.body)
        assertTrue("<task>\n$task\n</task>" in refinement.body)
        assertTrue("language of originalPrompt" in chat.contract)
        val state = chat.body.substringAfter("<hypothesis>").substringBefore("</hypothesis>")
        val fields = Json.parseToJsonElement(state).jsonObject
        assertEquals(task, fields.getValue("originalPrompt").jsonPrimitive.content)
        assertEquals(draft.prompt, fields.getValue("prompt").jsonPrimitive.content)
        assertFalse("PRIVATE_REFERENCE" in chat.text)
        val unchanged = input.hypothesisChatPrompt(draft.copy(prompt = task), "Обнови описание")
        assertFalse("\"originalPrompt\"" in unchanged.body)
    }

    @Test
    fun refinementAndChatPreserveStandardizedDescription() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", prompt = "Build", expected = "Match", hypotheses = listOf(draft))

        val refinement = input.render(PromptStage.Refinement, PromptContext(refinement = draft))
        val chat = input.hypothesisChatPrompt(draft, "Исправь")
        val custom = input.copy(templates = input.prompts.copy(hypotheses = "My workflow"))
        for (request in listOf(refinement, chat, custom.render(PromptStage.Hypotheses))) {
            assertEquals(1, request.text.split(PromptTemplates.DescriptionRules).size - 1)
            assertEquals(1, request.text.split("self-check").size - 1)
            assertTrue(request.contract.endsWith(PromptTemplates.DescriptionRules))
        }
        assertTrue("My workflow" in custom.render(PromptStage.Hypotheses).body)
    }

    @Test
    fun oldDefaultUpdatesWithoutChangingUserInstructions() {
        val input = Experiment("project")
        val old = input.prompts.copy(hypothesesSystem = LegacyAgentInstructions.RestrictedSystem)
        assertEquals(input.prompts, input.copy(templates = old).prompts)
        val custom = old.copy(hypothesesSystem = old.hypothesesSystem + " Keep my rule.")
        assertEquals(custom, input.copy(templates = custom).prompts)
    }

    @Test
    fun hypothesesPromptDefinesTheHarnessAndInterpolationGoal() {
        val prompt = Experiment("project").render(PromptStage.Hypotheses).body

        assertTrue("The harness includes" in prompt)
        assertTrue("The execution agent carries out the original prompt" in prompt)
        assertTrue("harness files using project-relative paths" in prompt)
        assertTrue("The expected result describes what the user needs" in prompt)
        assertTrue("AGENTS.md" in prompt)
        assertTrue("skills" in prompt)
        assertTrue("hooks" in prompt)
        assertTrue("helps the execution agent reach the expected result" in prompt)
        assertTrue("interpolation" in prompt)
    }

    @Test
    fun hypothesesPromptSplitsSystemGenerationAndThroughRefinement() {
        val prompts = Experiment("project", prompt = "Build", expected = "Match").prompts

        assertTrue(prompts.hypothesis(HypothesisPromptPart.System).contains("You are the hypothesis agent"))
        assertTrue(prompts.hypothesis(HypothesisPromptPart.System).contains("# Constraints"))
        assertFalse("Propose distinct hypotheses" in prompts.hypothesis(HypothesisPromptPart.System))
        assertTrue(prompts.hypothesis(HypothesisPromptPart.Generation).contains("distinct hypotheses"))
        assertFalse("# Constraints" in prompts.hypothesis(HypothesisPromptPart.Generation))
        assertTrue(prompts.hypothesis(HypothesisPromptPart.Refinement).contains("Refine the supplied hypothesis"))
        assertFalse("# Constraints" in prompts.hypothesis(HypothesisPromptPart.Refinement))
    }

    @Test
    fun hypothesisChatPromptInjectsCurrentStateAndKeepsUserTextLiteral() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", prompt = "Build", expected = "Match", hypotheses = listOf(draft))

        val prompt = input.hypothesisChatPrompt(draft, "Исправь \${params.prompt}")

        assertTrue("You are the hypothesis agent" in prompt.body)
        assertTrue("<hypothesis>" in prompt.body)
        assertTrue("Черновик" in prompt.body)
        assertTrue("<request>\nИсправь \${params.prompt}\n</request>" in prompt.body)
        assertTrue("{\"reply\":\"...\"}" in prompt.contract)
        assertTrue("one complete proposed hypothesis" in prompt.contract)
        assertFalse("Return only a nonempty JSON array" in prompt.contract)
    }

    @Test
    fun refinementPromptCarriesHypothesisProblemsAndTask() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь отступы")
        val input = Experiment("project", prompt = "Build", expected = "Match", hypotheses = listOf(draft))

        val rendered = input.render(PromptStage.Refinement, PromptContext(refinement = draft))

        assertTrue("# Glossary" in rendered.body)
        assertTrue("<hypothesis>" in rendered.body)
        assertTrue("Черновик" in rendered.body)
        assertTrue("<feedback>" in rendered.body)
        assertTrue("Исправь отступы" in rendered.body)
        assertTrue("<task>" in rendered.body)
        assertTrue("<expected_result>" in rendered.body)
        assertTrue("exactly one hypothesis" in rendered.contract)
        assertFalse("\"reply\"" in rendered.contract)
    }

    @Test
    fun savedTemplatesWithoutRefinementReceiveDefault() {
        val input = Experiment("project", templates = PromptTemplates("Промпт", "Критерии", "", "Оценка"))

        assertTrue("Refine the supplied hypothesis" in input.prompts.refinement.orEmpty())
    }

    @Test
    fun evaluationPromptIsolatesBlocksAndMigratesTheOldDefault() {
        val input = Experiment("project", prompt = "Build", expected = "Match")
        val rubric = Rubric(listOf(Criterion(title = "C")))
        val text = input.render(PromptStage.Evaluation, PromptContext(rubric = rubric)).text

        assertTrue("<task>\nBuild\n</task>" in text)
        assertTrue("<expected_result>\nMatch\n</expected_result>" in text)
        assertTrue("<criteria>" in text && "</criteria>" in text)
        assertTrue("<implementation_diff>" in text && "</implementation_diff>" in text)

        val legacy = input.copy(templates = input.prompts.copy(evaluation = LegacyEvaluationDefaults.all.first()))
        val migrated = legacy.prompts.evaluation
        assertTrue("<task>\n\${params.prompt}\n</task>" in migrated)
        assertTrue("<expected_result>\n\${params.expected}\n</expected_result>" in migrated)
    }

    @Test
    fun criteriaPromptIgnoresHypothesesAndIsolatesBlocks() {
        val input = Experiment(
            "project",
            prompt = "Build a sandbox",
            expected = "Sandbox opens",
            hypotheses = listOf(
                Hypothesis(
                    name = "Reuse the shared module",
                    prompt = "Build a sandbox",
                    description = "Keep the common implementation shared.",
                    files = mapOf("AGENTS.md" to "Use shared."),
                ),
            ),
        )

        val prompt = input.render(PromptStage.Criteria).text

        assertFalse("Reuse the shared module" in prompt)
        assertFalse("Keep the common implementation shared." in prompt)
        assertFalse("AGENTS.md" in prompt)
        assertFalse("# Hypotheses" in prompt)
        assertTrue("# Glossary" in prompt)
        assertTrue("<task>" in prompt)
        assertTrue("<expected_result>" in prompt)
        assertTrue("# Constraints" in prompt)
        assertTrue("unique nonblank title and a description" in prompt)
    }

    @Test
    fun preparationPromptListsExistingExclusionsAndRequiresJsonPaths() {
        val input = Experiment("project", prompt = "Build", expected = "Match")
        val rendered = input.render(
            PromptStage.Preparation,
            PromptContext(existingExclusions = listOf("build", "tmp")),
        )

        assertTrue("<task>" in rendered.body)
        assertTrue("<expected_result>" in rendered.body)
        assertTrue("<existing_exclusions>\n- build\n- tmp\n</existing_exclusions>" in rendered.body)
        assertTrue("JSON object with paths" in rendered.contract)
        assertTrue("AGENTS.md" in rendered.contract && "skills" in rendered.contract)
        val legacy = input.copy(templates = PromptTemplates("Промпт", "Критерии", "", "Оценка"))
        assertTrue("experiment preparation agent" in legacy.prompts.preparation)
    }
}
