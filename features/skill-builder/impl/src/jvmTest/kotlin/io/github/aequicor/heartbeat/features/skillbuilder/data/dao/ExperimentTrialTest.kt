package io.github.aequicor.heartbeat.features.skillbuilder.data.dao

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.ProjectSettingsDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.WorkspaceDataSourceImpl
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.ApplyInteractor
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.completeTrial
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forEditing
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class ExperimentTrialTest {

    private val testThreads = SkillTestDispatchers()

    private val original = Experiment("project", id = "experiment", prompt = "original")
    private val candidate = original.copy(prompt = "proposed")
    private val folder = "project-root"

    @Test
    fun trialAndChatSurviveRestartWithoutReplacingPublishedEvidence() = withDatabase { directory ->
        val old = ExecutionSnapshot(original, "before")
        val proposal = ExecutionSnapshot(candidate, "after")
        open(directory) {
            save(original)
            begin(old, folder, "old")
            evaluate(old, "old")
            release(old.id)
            saveAssistant(original.id, "pending")
            beginTrial(proposal, folder, "new")
            assertEquals(old.id, currentRun(original.id)?.id)
            assertFailsWith<IllegalStateException> { discardTrial(proposal.id) }
            evaluate(proposal, "new")
            release(proposal.id)
        }
        open(directory) {
            assertEquals(original, list().single())
            assertEquals("pending", readAssistant(original.id))
            assertNull(readAssistant("unrelated"))
            assertEquals(old.id, currentRun(original.id)?.id)
            assertEquals("new", trial(proposal.id)?.results?.single()?.id)
            assertEquals(mapOf("image" to "old"), reportImages(original.id, "old"))
            assertEquals(mapOf("image" to "new"), reportImages(original.id, "new"))
            discardTrial(proposal.id)
            discardTrial(proposal.id)
            discardTrial(old.id)
            assertNull(snapshot(proposal.id))
            assertNull(reportImages(original.id, "new"))
            assertEquals(mapOf("image" to "old"), reportImages(original.id, "old"))
            assertEquals(old.id, currentRun(original.id)?.id)
            assertEquals(original, list().single())
        }
    }

    @Test
    fun assistantProfileSurvivesRestartWithoutInvalidatingReportsOrOverwritingDrafts() = withDatabase { directory ->
        val source = original.copy(generation = EngineProfile("writer", model = "original-model"))
        val profile = EngineProfile("chat", model = "chat-model", options = mapOf("style" to "brief"))
        val previous = ExecutionSnapshot(source, "before")
        val proposal = ExecutionSnapshot(source.copy(prompt = "proposed"), "preview")
        val draft = Hypothesis("A", "pending edit")
        val edited = source.copy(drafts = mapOf(draft.id to draft))
        open(directory) {
            save(source)
            begin(previous, folder, "old")
            evaluate(previous, "old")
            release(previous.id)
            beginTrial(proposal, folder, "preview")
            evaluate(proposal, "preview")
            release(proposal.id)
            saveAssistant(source.id, "pending chat")
            val before = list().single()
            assertNull(before.assistant)
            assertEquals(before.generationProfile, before.assistantProfile)
            saveDrafts(edited)
            saveAssistantProfile(before, profile)
            assertFailsWith<IllegalStateException> { saveAssistantProfile(before, EngineProfile("stale")) }
            val wrongRevision = before.copy(revision = before.revision + 1, assistant = profile)
            assertFailsWith<IllegalStateException> { saveAssistantProfile(wrongRevision, EngineProfile("other")) }
        }
        open(directory) {
            val loaded = list().single()
            assertEquals(edited.copy(assistant = profile), loaded)
            assertEquals(profile, loaded.assistantProfile)
            assertEquals("pending chat", readAssistant(loaded.id))
            val published = assertNotNull(currentRun(loaded.id))
            assertEquals(previous.id, published.id)
            assertEquals(previous.inputs.revision, loaded.revision)
            assertTrue(published.inputs.sameInputs(loaded))
            assertEquals(mapOf("image" to "old"), reportImages(loaded.id, "old"))
            assertEquals("preview", trial(proposal.id)?.results?.single()?.id)
            assertEquals(mapOf("image" to "preview"), reportImages(loaded.id, "preview"))
        }
    }

    @Test
    fun legacyRefinementsAreAvailableAfterReopenAndCriteriaReset() = withDatabase { directory ->
        val first = Hypothesis("A", "first", throughRepeatLimit = 1)
        val second = first.copy(version = 2, prompt = "second", parentVersion = 1)
        val input = original.copy(hypotheses = listOf(first), skipBaseline = true)
        val run = ExecutionSnapshot(input, "hash", usesVariantPrompt = true)
        open(directory) {
            save(input)
            begin(run, folder, "legacy")
            evaluate(run, "first", first)
            evaluate(run, "second", second, number = 2)
            release(run.id)
        }
        open(directory) {
            val loaded = list().single()
            assertEquals(first, loaded.hypotheses.single())
            assertEquals(listOf(second), loaded.versionHistory[first.id])
            val criterion = Criterion(title = "new criterion")
            save(loaded.copy(revision = 1, rubric = Rubric(listOf(criterion))))
            assertNull(currentRun(input.id))
            assertEquals(listOf(second), list().single().versionHistory[first.id])
        }
    }

    @Test
    fun promotionRetainsEveryReviewedRepeatAndReEnablesOneTimeSkips() = withDatabase { directory ->
        val card = Hypothesis("A", "first", throughRepeatLimit = 1)
        val skipped = Hypothesis("B", "skip", selected = false)
        val input = candidate.copy(hypotheses = listOf(card, skipped), skipBaseline = true)
        val series = ExecutionSnapshot(input, "hash", usesVariantPrompt = true)
        val saved = input.copy(revision = 1, hypotheses = listOf(card, skipped.copy(selected = true)))
        open(directory) {
            save(original)
            beginTrial(series, folder, "provisional")
            evaluate(series, "first", card)
            assertFalse(assertNotNull(trial(series.id)).completeTrial())
            evaluate(series, "second", card.copy(version = 2, prompt = "second"), number = 2)
            release(series.id)
            val reviewed = assertNotNull(trial(series.id))
            assertTrue(reviewed.completeTrial())
            assertFailsWith<IllegalStateException> { publishTrial(saved.copy(prompt = "changed"), reviewed) }
            assertFailsWith<IllegalStateException> { publishTrial(saved, reviewed.copy(fingerprint = "changed")) }
            val deselected = saved.copy(hypotheses = listOf(card.copy(selected = false), skipped))
            assertFailsWith<IllegalStateException> { publishTrial(deselected, reviewed) }
            assertNull(currentRun(input.id))
            publishTrial(saved, reviewed)
            assertFailsWith<IllegalStateException> { publishTrial(saved, reviewed) }
        }
        open(directory) {
            val reopened = list().single()
            assertEquals(saved.copy(
                hypotheses = listOf(card.copy(version = 2, prompt = "second"), skipped.copy(selected = true)),
                versionHistory = mapOf(card.id to listOf(card)),
            ), reopened)
            assertNull(trial(series.id))
            val published = assertNotNull(currentRun(input.id))
            assertEquals(series.id, published.id)
            assertEquals(1L, published.inputs.revision)
            assertTrue(published.inputs.sameInputs(saved))
            assertEquals(saved, published.inputs.forEditing())
            assertEquals(listOf(card), published.inputs.selected)
            assertEquals(listOf(1, 2), published.results.map { result -> result.variant?.version })
            assertEquals(mapOf("image" to "second"), reportImages(original.id, "second"))
            assertTrue(published.completeTrial())
        }
    }

    @Test
    fun replacementAndConcurrentEditsInvalidateOnlyTheTrial() = withDatabase { directory ->
        val old = ExecutionSnapshot(original, "old")
        val first = ExecutionSnapshot(candidate.copy(repeats = 2), "first")
        val second = ExecutionSnapshot(candidate, "second")
        open(directory) {
            save(original)
            begin(old, folder, "old")
            release(old.id)
            beginTrial(first, folder, "first")
            evaluate(first, "first")
            release(first.id)
            val incomplete = assertNotNull(trial(first.id))
            assertFailsWith<IllegalStateException> { publishTrial(first.inputs.copy(revision = 1), incomplete) }
            beginTrial(second, folder, "second")
            assertNull(trial(first.id))
            evaluate(second, "second")
            release(second.id)
            val pending = assertNotNull(trial(second.id))
            save(original.copy(revision = 1, prompt = "manual edit"))
            assertFailsWith<IllegalStateException> { publishTrial(candidate.copy(revision = 1), pending) }
            assertNull(snapshot(second.id))
            assertEquals(old.id, currentRun(original.id)?.id)
            assertEquals("manual edit", list().single().prompt)
        }
    }

    @Test
    fun changedPublishedSeriesInvalidatesTrialEvenWhenInputRevisionDidNotAdvance() = withDatabase { directory ->
        val first = ExecutionSnapshot(original, "first")
        val proposal = ExecutionSnapshot(candidate, "proposal")
        val other = ExecutionSnapshot(original, "other")
        open(directory) {
            save(original)
            begin(first, folder, "first")
            release(first.id)
            beginTrial(proposal, folder, "trial")
            evaluate(proposal, "trial-result")
            release(proposal.id)
            val reviewed = assertNotNull(trial(proposal.id))
            assertFailsWith<IllegalStateException> { save(candidate) }
            assertEquals(reviewed, trial(proposal.id))
            begin(other, folder, "other")
            evaluate(other, "other-result")
            release(other.id)
            assertFailsWith<IllegalStateException> { publishTrial(candidate.copy(revision = 1), reviewed) }
            assertEquals(original, list().single())
            assertEquals(other.id, currentRun(original.id)?.id)
            assertEquals(mapOf("image" to "other-result"), reportImages(original.id, "other-result"))
            discardTrial(proposal.id)
            assertNull(snapshot(proposal.id))
            assertEquals(other.id, currentRun(original.id)?.id)
        }
    }

    @Test
    fun trialRestoresEveryRepeatIncludingTheLastEvenWhenNormalRunsKeepFiles() = withDatabase { directory ->
        val project = Files.createDirectory(directory.resolve("project"))
        val path = project.toString()
        val rules = project.resolve("AGENTS.md")
        val code = project.resolve("main.kt")
        val created = project.resolve("added.kt")
        Files.writeString(rules, "before")
        Files.writeString(code, "unsaved user work")
        val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
        val input = candidate.copy(conflictPolicy = ConflictPolicy.ContinueAndKeep, repeats = 2)
        val run = ExecutionSnapshot(input, workspace.fingerprint(path))
        val journal = workspace.temporary(path)
        try {
            workspace.exclusive(journal, path, run.fingerprint, "run") {
                workspace.prepare(journal, path, run.fingerprint, transactional = true, keep = false)
                repeat(run.planned) {
                    workspace.variant(journal, mapOf("AGENTS.md" to "proposed"))
                    Files.writeString(code, "execution")
                    Files.writeString(created, "new")
                    workspace.recover(journal, path, run.fingerprint, applied = false)
                    assertEquals("before", Files.readString(rules))
                    assertEquals("unsaved user work", Files.readString(code))
                    assertFalse(Files.exists(created))
                }
                workspace.recover(journal, path, run.fingerprint, applied = false)
                assertEquals(run.fingerprint, workspace.fingerprint(path))
            }
        } finally {
            workspace.clean(journal)
        }
    }

    @Test
    fun fileJournalRollsBackFailedPublicationAndKeepsCommittedChangesAfterRestart() = withDatabase { directory ->
        val project = createProject(directory)
        val path = project.toString()
        val file = project.resolve("AGENTS.md")
        val workspace = WorkspaceDataSourceImpl(testThreads.io, ProjectSettingsDataSourceImpl(testThreads.io))
        val fingerprint = workspace.fingerprint(path)
        val card = Hypothesis("A", "prompt", files = mapOf("AGENTS.md" to "after"))
        val input = candidate.copy(skipBaseline = true, hypotheses = listOf(card))
        val old = ExecutionSnapshot(original, fingerprint)
        val proposal = ExecutionSnapshot(input, fingerprint)
        val journal = workspace.temporary(path)
        val saved = input.copy(revision = 1)
        try {
            open(directory) { connection ->
                val reviewed = stageTrial(old, proposal, card, path)
                val result = reviewed.results.single()
                assertFailsWith<IllegalStateException> { publishTrial(saved, reviewed, result) }
                workspace.exclusive(journal, path, fingerprint, "apply") {
                    acquireTrialApplication(path, reviewed, card.id, journal)
                    ApplyInteractor(workspace).confirm(journal, path, reviewed, result).getOrThrow()
                    assertEquals("after", Files.readString(file))
                    // Fail after the experiment and application receipt were written inside the transaction.
                    connection.driver.execute(null, """
                        CREATE TRIGGER fail_promotion BEFORE DELETE ON skill_trial
                        BEGIN SELECT RAISE(ABORT, 'interrupted promotion'); END
                    """.trimIndent(), 0).value
                    assertFails { publishTrial(saved, reviewed, result) }
                    connection.driver.execute(null, "DROP TRIGGER fail_promotion", 0).value
                    assertEquals(original, list().single())
                    assertEquals(old.id, currentRun(original.id)?.id)
                    assertEquals(reviewed, trial(proposal.id))
                    workspace.recover(journal, path, fingerprint, applied = false)
                    release(proposal.id)
                    assertEquals("before", Files.readString(file))
                }
                workspace.exclusive(journal, path, fingerprint, "apply") {
                    acquireTrialApplication(path, reviewed, card.id, journal)
                    ApplyInteractor(workspace).confirm(journal, path, reviewed, result).getOrThrow()
                    publishTrial(saved, reviewed, result)
                }
            }
            open(directory) {
                val guard = assertNotNull(guardFor(path))
                val published = assertNotNull(snapshot(guard.snapshot))
                assertEquals("apply:${card.id}", guard.operation)
                assertEquals(listOf("result"), published.appliedResults)
                assertEquals(listOf(card.id), published.applied)
                workspace.exclusive(journal, path, "", null) {
                    workspace.recover(journal, path, fingerprint, applied = card.id in published.applied)
                    release(published.id)
                }
                assertNull(guardFor(path))
                assertEquals("after", Files.readString(file))
                assertEquals(saved, list().single())
                assertEquals(listOf(published.id, old.id), history(original.id).map { run -> run.id })
                assertEquals(published, currentRun(input.id))
            }
        } finally {
            workspace.clean(journal)
        }
    }

    private suspend fun ExperimentDao.stageTrial(
        old: ExecutionSnapshot,
        proposal: ExecutionSnapshot,
        card: Hypothesis,
        path: String,
    ): ExecutionSnapshot {
        save(original)
        begin(old, path, "old")
        release(old.id)
        beginTrial(proposal, path, "provisional")
        evaluate(proposal, "result", card)
        release(proposal.id)
        return assertNotNull(trial(proposal.id))
    }

    private fun createProject(directory: Path): Path {
        val project = Files.createDirectory(directory.resolve("project"))
        val file = project.resolve("AGENTS.md")
        Files.writeString(file, "before")
        Files.createDirectories(project.resolve(".heartbeat/pub"))
        Files.writeString(project.resolve(".heartbeat/pub/skill-builder.json"), """{"snapshotExcludes":["out"]}""")
        Files.createDirectories(project.resolve("out"))
        Files.writeString(project.resolve("out/cache"), "ignored")
        return project
    }

    private suspend fun ExperimentDao.evaluate(
        series: ExecutionSnapshot,
        id: String,
        card: Hypothesis? = null,
        number: Int = 1,
    ) {
        val row = ExecutionResult(
            id, card?.id ?: "baseline", number, variant = card,
            artifacts = ExecutionResult.Artifacts(configurationBefore = mapOf("AGENTS.md" to "before")),
        )
        start(series.id, row)
        access { bindSession(id, series.inputs.id, series.id, id, "Оценка") }
        record(row.copy(reportMarkdown = "report"), artifacts = mapOf("image" to id))
        access {
            sessionClosed(id)
            confirmClose(id)
        }
        verified(id)
    }

    private fun withDatabase(block: suspend (Path) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("heartbeat-trial-").toRealPath()
        try {
            block(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private suspend fun open(directory: Path, block: suspend ExperimentDao.(DatabaseConnection) -> Unit) {
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(directory.toString()).create("trial.db", HeartbeatDatabase.Schema)
        }
        try {
            ExperimentDao(connection, testThreads.io, { _, _, files -> files }, { it }).block(connection)
        } finally {
            connection.driver.close()
        }
    }
}
