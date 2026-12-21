package io.github.aequicor.heartbeat.features.skillbuilder.data.dao

import io.github.aequicor.heartbeat.core.database.DatabaseConnection
import io.github.aequicor.heartbeat.core.database.JvmSqlDriverFactory
import io.github.aequicor.heartbeat.features.skillbuilder.db.HeartbeatDatabase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Gate
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.nextCheckpoint
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import io.github.aequicor.heartbeat.features.skillbuilder.SkillTestDispatchers
import kotlinx.coroutines.runBlocking

class ExperimentRecoveryTest {

    private val testThreads = SkillTestDispatchers()

    private val first = Hypothesis("original", "task", throughRepeatLimit = 1)
    private val input = Experiment("project", prompt = "task", hypotheses = listOf(first), skipBaseline = true)
    private val run = ExecutionSnapshot(input, "initial", usesOriginalPrompt = true)
    private val row = ExecutionResult("row-a", first.id, 1, variant = first)
    private val completed = row.copy(gate = Gate.Failed, response = "first answer")
    private val next = first.copy(name = "refined", version = 2, parentVersion = 1,
        files = mapOf("AGENTS.md" to "revised"))
    private val pending = ExecutionResult("row-b", first.id, 2, variant = next)

    @Test
    fun continuesAfterProcessRestartWithSameSnapshotAndExactVersion() = withDatabase { path ->
        database(path) {
            save(input)
            begin(run, "folder", "journal")
            start(run.id, row)
            record(completed)
            verified(row.id)
            start(run.id, pending)
        }
        database(path) {
            assertEquals(run.id, guardFor("folder")?.snapshot)
            release(run.id)
            val saved = assertNotNull(currentRun(input.id))
            assertEquals(1, saved.completed)
            assertEquals(next, saved.nextCheckpoint()?.variant)
            reacquire(saved, "folder", "new-journal")
            assertEquals("new-journal", guardFor("folder")?.journal)
            start(run.id, pending)
            record(pending.copy(response = "second answer", gate = Gate.Passed))
            verified(pending.id)
            release(run.id)
            val final = assertNotNull(currentRun(input.id))
            assertEquals(run.id, final.id)
            assertEquals(2, final.completed)
            assertEquals(completed.copy(restored = true), final.results.first())
            assertEquals("second answer", final.results.last().response)
            assertNull(final.nextCheckpoint())
            assertNull(guardFor("folder"))
        }
    }

    @Test
    fun reopeningNeverReplacesAVerifiedSlotOrStealsActiveLease() = withDatabase { path ->
        database(path) {
            save(input)
            begin(run, "folder", "journal")
            assertFailsWith<IllegalStateException> { reacquire(run, "folder", "second") }
            start(run.id, row)
            record(completed)
            verified(row.id)
            assertFailsWith<IllegalStateException> { start(run.id, row) }
            release(run.id)
            assertFailsWith<IllegalStateException> { reacquire(run, "folder", "stale") }
            val saved = assertNotNull(currentRun(input.id))
            assertEquals(completed.copy(restored = true), saved.results.single())
            save(input.copy(revision = 1, prompt = "new task"))
            assertFailsWith<IllegalStateException> { reacquire(saved, "folder", "stale") }
            assertNull(guardFor("folder"))
        }
    }

    @Test
    fun detachedSessionIsAuditedAndDoesNotBecomeAnAcpCloseReceipt() = withDatabase { path ->
        database(path) {
            save(input)
            begin(run, "folder", "journal")
            start(run.id, row)
            access { bindSession("engine:1", input.id, run.id, row.id, "Исполнение") }
            release(run.id)
            val saved = assertNotNull(currentRun(input.id))
            assertFailsWith<IllegalStateException> { reacquire(saved, "folder", "new") }
            access {
                assertEquals(listOf("engine:1"), unconfirmedSessions(run.id).executeAsList())
                addEvent("session:detached", "detached", null, "", "engine:1")
                acknowledge("engine:1")
                assertEquals(listOf(), unconfirmedSessions(run.id).executeAsList())
            }
            reacquire(saved, "folder", "new")
            assertEquals("new", guardFor("folder")?.journal)
        }
    }

    private fun withDatabase(block: suspend (Path) -> Unit) = runBlocking {
        val directory = Files.createTempDirectory("heartbeat-resume-")
        try {
            block(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private suspend fun database(path: Path, block: suspend ExperimentDao.() -> Unit) {
        val connection = object : DatabaseConnection {
            override val driver = JvmSqlDriverFactory(path.toString()).create("test.db", HeartbeatDatabase.Schema)
        }
        try {
            ExperimentDao(connection, testThreads.io, { _, _, _ -> mapOf() }, { it }).block()
        } finally {
            connection.driver.close()
        }
    }
}
