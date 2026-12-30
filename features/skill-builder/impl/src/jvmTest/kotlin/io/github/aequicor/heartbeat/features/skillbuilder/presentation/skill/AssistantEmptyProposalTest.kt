package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplySubmission
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.currentCoroutineContext

internal class AssistantEmptyProposalTest : ExperimentFixture() {

    private val empty = """{"kind":"Proposal","message":"Изучил примеры. Предлагаю задачу.",
        "reasons":{"prompt":"Простая задача","criteria":"Проверяем стиль"},"run":"None"}"""
    private val fixed = """{"kind":"Proposal","message":"Проверьте","changes":{"expected":"Проверяемый стиль"}}"""

    @Test
    fun submitRejectsAnEmptyReviewBeforeAcknowledgingAndAcceptsTheCorrection() =
        withAssistant { connection, dao, agent, _ ->
            val base = dao.list().single()
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            var turns = 0
            agent.onAssistantPrompt = { _, _, _ ->
                turns++
                val submission = assertNotNull(currentCoroutineContext()[ReplySubmission])
                val tool = submission.tool
                val unchanged = """{"kind":"Proposal","message":"Описание","changes":{"prompt":"${base.prompt}"}}"""
                val blank = """{"kind":"Proposal","message":"Описание","changes":{}}"""
                for (text in listOf(empty, blank, unchanged, empty.replace("\"None\"", "\"Start\""))) {
                    assertTrue("changes" in assertNotNull(tool.submit(text)))
                    assertNull(submission.result())
                }
                assertNull(tool.submit(fixed))
            }
            store.dispatch(Assistant.Send(base.id, "Настрой эксперимент на случайной задаче"))
            assertEquals("expected", store.proposal().changes.single().id)
            assertEquals(1, turns)
            assertEquals(0, agent.workers + agent.generations + agent.plans)
            assertEquals(base, dao.list().single())
        }

    @Test
    fun textTransportCanCorrectAProposalWithoutRepeatingWork() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        var prompts = 0
        agent.assistantScript = { if (prompts++ == 0) empty else fixed }
        store.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        assertEquals("expected", store.proposal().changes.single().id)
        assertEquals(2, prompts)
        assertTrue("Изучил примеры" in agent.lastDraftPrompt)
        assertEquals(base, dao.list().single())
    }

    @Test
    fun repeatedEmptyTextKeepsTheExplanationAndStops() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        var prompts = 0
        agent.assistantScript = {
            prompts++
            empty
        }
        store.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        val chat = store.state.value.assistant
        assertEquals(2, prompts)
        assertNull(chat.error)
        assertNull(chat.proposal)
        assertTrue("Изучил примеры" in chat.messages.last().text)
        assertEquals(base, dao.list().single())
    }

    @Test
    fun explicitRunWithoutFieldEditsStillNeedsReview() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        agent.onAssistantPrompt = { _, _, _ ->
            val tool = assertNotNull(currentCoroutineContext()[ReplySubmission]).tool
            assertNull(tool.submit("""{"kind":"Proposal","message":"Серия","run":"Start"}"""))
        }
        store.dispatch(Assistant.Send(base.id, "Запусти эксперимент"))
        assertEquals("run", store.proposal().changes.single().id)
        assertEquals(0, agent.workers)
    }

    @Test
    fun plainTextExplainsWithoutEditingOrExecutingAnExample() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val text = "Пока достаточно одного критерия. Пример: " + """{"kind":"Trial","message":"Проверить"}"""
        agent.draftReply = text
        store.dispatch(Assistant.Send(base.id, "Объясни, нужна ли проверка"))
        val chat = store.state.value.assistant
        assertNull(chat.error)
        assertNull(chat.proposal)
        assertTrue("Пока достаточно" in chat.messages.last().text)
        assertEquals(0, agent.workers)
        assertEquals(base, dao.list().single())
        agent.draftReply = fixed
        store.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        val pending = store.proposal()
        agent.draftReply = "Это цель оценки."
        store.dispatch(Assistant.Send(base.id, "Зачем это нужно?"))
        assertEquals("Это цель оценки.", store.state.value.assistant.messages.last().text)
        assertEquals(pending.id, store.proposal().id)
        assertEquals(base, dao.list().single())
    }

    @Test
    fun existingDraftDoesNotNeedDuplicateEdits() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        agent.draftReply = fixed
        store.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        agent.onAssistantPrompt = { _, _, _ ->
            val tool = assertNotNull(currentCoroutineContext()[ReplySubmission]).tool
            assertNull(tool.submit(empty))
        }
        store.dispatch(Assistant.Send(base.id, "Оставь предложенные изменения"))
        assertEquals("expected", store.proposal().changes.single().id)
        assertEquals(base, dao.list().single())
    }
}
