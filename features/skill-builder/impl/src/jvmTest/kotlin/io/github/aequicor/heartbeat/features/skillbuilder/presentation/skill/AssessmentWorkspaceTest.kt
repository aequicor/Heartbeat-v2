package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import java.nio.file.Files
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AssessmentWorkspaceTest : ExperimentFixture() {

    private val good = """{"rows":[{"id":1,"level":3,"evidence":"ok"}],"regressions":[]}"""

    @Test
    fun resumeSavedEvaluation() = resume(SkillAction.ResumeEvaluation)

    @Test
    fun resumeQueue() = resume(SkillAction.ResumeRun)

    private fun resume(action: SkillAction) = withAssistant(true) { connection, dao, agent, project ->
        val first = store(connection, dao, agent)
        first.dispatch(SkillAction.Load)
        val input = assertNotNull(first.state.value.current)
        first.dispatch(SkillAction.Edit(input.copy(conflictPolicy = ConflictPolicy.Stop)))
        Files.writeString(project.resolve("old.kt"), "before")
        agent.onExecution = { folder ->
            Files.writeString(folder.resolve("added.kt"), "added")
            Files.delete(folder.resolve("old.kt"))
        }
        agent.assessmentScript = { error("offline") }
        first.dispatch(SkillAction.Start)
        val failed = assertNotNull(first.state.value.run).results.single()
        assertEquals(ExecutionResult.Failure.Stage.Evaluate, failed.failure?.stage)
        assertFalse(failed.restored)
        assertTrue(failed.workspaceRestored)
        assertEquals(0, first.state.value.run?.completed)
        assertNull(dao.guardFor(project.toString()))
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertTrue(assertNotNull(reopened.state.value.run).results.single().workspaceRestored)
        assertEquals(SkillAction.ResumeEvaluation, reopened.state.value.continuation?.action)
        val observed = mutableListOf<String>()
        agent.onAssessment = { folder ->
            observed.add(listOf("AGENTS.md", "panel.kt", "added.kt", "old.kt").joinToString("|") {
                val path = folder.resolve(it)
                if (Files.exists(path)) Files.readString(path) else "absent"
            })
        }
        agent.assessmentScript = { if (it == 2) good.replace(":3,", ":null,") else good }
        reopened.dispatch(action)
        assertNull(reopened.state.value.failure, reopened.state.value.failure.toString())
        assertEquals(List(2) { "Keep useful actions.|message action|added|absent" }, observed)
        val row = assertNotNull(dao.currentRun(input.id)).results.single()
        assertTrue(row.restored)
        assertEquals(failed.id, row.id)
        assertEquals(failed.response, row.response)
        assertEquals(failed.artifacts, row.artifacts)
        assertEquals(1, agent.workers)
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        assertEquals("before", Files.readString(project.resolve("old.kt")))
        assertFalse(Files.exists(project.resolve("added.kt")))
    }

    @Test
    fun retainedCheckoutIsNotPatchedTwice() = withAssistant(true) { connection, dao, agent, project ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        agent.assessmentScript = { error("offline") }
        wizard.dispatch(SkillAction.Start)
        assertEquals("message action", Files.readString(project.resolve("panel.kt")))
        agent.onAssessment = { folder ->
            assertFalse(folder == project)
            assertEquals("message action", Files.readString(folder.resolve("panel.kt")))
            assertEquals("Keep useful actions.", Files.readString(folder.resolve("AGENTS.md")))
        }
        agent.assessmentScript = { good }
        wizard.dispatch(SkillAction.ResumeEvaluation)
        assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
        assertEquals(1, agent.workers)
        assertEquals("message action", Files.readString(project.resolve("panel.kt")))
    }

    @Test
    fun resumedEvaluationContinuesWithTheRemainingHypotheses() =
        withAssistant(true) { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            val (first, second, third) = wizard.threeHypotheses()
        agent.assessmentScript = { if (it == 2) error("offline") else good }
        wizard.dispatch(SkillAction.Start)
        val failed = assertNotNull(wizard.state.value.run).results[1]
        assertEquals(ExecutionResult.Failure.Stage.Evaluate, failed.failure?.stage)
        assertEquals(SkillAction.ResumeEvaluation, wizard.state.value.continuation?.action)
        agent.assessmentScript = { good }
        wizard.dispatch(SkillAction.ResumeEvaluation)
        assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
        val finished = assertNotNull(wizard.state.value.run)
        assertEquals(listOf(first.id, second.id, third.id), finished.results.map { it.environment })
        assertEquals(failed.id, finished.results[1].id)
        assertTrue(finished.results.all { it.restored && it.failure == null })
        assertEquals(3, agent.workers)
        assertEquals(4, agent.assessments)
        assertEquals(SkillState.Step.Comparison, wizard.state.value.step)
        assertNull(wizard.state.value.continuation)
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun failureInsideTheContinuedQueueIsRepeatedAsASeriesContinuation() =
        withAssistant(true) { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.threeHypotheses()
            agent.assessmentScript = { if (it == 2) error("offline") else good }
            wizard.dispatch(SkillAction.Start)
            assertEquals(SkillAction.ResumeEvaluation, wizard.state.value.continuation?.action)
            agent.assessmentScript = { good }
            // The third worker fails on its first read, before it saves any change to evaluate.
            agent.expectedGeneratedFile = "generated.kt" to "missing"
            wizard.dispatch(SkillAction.ResumeEvaluation)
            val failure = assertNotNull(wizard.state.value.failure)
            assertEquals(ExecutionResult.Failure.Stage.Execute, failure.stage)
            val interrupted = assertNotNull(wizard.state.value.run).results[2]
            assertFalse(interrupted.restored)
            // The evaluation is saved: the panel repeats the queue, not the finished evaluation.
            assertEquals(SkillAction.ResumeRun, wizard.state.value.retry)
            assertEquals("Продолжить серию", wizard.state.value.continuation?.label)
            agent.expectedGeneratedFile = null
            wizard.dispatch(assertNotNull(wizard.state.value.retry))
            assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
            val finished = assertNotNull(wizard.state.value.run)
            assertEquals(interrupted.id, finished.results[2].id)
            assertEquals(3, finished.completed)
            assertEquals(4, agent.workers)
            assertEquals(4, agent.assessments)
            assertNull(wizard.state.value.continuation)
            assertNull(dao.guardFor(project.toString()))
        }

    @Test
    fun workerChangesSavedBeforeAFailureInsideTheContinuedQueueAreAssessedWithoutARerun() =
        withAssistant(true) { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.threeHypotheses()
            agent.assessmentScript = { if (it == 2) error("offline") else good }
            wizard.dispatch(SkillAction.Start)
            assertEquals(SkillAction.ResumeEvaluation, wizard.state.value.continuation?.action)
            agent.assessmentScript = { good }
            agent.onExecution = { if (agent.workers == 3) error("provider down") }
            wizard.dispatch(SkillAction.ResumeEvaluation)
            assertNotNull(wizard.state.value.failure)
            // The third worker saved its patch: the queue offers to assess it, so the panel repeats that.
            assertEquals(SkillAction.ResumeEvaluation, wizard.state.value.retry)
            assertEquals("Продолжить оценку", wizard.state.value.continuation?.label)
            agent.onExecution = {}
            wizard.dispatch(SkillAction.ResumeEvaluation)
            assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
            val finished = assertNotNull(wizard.state.value.run)
            assertEquals(3, finished.completed)
            assertEquals(3, agent.workers)
            assertEquals(4, agent.assessments)
            assertEquals(SkillState.Step.Comparison, wizard.state.value.step)
            assertNull(wizard.state.value.continuation)
            assertNull(dao.guardFor(project.toString()))
        }

    /** Three ordinary hypotheses; every worker of the fixture expects the same rules file. */
    private suspend fun SkillStore.threeHypotheses(): List<Hypothesis> {
        dispatch(SkillAction.Load)
        val input = assertNotNull(state.value.current)
        val rules = mapOf("AGENTS.md" to "rule")
        val first = input.hypotheses.single().copy(files = rules)
        val second = input.newHypothesis("B").copy(files = rules, throughRepeatLimit = null)
        val third = input.newHypothesis("C").copy(files = rules, throughRepeatLimit = null)
        dispatch(SkillAction.Edit(input.copy(
            conflictPolicy = ConflictPolicy.Stop, skipBaseline = true, hypotheses = listOf(first, second, third),
        )))
        return listOf(first, second, third)
    }

    @Test
    fun fullReassessmentReplaysBaselineAndBothHarnessesSeparately() =
        withAssistant { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            val first = input.hypotheses.single().copy(files = mapOf("AGENTS.md" to "rule A"))
            val second = input.newHypothesis("B").copy(
                files = mapOf("AGENTS.md" to "rule B"), throughRepeatLimit = null,
            )
            wizard.dispatch(SkillAction.Edit(input.copy(
                conflictPolicy = ConflictPolicy.Stop, skipBaseline = false, hypotheses = listOf(first, second),
            )))
            agent.onExecution = { folder ->
                Files.writeString(folder.resolve("only-${agent.workers}.kt"), "worker ${agent.workers}")
            }
            agent.assessmentScript = { good }
            wizard.dispatch(SkillAction.Start)
            val snapshot = assertNotNull(wizard.state.value.run)
            assertEquals(3, snapshot.completed)
            val rules = mutableListOf<String?>()
            agent.onAssessment = { folder ->
                val rule = folder.resolve("AGENTS.md")
                rules += if (Files.exists(rule)) Files.readString(rule) else null
                assertFalse(folder == project)
                for (index in 1..3) assertEquals(index == rules.size, Files.exists(folder.resolve("only-$index.kt")))
            }
            wizard.dispatch(SkillAction.Reassess(snapshot.id))
            assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
            assertEquals(listOf(null, "rule A", "rule B"), rules)
            assertEquals(3, agent.workers)
            assertFalse(Files.exists(project.resolve("AGENTS.md")))
        }

    @Test
    fun conflictDoesNotRunTheEvaluatorOrOverwriteUserChanges() =
        withAssistant(true) { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            wizard.dispatch(SkillAction.Edit(input.copy(conflictPolicy = ConflictPolicy.Stop)))
            agent.assessmentScript = { error("offline") }
            wizard.dispatch(SkillAction.Start)
            val failed = assertNotNull(dao.currentRun(input.id))
            Files.writeString(project.resolve("panel.kt"), "user change")
            wizard.dispatch(SkillAction.ResumeEvaluation)
            assertNotNull(wizard.state.value.failure)
            assertEquals(failed, dao.currentRun(input.id))
            assertEquals(1, agent.assessments)
            assertEquals(1, agent.workers)
            assertEquals("user change", Files.readString(project.resolve("panel.kt")))
            assertNull(dao.guardFor(project.toString()))
        }

    @Test
    fun unconfirmedReleaseDoesNotMarkWorkspaceRestored() = withAssistant(true) { connection, dao, agent, project ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val input = assertNotNull(wizard.state.value.current)
        wizard.dispatch(SkillAction.Edit(input.copy(conflictPolicy = ConflictPolicy.Stop)))
        agent.assessmentScript = {
            agent.detached = true
            error("offline")
        }
        wizard.dispatch(SkillAction.Start)
        val failed = assertNotNull(dao.currentRun(input.id)).results.single()
        assertFalse(failed.workspaceRestored)
        assertNotNull(dao.guardFor(project.toString()))
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        val recovered = assertNotNull(dao.currentRun(input.id)).results.single()
        assertTrue(recovered.workspaceRestored)
        assertFalse(recovered.restored)
        assertNotNull(recovered.failure)
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun reassessmentKeepsScreenshotsBeforeClosingEachView() = withAssistant(true) { connection, dao, agent, project ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val input = assertNotNull(wizard.state.value.current)
        wizard.dispatch(SkillAction.Edit(input.copy(conflictPolicy = ConflictPolicy.Stop)))
        wizard.dispatch(SkillAction.Start)
        val saved = assertNotNull(wizard.state.value.run)
        val png = Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=",
        )
        var link = ""
        agent.onAssessment = { folder ->
            assertFalse(folder == project)
            val image = Files.write(folder.resolve("proof.png"), png)
            link = image.toUri().toString()
        }
        agent.assessmentScript = { good.replace("[]}", "[],\"reportMarkdown\":\"![Proof]($link)\"}") }
        wizard.dispatch(SkillAction.Reassess(saved.id))
        assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
        val images = assertNotNull(dao.reportImages(input.id, saved.results.single().id))
        assertTrue(images.getValue(link).isNotEmpty())
        assertEquals(1, agent.workers)
    }

    @Test
    fun fullReassessmentUsesEachRepeatAndCommitsOnlyTheCompleteSeries() =
        withAssistant(true) { connection, dao, agent, project ->
            val wizard = store(connection, dao, agent)
            wizard.dispatch(SkillAction.Load)
            val input = assertNotNull(wizard.state.value.current)
            wizard.dispatch(SkillAction.Edit(input.copy(conflictPolicy = ConflictPolicy.Stop, repeats = 2)))
            agent.onExecution = { folder -> Files.writeString(folder.resolve("unique.kt"), "run-${agent.workers}") }
            agent.assessmentScript = { good }
            wizard.dispatch(SkillAction.Start)
            val original = assertNotNull(wizard.state.value.run)
            assertEquals(2, original.completed)
            val seen = mutableListOf<String>()
            agent.onAssessment = { folder ->
                val added = folder.resolve("unique.kt")
                seen += if (Files.exists(added)) Files.readString(added) else "absent"
                assertFalse(Files.exists(folder.resolve("scratch/file")))
                if (folder != project) {
                    val scratch = Files.createDirectory(folder.resolve("scratch"))
                    Files.writeString(scratch.resolve("file"), "x")
                }
            }
            wizard.dispatch(SkillAction.Reassess(original.id))
            assertNull(wizard.state.value.failure, wizard.state.value.failure.toString())
            assertEquals(listOf("run-1", "run-2"), seen)
            val saved = dao.currentRun(input.id)
            agent.onAssessment = { folder ->
                if (folder != project && agent.assessments == 6) {
                    Files.writeString(folder.resolve("unique.kt"), "tampered")
                }
            }
            wizard.dispatch(SkillAction.Reassess(original.id))
            assertNotNull(wizard.state.value.failure)
            assertEquals(saved, dao.currentRun(input.id))
            assertEquals(2, agent.workers)
            assertFalse(Files.exists(project.resolve("unique.kt")))
            assertFalse(Files.exists(project.resolve("scratch")))
        }
}
