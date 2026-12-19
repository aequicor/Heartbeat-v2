package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class ExperimentTest {

    @Test
    fun editingTheSourceKeepsRewritesAndUpdatesFileOnlyVariants() {
        val files = Hypothesis("Rule", "before", files = mapOf("AGENTS.md" to "Rule"))
        val rewritten = Hypothesis("Prompt", "rewrite")
        val edited = Experiment(
            "project", prompt = "after", hypotheses = listOf(files, rewritten),
            drafts = listOf(files, rewritten).associateBy { it.id },
        ).followSourcePrompt("before").forOriginalTask()

        assertEquals(listOf("after", "rewrite"), edited.hypotheses.map { it.prompt })
        assertEquals("after", edited.drafts.getValue(files.id).prompt)
        assertEquals(rewritten, edited.drafts.getValue(rewritten.id))
    }

    @Test
    fun previousHypothesisDefaultsUpgradeToCurrentPrompt() {
        val current = PromptTemplates.defaults(Experiment("project"))
        val legacy = current.copy(
            hypotheses = PreviousHypothesesGenerationDefault,
            hypothesesSystem = PreviousHypothesesSystemDefault,
            refinement = PreviousRefinementDefault,
        )

        val prompts = Experiment("project", templates = legacy).prompts

        assertTrue("изучи проект доступными инструментами чтения и поиска" in prompts.hypothesesSystem.orEmpty())
        assertTrue("самопроверку" in prompts.hypotheses)
        assertTrue("самопроверку" in prompts.refinement.orEmpty())
    }

    @Test
    fun customizedHypothesisPromptIsNotReplacedByDefaultMigration() {
        val current = PromptTemplates.defaults(Experiment("project"))
        val custom = current.copy(
            hypotheses = PreviousHypothesesGenerationDefault,
            hypothesesSystem = "Мой системный промпт",
            refinement = PreviousRefinementDefault,
        )

        val prompts = Experiment("project", templates = custom).prompts

        assertEquals("Мой системный промпт", prompts.hypothesesSystem)
        assertTrue("самопроверку" in prompts.hypotheses)
    }

    @Test
    fun legacyAssessmentUsesExecutionProfile() {
        val input = experiment(write = true)

        assertEquals(input.executionProfile, input.assessmentProfile)
        assertTrue(input.assessmentWrites)
    }

    @Test
    fun skipBaselineRemovesTheBaselineFromTheRunAndTheTotal() {
        val hypothesis = Hypothesis(name = "Hypothesis", prompt = "task")
        val input = Experiment(
            "project",
            repeats = 2,
            hypotheses = listOf(hypothesis),
            skipBaseline = true,
        )

        assertEquals(listOf(hypothesis), input.executionVariants)
        assertEquals(2, input.total)
    }

    @Test
    fun separateAssessmentDoesNotChangeExecution() {
        val input = experiment().withAssessment(EngineProfile("assess", "assess-model", "high"))

        assertEquals("exec", input.executionProfile.engine)
        assertEquals("exec-model", input.executionProfile.model)
        assertEquals("assess", input.assessmentProfile.engine)
        assertEquals("assess-model", input.assessmentProfile.model)
    }

    @Test
    fun changingExecutionKeepsExplicitAssessment() {
        val assessment = EngineProfile("assess", "assess-model", "high")
        val input = experiment().withAssessment(assessment).withExecution(EngineProfile("exec-2", "model-2", "low"))

        assertEquals("exec-2", input.executionProfile.engine)
        assertEquals(assessment, input.assessmentProfile)
    }

    @Test
    fun evaluationRoleUsesAssessmentAccess() {
        val input = experiment(write = true).withAssessment(
            EngineProfile("assess", "assess-model", "high", mode = "read-only"),
        )

        val evaluator = input.forRole(evaluating = true)

        assertEquals("assess", evaluator.executionProfile.engine)
        assertFalse(evaluator.writeInProject)
        assertFalse(input.assessmentWrites)
    }

    @Test
    fun evaluationRoleKeepsItsOwnWriteAccess() {
        val input = experiment().withAssessment(
            EngineProfile("assess", "assess-model", "high", mode = "workspace-write"),
        )

        assertTrue(input.forRole(evaluating = true).writeInProject)
    }

    @Test
    fun executionRoleUsesExecutionAccess() {
        val evaluator = experiment(write = true).forRole(evaluating = false)

        assertEquals("exec", evaluator.executionProfile.engine)
        assertTrue(evaluator.writeInProject)
    }

    @Test
    fun legacyJsonWithoutAssessmentSharesTheExecutionProfile() {
        val json = Json.encodeToString(experiment())

        assertFalse("\"assessment\"" in json)
        val decoded = Json.decodeFromString<Experiment>(json)
        assertNull(decoded.assessment)
        assertEquals(decoded.executionProfile, decoded.assessmentProfile)
    }

    @Test
    fun criteriaPromptInlinesTheSourceTask() {
        val prompt = experiment().copy(prompt = "Исходная задача").render(PromptStage.Criteria).text

        assertTrue("Составь критерии оценки результата" in prompt)
        assertTrue("Исходная задача" in prompt)
    }

    @Test
    fun legacyJsonWithoutRubricUsesEmptyRubric() {
        val json = Json.encodeToString(experiment())

        assertFalse("\"rubric\"" in json)
        val decoded = Json.decodeFromString<Experiment>(json)
        assertTrue(decoded.rubric.criteria.isEmpty())
        assertEquals(1, decoded.rubric.version)
        assertEquals(12, decoded.criteriaLimit)
        assertNull(decoded.criteriaAgent)
        assertEquals(decoded.generationProfile, decoded.criteriaProfile)
    }

    @Test
    fun criteriaRoleIsIndependent() {
        val input = experiment().withCriteriaProfile(EngineProfile("crit", "crit-model", "high"))

        assertEquals("crit", input.criteriaProfile.engine)
        assertEquals("exec", input.executionProfile.engine)
    }

    @Test
    fun preparationRoleIsIndependentAndLegacyUsesGenerationProfile() {
        val legacy = experiment()
        assertEquals(legacy.generationProfile, legacy.preparationProfile)

        val input = experiment().withPreparation(EngineProfile("prep", "prep-model", "high"))
        assertEquals("prep", input.preparationProfile.engine)
        assertEquals("exec", input.executionProfile.engine)
        assertEquals("prep", input.forPreparation().executionProfile.engine)
    }

    private fun experiment(write: Boolean = false): Experiment = Experiment(
        "project",
        engine = "exec",
        model = "exec-model",
        effort = "low",
        writeInProject = write,
    )
}
