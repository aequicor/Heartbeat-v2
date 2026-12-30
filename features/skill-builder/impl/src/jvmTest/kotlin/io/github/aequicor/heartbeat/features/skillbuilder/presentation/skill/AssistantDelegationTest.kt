package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Reply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.DelegatedTask
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.AgentRequest
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptMessage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Subagent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

internal class AssistantDelegationTest {

    /** A client that only remembers its callbacks: the scripted analysis never asks it. */
    private class Source : AgentDataSource {
        lateinit var progress: (Activity) -> Unit

        override val engines = mapOf<String, String>()
        override suspend fun legacyImage(experiment: String, execution: String): String? = null
        override suspend fun verifyRelease(snapshot: String) = Unit
        override suspend fun discover(input: Experiment, folder: String) =
            AgentDataSource.Settings(SessionSettings(), false)
        override suspend fun checkDelivery(experiment: String) = AgentDataSource.Delivery.NoOutstandingAnswer
        override suspend fun answer(request: AgentRequest, option: String, values: Map<String, List<String>>) = Unit
        override suspend fun ask(
            input: Experiment,
            directory: String,
            phase: String,
            prompt: PromptMessage,
            snapshot: String?,
            execution: String?,
            onEdited: suspend (Set<String>) -> Unit,
            isolatedReview: Boolean,
            hasExecutionChanges: (suspend () -> Boolean)?,
        ): Reply = error("The scripted analysis does not ask the client")
    }

    private fun feed(rows: MutableList<Activity>) = AssistantDelegation(rows::add, {}) { _, progress ->
        Source().also { it.progress = progress }
    }

    @Test
    fun workerStepsJoinTheTurnFeedUnderTheTask() = runBlocking {
        val rows = mutableListOf<Activity>()
        val task = "Сверить отчёт оценщика\nпо всем критериям"
        val answers = feed(rows).run(listOf(DelegatedTask(task))) {
            fun step(event: Activity) = (client as Source).progress(event)
            step(Activity("r1", SubagentPhase, "reasoning", "Сверяю критерии", status = "running"))
            step(Activity("t1", SubagentPhase, "tool", "Читает report.md", "$ cat report.md", "done"))
            step(Activity("t2", SubagentPhase, "tool", "Вызывает Read", status = "done"))
            step(Activity("p1", SubagentPhase, "prompt", "Промпт", status = "done"))
            step(Activity("m1", SubagentPhase, "message", "Промежуточный текст"))
            "Вывод субагента"
        }

        assertEquals(
            listOf(mapOf("task" to task, "effort" to "", "answer" to "Вывод субагента")),
            answers,
        )
        val child = assertNotNull(rows.first { it.kind == "subagent" }.subagent)
        val steps = rows.filter { it.subagent == null }
        assertEquals(
            listOf(
                "reasoning" to "Сверить отчёт оценщика · Сверяю критерии",
                "tool" to "Сверить отчёт оценщика · Читает report.md",
                "tool" to "Сверить отчёт оценщика · Читаю файл",
            ),
            steps.map { it.kind to it.title },
        )
        assertEquals("$ cat report.md", steps[1].detail)
        assertTrue(steps.all { it.phase == SubagentPhase && it.id.startsWith("${child.id}:") })
        val finished = rows.last { it.kind == "subagent" }.subagent
        assertEquals(Subagent.Activity.Idle, finished?.activity)
        assertEquals("Вывод субагента", finished?.events?.single()?.detail)
        assertNull(rows.firstOrNull { it.kind == "prompt" || it.kind == "message" })
    }

    @Test
    fun workersWithTheSameRowIdsKeepSeparateFeedRows() = runBlocking {
        val rows = mutableListOf<Activity>()
        feed(rows).run(listOf(DelegatedTask("Один"), DelegatedTask("Два"))) {
            (client as Source).progress(Activity("same", SubagentPhase, "tool", "Запускает сборку", status = "done"))
            task
        }

        val steps = rows.filter { it.kind == "tool" }
        assertEquals(setOf("Один · Запускает сборку", "Два · Запускает сборку"), steps.map { it.title }.toSet())
        assertEquals(2, steps.map { it.id }.toSet().size)
        assertEquals(2, rows.mapNotNull { it.subagent }.map { it.id }.toSet().size)
    }
}
