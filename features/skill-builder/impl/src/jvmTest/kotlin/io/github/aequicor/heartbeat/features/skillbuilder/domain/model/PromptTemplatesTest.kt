package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PromptTemplatesTest {

    @Test
    fun hypothesesPromptForbidsExecutingTheTask() {
        val prompt = Experiment("project", prompt = "Build a sandbox").render(PromptStage.Hypotheses).text

        assertTrue(prompt.startsWith("Ты — агент гипотез"))
        assertTrue("# Ограничения" in prompt)
        assertTrue("НЕ выполняй задачу за исполнителя" in prompt)
        assertTrue("изучи проект доступными инструментами чтения и поиска" in prompt)
        assertTrue("не создавай и не изменяй файлы проекта" in prompt)
        assertTrue("<исходный_промпт>" in prompt)
        assertTrue("<ожидаемый_результат>" in prompt)
        assertTrue("разные настройки харнесса" in prompt)
        assertTrue("КРИТИЧЕСКИ ВАЖНО" in prompt)
        assertTrue("Первый символ ответа" in prompt)
    }

    @Test
    fun hypothesesPromptBuildsPortableRulesForTheTaskClass() {
        val prompt = Experiment("project", prompt = "Реализуй dropdown menu").render(PromptStage.Hypotheses)

        assertTrue("Класс задач" in prompt.body)
        assertTrue("проверочный пример" in prompt.body)
        assertTrue("переносимые правила для этого класса задач" in prompt.body)
        assertTrue("другому примеру той же области" in prompt.contract)
        assertTrue("не завязывай имя навыка, description и текст инструкции на конкретный пример" in prompt.contract)
    }

    @Test
    fun hypothesesPromptRequiresExecutorSelfVerificationWithoutProgrammingOnlyWording() {
        val prompt = Experiment("project", prompt = "Напиши научный обзор").render(PromptStage.Hypotheses)

        assertTrue("самопроверку результата" in prompt.body)
        assertTrue("включая визуальную проверку для визуальных результатов" in prompt.body)
        assertTrue("самопроверку результата" in prompt.contract)
        assertTrue("включая визуальную проверку для визуальных результатов" in prompt.contract)
        assertFalse("компонент" in prompt.body || "компонент" in prompt.contract)
    }

    @Test
    fun refinementKeepsRulesPortableForTheTaskClass() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", hypotheses = listOf(draft))

        val prompt = input.render(PromptStage.Refinement, PromptContext(refinement = draft)).body

        assertTrue("Сохраняй переносимость правил для класса задач" in prompt)
        assertTrue("сохраняй самопроверку результата агентом исполнения" in prompt)
    }

    @Test
    fun hypothesesPromptKeepsMarkdownBlocksAndConstraintsSeparate() {
        val body = Experiment("project", prompt = "Build", expected = "Match")
            .render(PromptStage.Hypotheses).body

        val source = body.indexOf("<исходный_промпт>")
        val expected = body.indexOf("<ожидаемый_результат>")
        val constraints = body.indexOf("# Ограничения")
        assertTrue(constraints in 0..<source && source < expected)
    }

    @Test
    fun hypothesesUseTheExpectedResultAsEvidenceForAGeneralRule() {
        val prompt = Experiment(
            "project",
            prompt = "Build a sandbox",
            expected = "Match https://example.dev/menu",
        ).render(PromptStage.Hypotheses).body

        assertTrue("закрывающие разрыв между исходным промптом и ожидаемым результатом" in prompt)
        assertTrue("Match https://example.dev/menu" in prompt)
        assertTrue("другой пример для проверки" in prompt)
        assertTrue("случай, когда правило не применять" in prompt)
        assertFalse("впиши конкретные требования" in prompt)
    }

    @Test
    fun hypothesesPromptDefinesTheHarnessAndInterpolationGoal() {
        val prompt = Experiment("project").render(PromptStage.Hypotheses).body

        assertTrue("Харнесс ИИ-агента" in prompt)
        assertTrue("Агент исполнения — ИИ-агент, который выполняет исходный промпт" in prompt)
        assertTrue("Изменяемая часть харнесса — исходный промпт и файлы инструкций" in prompt)
        assertTrue("Ожидаемый результат — требуемый результат выполнения исходного промпта" in prompt)
        assertTrue("AGENTS.md" in prompt)
        assertTrue("скилы" in prompt)
        assertTrue("хуки" in prompt)
        assertTrue("ожидаемо приводит исходный промпт к ожидаемому результату" in prompt)
        assertTrue("интерполяция" in prompt)
    }

    @Test
    fun hypothesesPromptSplitsSystemGenerationAndThroughRefinement() {
        val prompts = Experiment("project", prompt = "Build", expected = "Match").prompts

        assertTrue(prompts.hypothesis(HypothesisPromptPart.System).contains("Ты — агент гипотез"))
        assertTrue(prompts.hypothesis(HypothesisPromptPart.System).contains("# Ограничения"))
        assertFalse("Предложи разные настройки харнесса" in prompts.hypothesis(HypothesisPromptPart.System))
        assertTrue(prompts.hypothesis(HypothesisPromptPart.Generation).contains("разные настройки харнесса"))
        assertFalse("# Ограничения" in prompts.hypothesis(HypothesisPromptPart.Generation))
        assertTrue(prompts.hypothesis(HypothesisPromptPart.Refinement).contains("Доработай гипотезу"))
        assertFalse("# Ограничения" in prompts.hypothesis(HypothesisPromptPart.Refinement))
    }

    @Test
    fun hypothesisChatPromptInjectsCurrentStateAndKeepsUserTextLiteral() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь")
        val input = Experiment("project", prompt = "Build", expected = "Match", hypotheses = listOf(draft))

        val prompt = input.hypothesisChatPrompt(draft, "Исправь \${params.prompt}")

        assertTrue("Ты — агент гипотез" in prompt.body)
        assertTrue("<гипотеза>" in prompt.body)
        assertTrue("Черновик" in prompt.body)
        assertTrue("<запрос>\nИсправь \${params.prompt}\n</запрос>" in prompt.body)
        assertTrue("JSON-массив до 1 объектов" in prompt.contract)
    }

    @Test
    fun refinementPromptCarriesHypothesisProblemsAndTask() {
        val draft = Hypothesis("Черновик", "Старый промпт", description = "Описание", draft = "Исправь отступы")
        val input = Experiment("project", prompt = "Build", expected = "Match", hypotheses = listOf(draft))

        val rendered = input.render(PromptStage.Refinement, PromptContext(refinement = draft))

        assertTrue("# Глоссарий" in rendered.body)
        assertTrue("<гипотеза>" in rendered.body)
        assertTrue("Черновик" in rendered.body)
        assertTrue("<замечания>" in rendered.body)
        assertTrue("Исправь отступы" in rendered.body)
        assertTrue("<исходный_промпт>" in rendered.body)
        assertTrue("<ожидаемый_результат>" in rendered.body)
        assertTrue("JSON-массив до 1 объектов" in rendered.contract)
    }

    @Test
    fun savedTemplatesWithoutRefinementReceiveDefault() {
        val input = Experiment("project", templates = PromptTemplates("Промпт", "Критерии", "", "Оценка"))

        assertTrue("Доработай гипотезу" in input.prompts.refinement.orEmpty())
    }

    @Test
    fun evaluationPromptIsolatesBlocksAndMigratesTheOldDefault() {
        val input = Experiment("project", prompt = "Build", expected = "Match")
        val rubric = Rubric(listOf(Criterion(title = "C")))
        val text = input.render(PromptStage.Evaluation, PromptContext(rubric = rubric)).text

        assertTrue("<задача>\nBuild\n</задача>" in text)
        assertTrue("<ожидаемый_результат>\nMatch\n</ожидаемый_результат>" in text)
        assertTrue("<критерии>" in text && "</критерии>" in text)
        assertTrue("<изменения_реализации>" in text && "</изменения_реализации>" in text)

        val legacy = input.copy(templates = input.prompts.copy(evaluation = ArchivedEvaluationDefaults.first()))
        val migrated = legacy.prompts.evaluation
        assertTrue("<задача>\n\${params.prompt}\n</задача>" in migrated)
        assertTrue("<ожидаемый_результат>\n\${params.expected}\n</ожидаемый_результат>" in migrated)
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
        assertFalse("# Гипотезы" in prompt)
        assertTrue("# Глоссарий" in prompt)
        assertTrue("<исходный_промпт>" in prompt)
        assertTrue("<ожидаемый_результат>" in prompt)
        assertTrue("# Ограничения" in prompt)
        assertTrue("Поля объекта — title и description" in prompt)
    }

    @Test
    fun preparationPromptListsExistingExclusionsAndRequiresJsonPaths() {
        val input = Experiment("project", prompt = "Build", expected = "Match")
        val rendered = input.render(
            PromptStage.Preparation,
            PromptContext(existingExclusions = listOf("build", "tmp")),
        )

        assertTrue("<исходный_промпт>" in rendered.body)
        assertTrue("<ожидаемый_результат>" in rendered.body)
        assertTrue("<уже_исключено>\n- build\n- tmp\n</уже_исключено>" in rendered.body)
        assertTrue("JSON-объект с полем paths" in rendered.contract)
        assertTrue("AGENTS.md" in rendered.contract && "skills" in rendered.contract)
        val legacy = input.copy(templates = PromptTemplates("Промпт", "Критерии", "", "Оценка"))
        assertTrue("агент подготовки эксперимента" in legacy.prompts.preparation)
    }
}
