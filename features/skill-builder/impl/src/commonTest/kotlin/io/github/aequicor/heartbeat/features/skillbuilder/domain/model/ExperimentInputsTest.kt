package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class ExperimentInputsTest {

    @Test
    fun inputsChangedSinceGenerationTracksParametersStepFields() {
        val hypothesis = Hypothesis("Гипотеза", "Задача")
        val base = generated(Experiment("project", prompt = "Задача", hypotheses = listOf(hypothesis)))
        assertFalse(base.inputsChangedSinceGeneration)

        val changes = listOf(
            base.copy(prompt = "Другая задача"),
            base.copy(expected = "Ожидание"),
            base.copy(instructions = AgentInstructions(hypotheses = "Пример")),
            base.copy(limit = 4),
            base.copy(criteriaLimit = 5),
            base.copy(repeats = 2),
            base.copy(skipBaseline = true),
            base.copy(conflictPolicy = ConflictPolicy.ContinueAndKeep),
            base.copy(throughHypothesesEnabled = false),
            base.copy(throughRepeatLimit = 3),
            base.copy(transferId = "other", transferRevision = 1),
            base.copy(writeInProject = true),
            base.copy(engine = "other"),
            base.copy(model = "other-model"),
            base.copy(effort = "high"),
            base.copy(executionMode = "workspace-write"),
            base.copy(executionOptions = mapOf("sandbox" to "off")),
            base.copy(generation = EngineProfile("other")),
            base.copy(criteriaAgent = EngineProfile("other")),
            base.copy(preparation = EngineProfile("other")),
            base.copy(assessment = EngineProfile("other")),
            base.copy(templates = PromptTemplates("Гипотезы", "Критерии", "Исполнение", "Оценка")),
            base.copy(promptDetails = Experiment.Details(attachments = mapOf("task.txt" to "Текст"))),
            base.copy(expectedDetails = Experiment.Details(attachments = mapOf("expected.txt" to "Текст"))),
            base.copy(hypothesisDetails = Experiment.Details(attachments = mapOf("note.txt" to "Текст"))),
            base.copy(preparationDetails = Experiment.Details(attachments = mapOf("paths.txt" to "build"))),
            base.copy(promptDetails = Experiment.Details(
                files = listOf(
                    PromptAttachment("f", "reference.png", managedPath = "skill-builder/p/f/attachment.png"),
                ),
            )),
        )
        changes.forEach { assertTrue(it.inputsChangedSinceGeneration, it.toString()) }
    }

    @Test
    fun inputsChangedSinceGenerationIgnoresUnrelatedEditsAndSnapshots() {
        val hypothesis = Hypothesis("Гипотеза", "Задача")
        val base = generated(Experiment("project", prompt = "Задача", hypotheses = listOf(hypothesis)))
        assertFalse(base.copy(name = "Другое имя", rubric = Rubric()).inputsChangedSinceGeneration)
        assertFalse(base.copy(hypotheses = listOf(hypothesis.copy(selected = false))).inputsChangedSinceGeneration)
        assertFalse(base.copy(hypotheses = listOf()).inputsChangedSinceGeneration)
        assertFalse(base.copy(generationInputs = null).inputsChangedSinceGeneration)
        assertNull(base.forSnapshot().generationInputs)
        assertEquals(
            Experiment("project", promptDetails = Experiment.Details(mapOf("a" to "1", "b" to "2"))).inputFingerprint(),
            Experiment("project", promptDetails = Experiment.Details(mapOf("b" to "2", "a" to "1"))).inputFingerprint(),
        )
    }

    @Test
    fun retiredExamplesStillDecodeAndKeepTheirFingerprints() {
        val stored = """{"project":"p","prompt":"Задача","examples":"Пример"}"""
        val decoded = Json.decodeFromString<Experiment>(stored)
        assertEquals(Experiment("p", id = decoded.id, prompt = "Задача", legacyExamples = "Пример"), decoded)
        assertNotEquals(decoded.copy(legacyExamples = "").inputFingerprint(), decoded.inputFingerprint())
        // Instructions join the fingerprint only once an agent has text.
        assertEquals(decoded.inputFingerprint(), decoded.copy(instructions = AgentInstructions(" ")).inputFingerprint())
        val changed = decoded.copy(instructions = AgentInstructions(criteria = "Проверь сборку"))
        assertNotEquals(decoded.inputFingerprint(), changed.inputFingerprint())
    }

    @Test
    fun hypothesesTrackTheProfileThatActuallyGeneratedThem() {
        val profile = EngineProfile("local", model = "current")
        val pending = Experiment("project", generation = profile.copy(model = "proposed"))
        val saved = pending.withGeneratedHypotheses(listOf(Hypothesis("Вариант", "Задача")), profile)
        assertTrue(saved.inputsChangedSinceGeneration)
        assertFalse(saved.copy(generation = profile).inputsChangedSinceGeneration)
        assertNull(saved.withGeneratedHypotheses(listOf()).generationInputs)
    }

    private fun generated(experiment: Experiment): Experiment =
        experiment.withGeneratedHypotheses(experiment.hypotheses)
}
