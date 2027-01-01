package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class WorktreeRunTest : ExperimentFixture() {

    private fun git(path: Path, vararg args: String): String {
        val process = ProcessBuilder("git", "-C", path.toString(), "-c", "user.name=Test", "-c",
            "user.email=test@example.org", "-c", "commit.gpgSign=false", *args).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().use { it.readText().trim() }
        assertEquals(0, process.waitFor(), text)
        return text
    }

    private suspend fun SkillStore.prepare(project: Path, repeats: Int = 1): Experiment {
        git(project, "init", "-q")
        git(project, "add", "panel.kt")
        git(project, "commit", "-qm", "base")
        dispatch(SkillAction.Load)
        val input = checkNotNull(state.value.current).copy(
            runInWorktree = true, conflictPolicy = ConflictPolicy.Stop, repeats = repeats,
        )
        dispatch(SkillAction.Edit(input))
        assertTrue(checkNotNull(state.value.current).runInWorktree)
        return checkNotNull(state.value.current)
    }

    @Test
    fun repeatsUsePinnedCommitAndApplyAfterRemoval() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.prepare(project, repeats = 2)
        agent.assessmentScript = {
            """{"rows":[{"id":1,"level":3,"evidence":"checked"}],"regressions":[],"reportMarkdown":"OK"}"""
        }
        val head = git(project, "rev-parse", "HEAD")
        Files.writeString(project.resolve("local"), "unsaved")
        Files.writeString(project.resolve("panel.kt"), "staged")
        git(project, "add", "panel.kt")
        Files.writeString(project.resolve("panel.kt"), "working")
        agent.onExecution = { directory ->
            assertFalse(Files.exists(directory.resolve("local")))
            assertEquals(head, git(directory, "rev-parse", "HEAD"))
            assertEquals("initial", git(directory, "show", ":panel.kt"))
            assertTrue(Files.isDirectory(directory.resolve(".git")))
            if (agent.workers == 1) {
                git(directory, "add", "panel.kt")
                git(directory, "commit", "-qm", "isolated")
                git(project, "add", "local")
                git(project, "commit", "-qm", "parallel")
            }
        }
        store.dispatch(SkillAction.Start)
        assertNull(store.state.value.failure)
        val run = assertNotNull(store.state.value.run)
        assertEquals(2, run.completed)
        assertEquals(head, assertNotNull(run.worktree).commit)
        assertFalse(Files.exists(Path.of(checkNotNull(run.worktree).path)))
        assertEquals("working", Files.readString(project.resolve("panel.kt")))
        assertEquals("staged", git(project, "show", ":panel.kt"))
        store.dispatch(SkillAction.Reassess(run.id))
        assertNull(store.state.value.failure)
        assertEquals(4, agent.assessments)
        assertFalse(Files.exists(Path.of(checkNotNull(run.worktree).path)))
        store.dispatch(SkillAction.Apply(run.id, run.results.first().id))
        assertNull(store.state.value.failure)
        assertEquals("Keep useful actions.", Files.readString(project.resolve("AGENTS.md")))
        assertEquals("working", Files.readString(project.resolve("panel.kt")))
    }

    @Test
    fun pauseSurvivesRestartAndRestoresOnlyLinkedCheckout() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val row = assertNotNull(store.state.value.waiting, store.state.value.failure.toString())
        val path = Path.of(checkNotNull(store.state.value.run?.worktree).path)
        assertEquals("message action", Files.readString(path.resolve("panel.kt")))
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
        Files.writeString(path.resolve("panel.kt"), "manual")
        Files.writeString(project.resolve("panel.kt"), "parallel")
        git(project, "commit", "-qam", "independent")
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(row, reopened.state.value.waiting)
        val changes = assertNotNull(reopened.state.value.manualChanges)
        reopened.dispatch(Review(row.id, Review.Decision.Evaluate, confirmed = changes))
        assertNull(reopened.state.value.failure)
        assertEquals(1, agent.assessments)
        assertEquals("parallel", Files.readString(project.resolve("panel.kt")))
        assertFalse(Files.exists(path))
    }

    @Test
    fun checkoutPreferenceIsInheritedOnlyWithinTheProject() = withAssistant { connection, dao, agent, project ->
        val input = store(connection, dao, agent).prepare(project)
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        reopened.dispatch(SkillAction.Create(input.project))
        assertTrue(checkNotNull(reopened.state.value.current).runInWorktree)
        reopened.dispatch(SkillAction.Create(":unbound:"))
        assertFalse(checkNotNull(reopened.state.value.current).runInWorktree)
    }

    @Test
    fun explicitKeepPreservesWorktree() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        store.dispatch(SkillAction.Edit(input.copy(conflictPolicy = ConflictPolicy.ContinueAndKeep)))
        store.dispatch(SkillAction.Start)
        assertNull(store.state.value.failure)
        val run = assertNotNull(store.state.value.run)
        assertEquals(ConflictPolicy.ContinueAndKeep, run.inputs.conflictPolicy)
        val retained = Path.of(assertNotNull(store.state.value.retainedWorktree, store.state.value.log.toString()))
        assertEquals("message action", Files.readString(retained.resolve("panel.kt")))
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        Files.delete(retained.resolve("AGENTS.md"))
        Files.writeString(retained.resolve("panel.kt"), "initial")
        git(project, "worktree", "remove", retained.toString())
    }

    @Test
    fun conflictInSecondFileStopsTheWholeApplication() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        val card = input.hypotheses.single()
        val files = card.files + ("rules.md" to "experiment")
        store.dispatch(SkillAction.Edit(input.copy(
            conflictPolicy = ConflictPolicy.ContinueAndRestore, hypotheses = listOf(card.copy(files = files)),
        )))
        store.dispatch(SkillAction.Start)
        assertNull(store.state.value.failure)
        val run = assertNotNull(store.state.value.run)
        assertFalse(Files.exists(Path.of(checkNotNull(run.worktree).path)))
        Files.writeString(project.resolve("rules.md"), "local")
        store.dispatch(SkillAction.Apply(run.id, run.results.single().id))
        assertNotNull(store.state.value.failure)
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
        assertEquals("local", Files.readString(project.resolve("rules.md")))
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun cancellationDuringResearchCleansCheckout() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        store.dispatch(SkillAction.Edit(input.copy(sharedPreparation = true)))
        val original = git(project, "worktree", "list")
        agent.researchReply = "Research"
        agent.onResearch = {
            assertTrue(git(project, "worktree", "list").contains("heartbeat-worktree-"))
            throw CancellationException("stop")
        }
        store.dispatch(SkillAction.Start)
        assertEquals(1, agent.researches)
        assertEquals(0, agent.workers)
        assertEquals(original, git(project, "worktree", "list"))
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun missingCommitDoesNotStartInOriginalProject() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        git(project, "init", "-q")
        store.dispatch(SkillAction.Load)
        store.dispatch(SkillAction.Edit(checkNotNull(store.state.value.current).copy(runInWorktree = true)))
        store.dispatch(SkillAction.Start)
        assertNotNull(store.state.value.failure)
        assertEquals(0, agent.workers)
        assertNull(dao.guardFor(project.toString()))
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
    }

    @Test
    fun manualCommitSurvivesCleanupEvenWithCleanStatus() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        val original = git(project, "rev-parse", "HEAD")
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val row = assertNotNull(store.state.value.waiting)
        val path = Path.of(checkNotNull(store.state.value.run?.worktree).path)
        git(path, "add", ".")
        git(path, "commit", "-qm", "manual")
        store.dispatch(Review(row.id, Review.Decision.Keep))
        assertNull(store.state.value.failure)
        assertEquals(path.toString(), store.state.value.retainedWorktree)
        assertEquals("", git(path, "status", "--porcelain"))
        assertEquals(original, git(project, "rev-parse", "HEAD"))
        assertEquals("manual", git(path, "log", "-1", "--pretty=%s"))
        git(project, "worktree", "remove", path.toString())
    }

    @Test
    fun editedHypothesisUsesOriginalCheckoutAndKeepsHistory() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val old = assertNotNull(store.state.value.waiting)
        val checkout = assertNotNull(store.state.value.run?.worktree)
        store.dispatch(Review(old.id, Review.Decision.Edit))
        git(project, "commit", "--allow-empty", "-qm", "independent")
        val draft = input.hypotheses.single().asDraftIn(input).copy(prompt = "Changed prompt")
        store.dispatch(SkillAction.Commit(input.id, draft))
        assertNull(store.state.value.failure)
        val revised = assertNotNull(store.state.value.waiting)
        assertEquals(checkout, store.state.value.run?.worktree)
        assertEquals(2, dao.history(input.id).size)
        assertEquals(2, agent.workers)
        store.dispatch(Review(revised.id, Review.Decision.Skip))
        assertNull(store.state.value.failure)
        assertFalse(Files.exists(Path.of(checkout.path)))
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
    }

    @Test
    fun trialPublishesAfterUnrelatedCommitWithoutRerun() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        val input = store.prepare(project)
        agent.assistantScript = {
            if (agent.workers == 0) {
                """{"kind":"Trial","message":"Проверяю","changes":{"expected":"Проверенная цель"}}"""
            } else {
                """{"kind":"Proposal","message":"Готово","run":"Publish","applyResult":"${agent.lastExecution}"}"""
            }
        }
        store.dispatch(SkillAction.Assistant.Send(input.id, "Проверь и предложи установить правила"))
        val review = store.proposal()
        git(project, "commit", "--allow-empty", "-qm", "independent")
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        reopened.dispatch(SkillAction.Assistant.Approve(review.id))
        assertNull(reopened.state.value.assistant.error)
        val checkout = assertNotNull(dao.currentRun(input.id)?.worktree)
        assertFalse(Files.exists(Path.of(checkout.path)))
        assertEquals(1, agent.workers)
        assertEquals("Keep useful actions.", Files.readString(project.resolve("AGENTS.md")))
    }
}
