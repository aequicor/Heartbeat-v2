package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentInstructions
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

internal class GeneratedFilesRunTest : ExperimentFixture() {

    @Test
    fun standaloneGeneratedSkillRunsAfterReopeningWithoutProjectRules() {
        val skill = """
            ---
            name: reference-fidelity-loop
            description: Compare an interface with the provided reference.
            ---

            Measure the rendered layout and correct visible differences.
        """.trimIndent()
        runWithGeneratedFile("skills/reference-fidelity-loop/SKILL.md", skill)
    }

    @Test
    fun skillWithCommandExamplesOrWithoutFrontMatterRunsAfterReopening() {
        val path = ".agents/skills/commit-review/SKILL.md"
        runWithGeneratedFile(path, """
            ---
            name: commit-review
            description: Perform a review for requests like "do code review. commit: <sha>".
            ---
            Review the requested change.
        """.trimIndent())
        runWithGeneratedFile(path, "# Review\n\nCheck commit <sha>.")
    }

    @Test
    fun nestedProjectSkillRunsAfterReopening() {
        val skill = """
            ---
            name: compose-code-review
            description: Check Compose code during review.
            ---

            Verify state reads during composition.
        """.trimIndent()
        val helper = ".agents/skills/compose-code-review/scripts/check.sh"
        runWithGeneratedFile(
            ".agents/skills/compose-code-review/SKILL.md", "$skill See scripts/check.sh.",
            mapOf(helper to "echo check"),
        )
    }

    @Test
    fun reviewerCanReferenceAnExternalSkillAndExampleMaterialsAfterReopening() {
        val url = "https://developer.android.com/agents/skills/jetpack-compose/jetpack-compose-performance/skill"
        runWithGeneratedFile(
            ".agents/skills/review-fix/agents/reviewer.md",
            "Use [Compose performance]($url). Compare clipboard-1.png with [the report](reports/review.md).",
            instructions = AgentInstructions(hypotheses = "For clipboard-1.png, consider the official skill at $url"),
        )
    }

    @Test
    fun supportingFilesDoNotNeedSkillMetadata() {
        runWithGeneratedFile(".agents/skills/compose-code-review/scripts/check.sh", "echo check")
    }

    @Test
    fun longGeneratedProjectRulesCanRunAfterReopeningTheExperiment() {
        val addition = (1..12).joinToString("\n") {
            "Step $it. Compare the visible control with its reference and correct any mismatch."
        }
        runWithGeneratedFile("AGENTS.md", addition)
    }

    private fun runWithGeneratedFile(
        path: String,
        content: String,
        extra: Map<String, String> = mapOf(),
        instructions: AgentInstructions = AgentInstructions(),
    ) =
        withAssistant { connection, dao, agent, project ->
            val files = extra + (path to content)
            agent.generationBatch = """
                [{"name":"Layout","prompt":"$original","files":${Json.encodeToString(files)}}]
            """.trimIndent()
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            wizard.dispatch(SkillAction.Edit(input.copy(
                instructions = instructions,
                throughHypothesesEnabled = false, repeats = 1, conflictPolicy = ConflictPolicy.ContinueAndRestore,
            )))
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val saved = dao.list().single().hypotheses.single()
            assertTrue(saved.generatedByAgent)
            assertEquals<Map<String, String?>>(files, saved.files)
            files.keys.forEach { assertFalse(Files.exists(project.resolve(it))) }

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            agent.firstRunHasRules = path == "AGENTS.md"
            agent.expectedGeneratedFile = path to content
            reopened.dispatch(SkillAction.Start)
            assertNull(reopened.state.value.failure)
            val run = assertNotNull(reopened.state.value.run)
            assertEquals(1, run.completed)
            assertEquals(saved.files, run.inputs.selected.single().files)
            assertEquals(1, agent.workers)
            files.keys.forEach { assertFalse(Files.exists(project.resolve(it))) }
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertNull(dao.guardFor(project.toString()))
        }
}
