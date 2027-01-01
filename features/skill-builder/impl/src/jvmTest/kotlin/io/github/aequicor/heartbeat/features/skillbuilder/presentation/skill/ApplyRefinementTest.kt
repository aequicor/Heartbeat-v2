package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.saveVersion
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

internal class ApplyRefinementTest : ExperimentFixture() {

    @Test
    fun applyIntermediateResultAfterTwoAutomaticRefinements() = applyAfterRefinement(false)

    @Test
    fun preserveBothFilesOnConflict() = applyAfterRefinement(true)

    private fun applyAfterRefinement(conflict: Boolean) = withAssistant(true) { connection, dao, agent, project ->
        val input = dao.list().single()
        val card = input.hypotheses.single().copy(version = 2, throughRepeatLimit = 2)
        var current = input.copy(revision = input.revision + 1, hypotheses = listOf(card), runInWorktree = true)
        dao.save(current)
        val frozen = current.copy(quickHypothesisId = card.id)
        val snapshot = ExecutionSnapshot(frozen, "view:worktree:example")
        dao.begin(snapshot, project.toString(), "journal")
        for (version in 2..4) {
            val variant = if (version == 2) card else card.copy(
                version = version, refinedAfter = version - 1, parentVersion = version - 1,
                files = mapOf("AGENTS.md" to "version $version", "guide.md" to "content $version"),
            )
            val row = ExecutionResult(
                "row$version", card.id, version - 1, variant = variant,
                artifacts = ExecutionResult.Artifacts(configurationBefore = variant.files.mapValues { null }),
            )
            if (version == 2) dao.start(snapshot.id, row) else {
                current = current.saveVersion(variant).copy(
                    revision = current.revision + 1, resumeSnapshotId = snapshot.id,
                )
                dao.saveRefinement(current, snapshot.id, row)
            }
            dao.record(row)
            dao.verified(row.id)
        }
        dao.release(snapshot.id)
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        if (conflict) Files.writeString(project.resolve("guide.md"), "manual")
        reopened.dispatch(SkillAction.Apply(snapshot.id, "row3"))
        if (conflict) {
            assertNotNull(reopened.state.value.failure)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
            assertEquals("manual", Files.readString(project.resolve("guide.md")))
            assertNull(dao.guardFor(project.toString()))
            return@withAssistant
        }
        assertNull(reopened.state.value.failure)
        assertEquals("version 3", Files.readString(project.resolve("AGENTS.md")))
        assertEquals(4, dao.list().single().hypotheses.single().version)
        assertEquals(listOf("row3"), dao.currentRun(input.id)?.appliedResults)
        assertEquals(0, agent.workers)
    }
}
