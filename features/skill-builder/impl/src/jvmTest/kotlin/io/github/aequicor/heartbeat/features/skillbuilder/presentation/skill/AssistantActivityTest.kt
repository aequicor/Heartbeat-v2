package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.HypothesisPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.SubagentPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.AssistantChat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AssistantActivityTest : ExperimentFixture() {

    @Test
    fun chatShowsTheAgentsThoughtsAndTheWorkersSteps() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val id = assertNotNull(wizard.state.value.current).id
        var turns = 0
        val live = mutableListOf<AssistantChat>()
        agent.assistantScript = {
            if (turns++ == 0) {
                """{"kind":"Delegate","message":"Сверяю отчёты","tasks":["Сверить отчёт оценщика"]}"""
            } else """{"kind":"Answer","message":"Вторая гипотеза сильнее"}"""
        }
        agent.activityScript = { phase ->
            val thought = Activity("thought", phase, "reasoning", "Сверяю отчёты оценщика", status = "running")
            when (phase) {
                AssistantPhase -> if (turns == 0) listOf(thought) else listOf()
                SubagentPhase -> listOf(
                    Activity("worker-thought", phase, "reasoning", "Открываю отчёт", status = "running"),
                    Activity("worker-tool", phase, "tool", "Читает report.md", "$ cat report.md", "done"),
                    Activity("worker-prompt", phase, "prompt", "Промпт субагента", status = "done"),
                )
                else -> listOf()
            }
        }
        agent.onAssistantPrompt = { _, _, _ -> live += wizard.state.value.assistant }

        wizard.dispatch(SkillAction.Assistant.Send(id, "Сравни гипотезы"))

        val chat = wizard.state.value.assistant
        assertNull(chat.error)
        assertEquals(listOf("Сверяю отчёты оценщика"), live.first().activity.map { it.title })
        assertEquals(
            listOf("Сверяю отчёты оценщика", "Сверить отчёт оценщика · Открываю отчёт"),
            live.last().activity.filter { it.kind == "reasoning" }.map { it.title },
        )
        assertTrue(live.last().activity.any { it.title == "Сверить отчёт оценщика · Читает report.md" })
        assertEquals("Вторая гипотеза сильнее", chat.messages.last().text)
        val saved = chat.messages.last().activity
        assertTrue(saved.any { it.kind == "reasoning" && it.title == "Сверяю отчёты оценщика" })
        assertTrue(saved.any { it.title == "Сверить отчёт оценщика · Читает report.md" })
        assertTrue(saved.any { it.subagent?.title == "Сверить отчёт оценщика" })
        assertFalse(saved.any { it.kind == "prompt" })
        assertEquals("Сравни гипотезы", chat.messages[chat.messages.lastIndex - 1].text)
    }

    @Test
    fun reasoningOfOtherAgentsStaysOutOfTheChat() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val id = assertNotNull(wizard.state.value.current).id
        var turns = 0
        val live = mutableListOf<AssistantChat>()
        agent.assistantScript = {
            if (turns++ == 0) """{"kind":"GenerateHypotheses","message":"Создам варианты","append":true}"""
            else """{"kind":"Proposal","message":"Предлагаю ещё один вариант"}"""
        }
        agent.activityScript = { phase ->
            when (phase) {
                HypothesisPhase -> listOf(
                    Activity("author-thought", phase, "reasoning", "Придумываю гипотезы", status = "running"),
                    Activity("author-tool", phase, "tool", "Читает панель", status = "done"),
                )
                else -> listOf()
            }
        }
        agent.onGeneration = { _, _, _ -> live += wizard.state.value.assistant }

        wizard.dispatch(SkillAction.Assistant.Send(id, "Сгенерируй гипотезы"))

        val chat = wizard.state.value.assistant
        assertNull(chat.error)
        assertNotNull(chat.proposal)
        assertEquals(1, agent.generations)
        assertFalse(live.single().activity.any { it.kind == "reasoning" })
        assertTrue(live.single().activity.any { it.title == "Читает панель" })
        val saved = chat.messages.last().activity
        assertFalse(saved.any { it.kind == "reasoning" })
        assertTrue(saved.any { it.title == "Читает панель" })
    }
}
