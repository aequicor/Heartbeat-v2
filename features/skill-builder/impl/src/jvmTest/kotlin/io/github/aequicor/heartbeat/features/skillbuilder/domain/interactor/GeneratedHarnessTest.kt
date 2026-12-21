package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GeneratedHarnessTest {

    private val harness = GeneratedHarness(Experiment("demo", prompt = "Task"), ::validateGeneratedSkill)
    private val draft = Hypothesis("Decisions", "Task", generatedByAgent = true)
    private val path = "skills/record-decisions/SKILL.md"
    private val rule = "When extracting decisions, read $path."
    private val skill = document("description: Extract decisions from meeting transcripts.")

    @Test
    fun longAdditionsSurvivePreparationAndRefinementWithoutAnExtraSkill() {
        val original = "Existing project rule.\r\n".repeat(40)
        val before = mapOf("AGENTS.md" to original)
        for (addition in listOf("x".repeat(601), List(7) { "Step $it" }.joinToString("\n"))) {
            val variant = draft.copy(files = mapOf("AGENTS.md" to addition))
            val prepared = harness.prepare(variant, before)
            val appended = original + "\r\n" + addition.replace("\n", "\r\n")
            assertEquals(mapOf<String, String?>("AGENTS.md" to appended), prepared.files)
            assertEquals(variant, harness.forRefinement(prepared, original))
            harness.checkSaved(prepared, before)
            assertEquals(variant, harness.prepare(variant, mapOf()))
            harness.checkSaved(variant, mapOf())
        }
    }

    @Test
    fun aProposedSkillKeepsItsConditionalRouteAfterTheExistingRules() {
        val original = "Existing project rule.\r\n".repeat(40)
        val before = mapOf("AGENTS.md" to original)
        val change = draft.copy(files = mapOf("AGENTS.md" to rule, path to skill))
        val prepared = harness.prepare(change, before)
        assertEquals("$original\r\n$rule", prepared.files["AGENTS.md"])
        assertEquals(change, harness.forRefinement(prepared, original))
        harness.checkSaved(prepared, before)
    }

    @Test
    fun skillsCanShareOneInstructionOrHaveNoReferenceAtAll() {
        val first = "skills/reference-fidelity-loop/SKILL.md"
        val second = "skills/reference-acceptance-checks/SKILL.md"
        val files = mapOf(
            first to skill.replace("record-decisions", "reference-fidelity-loop"),
            second to skill.replace("record-decisions", "reference-acceptance-checks"),
        )
        for (guidance in listOf(
            null, "Keep project instructions intact.", "Для задач с референсом читай $first.",
            "Before choosing tokens or editing Compose UI from a reference, read $first and $second.",
            "Проверка интерфейса:\n- [Сравнение]($first)\n- [Проверка]($second)",
        )) {
            val contents = if (guidance == null) files else files + ("AGENTS.md" to guidance)
            val variant = draft.copy(files = contents)
            assertEquals(variant, harness.prepare(variant, mapOf()))
            harness.checkSaved(variant, mapOf())
        }
    }

    @Test
    fun anExistingProjectReferenceDoesNotNeedToBeRepeated() {
        val before = mapOf("AGENTS.md" to "When extracting decisions, read [the guide]($path).")
        val variant = draft.copy(files = mapOf(path to skill))
        assertEquals(variant, harness.prepare(variant, before))
        harness.checkSaved(variant, before)
        val removed = variant.copy(files = variant.files + ("AGENTS.md" to null))
        harness.checkSaved(removed, before)
    }

    @Test
    fun linksAndExampleNamesSurviveRefinementAndReopening() {
        val before = mapOf("AGENTS.md" to "Project rules.")
        val references = "See [guide](https://example.org/guide) and [notes](../docs/notes.md) for sample.png."
        val variant = draft.copy(files = mapOf("AGENTS.md" to references, path to "$skill\n\n$references"))
        val prepared = harness.prepare(variant, before)
        assertEquals(variant, harness.forRefinement(prepared, before.getValue("AGENTS.md")))
        harness.checkSaved(prepared, before)
    }

    @Test
    fun anExistingSkillCanBeExtendedWithoutReplacingProjectInstructions() {
        val before = mapOf(path to skill)
        val extension = "$skill\n\nVerify each quotation against the transcript."
        val revised = draft.copy(files = mapOf(path to extension))
        assertEquals(revised, harness.prepare(revised, before))
        val overwrite = draft.copy(files = mapOf(path to skill.replace("Extract", "Ignore")))
        assertFailsWith<IllegalArgumentException> { harness.prepare(overwrite, before) }
    }

    @Test
    fun malformedOrUnfinishedSkillsFailAtGenerationAndWhenReopened() {
        val invalid = listOf(
            document("description: Extract decisions: use for meetings."),
            document("description: [Decisions, Meetings]"),
            document("description: false"),
            document("description: ''"),
            document("description: First\ndescription: Second"),
            document("description: Meetings\nnotes: unexpected"),
            document("description: '[TODO: Describe the trigger]'"),
            skill.replace("record-decisions", "other-name"),
            "$skill\n\n[TODO: Add the evidence check.]",
        )
        for (text in invalid) rejectNew(mapOf("AGENTS.md" to rule, path to text))
    }

    @Test
    fun structuredMetadataAndFencedExamplesSurviveValidationIntact() {
        val header = """
            description: >-
              Extract decisions from transcripts
              when the user requests meeting minutes.
            metadata:
              short-description: "Meeting notes: decisions"
        """.trimIndent()
        val content = document(header) + "\n\n~~~text\n[TODO: Illustrative placeholder]\n~~~"
        val variant = draft.copy(files = mapOf("AGENTS.md" to rule, path to content))
        assertEquals(variant, harness.prepare(variant, mapOf()))
        harness.checkSaved(variant, mapOf())
        rejectNew(variant.files + (path to "$content\n[TODO: Outside the example]"))
    }

    private fun rejectNew(files: Map<String, String?>) {
        val variant = draft.copy(files = files)
        assertFailsWith<IllegalArgumentException>("prepare: $files") {
            harness.prepare(variant, mapOf())
        }
        assertFailsWith<IllegalArgumentException>("checkSaved: $files") {
            harness.checkSaved(variant, mapOf())
        }
    }

    private fun document(fields: String): String =
        "---\nname: record-decisions\n$fields\n---\n\nQuote the statement adopting each decision."
}
