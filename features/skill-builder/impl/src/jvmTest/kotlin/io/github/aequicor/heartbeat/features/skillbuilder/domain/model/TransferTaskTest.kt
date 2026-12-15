package io.github.aequicor.heartbeat.features.skillbuilder.domain.model

import io.github.aequicor.heartbeat.features.skillbuilder.data.entity.FrozenInputsEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class TransferTaskTest {

    private val task = Experiment(
        project = "p", prompt = "Independent task", engine = "previous-engine",
        expected = "Independent result", revision = 7,
        rubric = Rubric(listOf(Criterion(title = "Different behaviour"))),
        hypotheses = listOf(Hypothesis("Old variant", "leak")), executorRules = "legacy",
    )
    private val input = Experiment(
        project = "p", prompt = "Main task", examples = "private example", engine = "worker",
        assessment = EngineProfile("judge"), transferId = task.id, transferRevision = task.revision,
    )

    @Test
    fun freezesTheSelectedTaskAndUsesOnlyItsOriginalPrompt() {
        val other = input.freezeTransfer(listOf(task))
        assertEquals(input.id, other.id)
        assertEquals("worker", other.engine)
        assertEquals("judge", other.assessmentProfile.engine)
        assertEquals("Independent task", other.render(PromptStage.Execution).text)
        assertEquals(input.prompt, input.render(PromptStage.Execution).text)
        assertEquals(task.rubric, other.rubric)
        assertTrue(other.hypotheses.isEmpty())
        assertNull(other.transferId)
        val run = ExecutionSnapshot(input, "sha", independentTask = other)
        val decoded = FrozenInputsEntity.decode(Json.encodeToString(FrozenInputsEntity.from(run)))
        assertEquals(other, decoded.toDomain("sha", run.id).independentTask)
    }

    @Test
    fun rejectsStaleCrossProjectDuplicateAndUnscoredTasks() {
        for (other in listOf(task.copy(revision = 9), task.copy(project = "other"),
            task.copy(prompt = input.prompt), task.copy(rubric = Rubric()))) {
            assertFailsWith<IllegalStateException> { input.freezeTransfer(listOf(other)) }
        }
    }

    @Test
    fun examplesStayWithThePlannerAndJudge() {
        for (stage in listOf(PromptStage.Criteria, PromptStage.Evaluation, PromptStage.Hypotheses)) {
            assertTrue(input.examples in input.render(stage).text)
        }
        assertEquals("Main task", input.render(PromptStage.Execution).text)
    }
}
