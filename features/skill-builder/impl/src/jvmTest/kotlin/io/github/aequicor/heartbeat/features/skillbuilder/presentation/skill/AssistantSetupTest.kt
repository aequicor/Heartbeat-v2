package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ReplySubmission
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.currentCoroutineContext
import kotlin.test.assertNotNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AssistantSetupTest : ExperimentFixture() {

    @Test
    fun submittedProposalReachesReviewOnceWithoutTextOrProject() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        wizard.dispatch(SkillAction.Create(":unbound:"))
        val base = assertNotNull(wizard.state.value.current)
        val profile = EngineProfile("side", "assistant-model", "high", "build")
        dao.saveAssistantProfile(base, profile)
        val next = store(connection, dao, agent)
        next.dispatch(SkillAction.Load)
        next.dispatch(SkillAction.Select(base.id))
        val input = assertNotNull(next.state.value.current)
        var calls = 0
        agent.assistantModes = listOf("plan", "build")
        agent.onAssistantPrompt = { request, directory, _ ->
            calls++
            assertEquals("build", request.executionMode)
            assertTrue(Files.list(Path.of(directory)).use { it.findAny().isEmpty })
            val tool = assertNotNull(currentCoroutineContext()[ReplySubmission]).tool
            val changes = """{"expected":"Проверяемый ответ"}"""
            val reply = """{"kind":"Proposal","message":"Изменим цель","changes":$changes}"""
            assertNull(tool.submit(reply))
            assertNull(tool.submit(reply))
        }
        next.dispatch(SkillAction.Assistant.Send(base.id, "Измени ожидаемый результат"))
        assertEquals("Проверяемый ответ", next.proposal().changes.single { it.id == "expected" }.after)
        assertEquals(1, calls)
        assertEquals(input, dao.list().single { it.id == input.id })
    }

    @Test
    fun shortPromptClarificationDoesNotDropTheSetup() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val base = dao.list().single()
        val goal = "Настрой эксперимент на случайной задаче"
        agent.draftReply = """{"kind":"Answer","message":"Подойдёт синтетическая задача?"}"""
        wizard.dispatch(Assistant.Send(base.id, goal))
        agent.draftReply = """{"kind":"Question","message":"Какие требования к промпту?"}"""
        wizard.dispatch(Assistant.Send(base.id, "Можешь придумать синтетическую задачу"))
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        var step = 0
        agent.assistantScript = {
            when (step++) {
                0 -> """{"kind":"GenerateHypotheses","message":"Варианты","append":true}"""
                else -> """{"kind":"Proposal","message":"Предлагаю","changes":{"prompt":"Сделай экран"}}"""
            }
        }
        reopened.dispatch(Assistant.Send(base.id, "Нужен простой исходный промпт"))
        assertNull(reopened.state.value.assistant.error)
        assertEquals(1, agent.generations)
        assertTrue(reopened.proposal().changes.any { it.id.startsWith("hypotheses/") })
        assertTrue("setupGoal" in agent.lastDraftPrompt && goal in agent.lastDraftPrompt)
        assertEquals(base, dao.list().single())
        assertEquals(0, agent.workers)
    }

    @Test
    fun fullSetupSurvivesBothGenerationOrdersWithoutStartingWorkers() {
        generatedSections(criteriaFirst = true)
        generatedSections(criteriaFirst = false)
    }

    private fun generatedSections(criteriaFirst: Boolean) = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val first = if (criteriaFirst) "GenerateCriteria" else "GenerateHypotheses"
        val other = if (criteriaFirst) "GenerateHypotheses" else "GenerateCriteria"
        val settings = """{"expected":"$example","prompt":"Сделай экран","instructions":{"criteria":"Проверь UX"}}"""
        var step = 0
        agent.assistantScript = {
            when (step++) {
                0 -> """{"kind":"$first","message":"Готовлю","changes":$settings}"""
                1 -> """{"kind":"Question","message":"Какой нужен стиль?"}"""
                2 -> """{"kind":"$other","message":"Дополняю"}"""
                else -> """{"kind":"Proposal","message":"Предложение","changes":{"repeats":3},"run":"Start"}"""
            }
        }
        wizard.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        wizard.proposal()
        val next = store(connection, dao, agent)
        next.dispatch(SkillAction.Load)
        next.dispatch(Assistant.Send(base.id, "Лаконичный"))
        val plan = next.proposal()
        val keys = plan.changes.map { it.id }
        assertTrue(keys.containsAll(listOf("expected", "prompt", "instructions", "repeats")), keys.toString())
        assertTrue(keys.any { it.startsWith("criteria/") })
        assertTrue(keys.any { it.startsWith("hypotheses/") })
        assertFalse("run" in keys)
        assertEquals(1, agent.generations)
        assertEquals(1, agent.plans)
        assertEquals(base, dao.list().single())
        next.dispatch(Assistant.Approve(plan.id))
        assertNull(next.state.value.assistant.error)
        assertEquals(example, dao.list().single().expected)
        assertEquals(0, agent.workers + agent.assessments)
    }

    @Test
    fun rejectionAndOlderHistoryNeverGrantNewWork() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val id = base.id
        dao.saveAssistant(id, """{"messages":[{"text":"Настрой эксперимент","user":true}]}""")
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        agent.draftReply = """{"kind":"GenerateHypotheses","message":"Варианты"}"""
        wizard.dispatch(Assistant.Send(id, "Что с задачей?"))
        assertEquals(0, agent.generations)
        agent.draftReply = """{"kind":"Proposal","message":"Исправлю","changes":{"name":"Новое имя"}}"""
        wizard.dispatch(Assistant.Send(id, "Настрой эксперимент"))
        wizard.dispatch(Assistant.Reject(wizard.proposal().id))
        agent.draftReply = """{"kind":"GenerateHypotheses","message":"Варианты"}"""
        wizard.dispatch(Assistant.Send(id, "Можешь придумать синтетическую задачу"))
        assertFalse("\"setupGoal\"" in agent.lastDraftPrompt)
        assertEquals(0, agent.generations)
        assertEquals(base, dao.list().single())
    }

    @Test
    fun explicitNarrowingEndsGenerationPermission() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val base = dao.list().single()
        agent.draftReply = """{"kind":"Question","message":"Варианты?"}"""
        wizard.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        agent.draftReply = """{"kind":"GenerateCriteria","message":"Критерии"}"""
        wizard.dispatch(Assistant.Send(base.id, "Измени только промпт, остальное не трогай"))
        assertFalse("\"setupGoal\"" in agent.lastDraftPrompt)
        assertEquals(0, agent.plans)
        assertNull(wizard.state.value.assistant.proposal)
    }

    @Test
    fun interruptedSetupReturnsToAgentAfterRecoveringHypotheses() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        agent.generationBatch = "broken"
        agent.draftReply = """{"kind":"GenerateHypotheses","message":"Готовлю","changes":{"expected":"$example"}}"""
        wizard.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        assertNotNull(wizard.state.value.assistant.error)
        val next = store(connection, dao, agent)
        next.dispatch(SkillAction.Load)
        val resume = next.state.value.assistant.messages.last().options.single()
        agent.generationBatch = """[{"prompt":"Вариант"}]"""
        var step = 0
        agent.assistantScript = {
            if (step++ == 0) """{"kind":"GenerateCriteria","message":"Критерии"}"""
            else """{"kind":"Proposal","message":"Готово"}"""
        }
        next.dispatch(Assistant.Send(base.id, resume))
        assertTrue(next.proposal().changes.any { it.id.startsWith("criteria/") })
        assertEquals(1, agent.preparations)
        assertEquals(2, agent.generations)
        assertEquals(1, agent.plans)
        assertEquals(0, agent.workers)
        next.dispatch(Assistant.Reject(next.proposal().id))
        assertEquals(base, dao.list().single())
    }

    @Test
    fun literalPlaceholderIsNotACompletedAnswer() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        var step = 0
        agent.assistantScript = {
            if (step++ == 0) """{"kind":"Answer","message":"placeholder"}"""
            else """{"kind":"Answer","message":"Один вариант."}"""
        }
        wizard.dispatch(Assistant.Send(dao.list().single().id, "Сколько вариантов?"))
        assertFalse(wizard.state.value.assistant.messages.any { it.text == "placeholder" })
        assertEquals("Один вариант.", wizard.state.value.assistant.messages.last().text)
    }
}
