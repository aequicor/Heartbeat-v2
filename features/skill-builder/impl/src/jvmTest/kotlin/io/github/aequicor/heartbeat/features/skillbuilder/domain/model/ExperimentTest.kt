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
            hypotheses = EarlierHypothesisTemplates.Generation,
            hypothesesSystem = EarlierHypothesisTemplates.SystemPrompt,
            refinement = EarlierHypothesisTemplates.Refinement,
        )

        val prompts = Experiment("project", templates = legacy).prompts

        assertTrue("with read-only tools" in prompts.hypothesesSystem.orEmpty())
        assertEquals(current.hypotheses, prompts.hypotheses)
        assertEquals(current.refinement, prompts.refinement)
    }

    @Test
    fun customizedHypothesisPromptIsNotReplacedByDefaultMigration() {
        val current = PromptTemplates.defaults(Experiment("project"))
        val custom = current.copy(
            hypotheses = EarlierHypothesisTemplates.Generation,
            hypothesesSystem = "Мой системный промпт",
            refinement = EarlierHypothesisTemplates.Refinement,
        )

        val prompts = Experiment("project", templates = custom).prompts

        assertEquals("Мой системный промпт", prompts.hypothesesSystem)
        assertEquals(current.hypotheses, prompts.hypotheses)
    }

    @Test
    fun replacedHypothesisDefaultsUpgradeToStandardizedDescription() {
        val current = PromptTemplates.defaults(Experiment("project"))
        val replaced = current.copy(
            hypotheses = ReplacedHypothesesDefaults.Generation,
            refinement = ReplacedHypothesesDefaults.Refinement,
        )

        val prompts = Experiment("project", templates = replaced).prompts

        assertEquals(current.hypotheses, prompts.hypotheses)
        assertEquals(current.refinement, prompts.refinement)
    }

    @Test
    fun upgradesThePreviouslyDuplicatedGuidanceWithoutOverwritingEdits() {
        val old = LegacyAgentInstructions
        val current = Experiment("project").prompts
        val previous = current.copy(
            hypotheses = old.GenerationWithRepeatedRules, refinement = old.RefinementWithRepeatedRules,
        )
        val restored = Json.decodeFromString<Experiment>(
            Json.encodeToString(Experiment("project", templates = previous)),
        )
        assertEquals(current, restored.prompts)
        assertEquals(previous, restored.templates)
        val edited = previous.copy(hypotheses = previous.hypotheses + "!", refinement = previous.refinement + "!")
        assertEquals(edited, restored.copy(templates = edited).prompts)
    }

    @Test
    fun previousRefinementAndSystemDefaultsUpgradeWithoutOverwritingEdits() {
        val old = LegacyAgentInstructions
        val current = Experiment("project").prompts
        val bindings = "\n\n\${rules}\n\n\${attachments}"
        val previous = current.copy(
            hypothesesSystem = old.SystemWithoutFeedbackRule + bindings,
            refinement = old.RefinementWithNarrowestChange,
        )

        val restored = Json.decodeFromString<Experiment>(
            Json.encodeToString(Experiment("project", templates = previous)),
        )
        assertEquals(current.copy(hypothesesSystem = current.hypothesesSystem + bindings), restored.prompts)
        assertEquals(previous, restored.templates)
        val edited = previous.copy(
            hypothesesSystem = previous.hypothesesSystem + "!",
            refinement = previous.refinement + "!",
        )
        assertEquals(edited, restored.copy(templates = edited).prompts)
    }

    @Test
    fun onlyUneditedDefaultsWithFixedRussianHeadingsUpgrade() {
        val defaults = Experiment("project").prompts
        val prior = defaults.copy(hypotheses = LegacyAgentInstructions.GenerationWithRussianLabels)
        val custom = prior.copy(hypotheses = prior.hypotheses + "\nMy additional rule")
        assertEquals(defaults, Experiment("project", templates = prior).prompts)
        assertEquals(custom, Experiment("project", templates = custom).prompts)
    }

    @Test
    fun previousEnglishDefaultsUpgradeWithoutChangingCustomTextOrBindings() {
        val old = LegacyAgentInstructions
        val defaults = Experiment("project").prompts
        val bindings = "\n\n\${rules}\n\n\${attachments}"
        val previous = defaults.copy(
            hypotheses = old.GenerationWithLocalizedDescription,
            criteria = old.EnglishCriteria + bindings,
            evaluation = old.EnglishEvaluation + bindings,
        )
        val input = Experiment("project", templates = previous)
        assertEquals(
            defaults.copy(criteria = defaults.criteria + bindings, evaluation = defaults.evaluation + bindings),
            input.prompts,
        )
        val edited = previous.copy(
            hypotheses = previous.hypotheses + "!",
            criteria = previous.criteria + "!",
            evaluation = previous.evaluation + "!",
        )
        assertEquals(edited, input.copy(templates = edited).prompts)
    }

    @Test
    fun russianDefaultsUpgradeWithoutRebindingInputsOrChangingStoredTemplates() {
        val old = LegacyAgentInstructions
        val bindings = "\n\n\${rules}\n\n\${attachments}"
        val evaluator = "\n\n\${rules}\n\nЛитерал \$\${params.prompt}\n\n\${attachments}"
        val prior = PromptTemplates(
            hypotheses = old.Generation, hypothesesSystem = old.System + bindings, refinement = old.Refinement,
            criteria = old.Criteria + evaluator, preparation = old.Preparation + bindings,
            evaluation = old.Evaluation + evaluator, execution = "Старый текст исполнения",
        )
        val stored = Experiment("project", templates = prior, evaluatorRules = "Литерал \${params.prompt}")
        val reopened = Json.decodeFromString<Experiment>(Json.encodeToString(stored))
        val defaults = Experiment("project").prompts
        val updated = defaults.copy(
            hypothesesSystem = defaults.hypothesesSystem + bindings,
            criteria = defaults.criteria + evaluator,
            evaluation = defaults.evaluation + evaluator,
            preparation = defaults.preparation + bindings,
            execution = prior.execution,
        )

        assertEquals(updated, reopened.prompts)
        assertEquals(prior, reopened.templates)
        assertEquals(updated, reopened.copy(templates = updated).prompts)
        assertTrue("Литерал \${params.prompt}" in reopened.render(PromptStage.Criteria).body)
    }

    @Test
    fun eachCustomizedPartSurvivesWhileUntouchedDefaultsUpgrade() {
        val old = LegacyAgentInstructions
        val custom = PromptTemplates(
            hypotheses = old.Generation + " ", hypothesesSystem = old.System + "!",
            refinement = old.Refinement + "!", criteria = old.Criteria + "\n\nМои правила",
            preparation = old.Preparation + " ", evaluation = old.Evaluation + "\n", execution = "",
        )
        val input = Experiment("project", templates = custom, rules = "Новые правила")
        assertEquals(custom, input.prompts)
        val mixed = custom.copy(criteria = old.Criteria, hypothesesSystem = old.System)
        val unbound = Experiment("project").prompts
        assertEquals(
            custom.copy(criteria = unbound.criteria, hypothesesSystem = unbound.hypothesesSystem),
            input.copy(templates = mixed).prompts,
        )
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

        assertTrue("independent rubric" in prompt)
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
