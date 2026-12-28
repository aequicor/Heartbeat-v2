package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.inputsChangedSinceGeneration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

internal class HypothesisLimitTest : ExperimentFixture() {

    @Test
    fun assistantAddsAFifthHypothesisWithoutChangingTheFourCardGenerationLimit() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            agent.draftReply = """
                {"kind":"Proposal","message":"Добавлю отдельную гипотезу","changes":{
                  "hypotheses":[{"name":"Пятая","prompt":"Сохрани все действия в исходном порядке"}]
                }}
            """.trimIndent()
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Создай новую гипотезу"))
            val review = wizard.proposal()
            val addition = review.changes.single()
            assertTrue(addition.id.startsWith("hypotheses/"))
            assertEquals(initial, wizard.state.value.current)
            assertEquals(initial, dao.list().single())
            wizard.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(wizard.state.value.assistant.error)
            assertNull(wizard.state.value.assistant.proposal)
            val saved = assertNotNull(wizard.state.value.current)
            assertOnlyOneAdded(initial, saved)
            assertEquals("hypotheses/" + saved.hypotheses.last().id, addition.id)
            assertEquals("Пятая", saved.hypotheses.last().name)
            assertEquals("Сохрани все действия в исходном порядке", saved.hypotheses.last().prompt)
            assertEquals(saved, dao.list().single())

            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            assertNull(reopened.state.value.assistant.proposal)
            val loaded = assertNotNull(reopened.state.value.current)
            assertEquals(saved, loaded)
            assertFalse(loaded.inputsChangedSinceGeneration)
            assertEquals(1, agent.generations)
            assertEquals(0, agent.workers)
        }

    @Test
    fun generateAppendsAtTheBatchLimitAndRegenerateReplacesWithoutIncreasingIt() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            wizard.dispatch(SkillAction.Generate())
            assertNull(wizard.state.value.failure)
            val appended = assertNotNull(wizard.state.value.current)
            assertOnlyOneAdded(initial, appended)
            assertEquals(2, agent.generations)
            assertEquals(appended, dao.list().single())

            agent.generationBatch = fourCardBatch()
            wizard.dispatch(SkillAction.Regenerate)
            assertNull(wizard.state.value.failure)
            val regenerated = assertNotNull(wizard.state.value.current)
            assertEquals(3, agent.generations)
            assertEquals(4, regenerated.limit)
            assertEquals(4, regenerated.hypotheses.size)
            val previousIds = appended.hypotheses.map { it.id }.toSet()
            assertTrue(regenerated.hypotheses.none { it.id in previousIds })
            assertFalse(regenerated.inputsChangedSinceGeneration)
            assertEquals(regenerated, dao.list().single())
        }

    @Test
    fun assistantSpecialistAppendsAtTheBatchLimitOnlyAfterApproval() =
        withAssistant { connection, dao, agent, _ ->
            val wizard = store(connection, dao, agent)
            val initial = wizard.generateFourCards(agent)
            var step = 0
            agent.assistantScript = {
                if (step++ == 0) """{"kind":"GenerateHypotheses","message":"Дополню список","append":true}"""
                else """{"kind":"Proposal","message":"Предлагаю ещё один вариант"}"""
            }
            wizard.dispatch(SkillAction.Assistant.Send(initial.id, "Сгенерируй ещё вариант и добавь к текущим"))
            val review = wizard.proposal()
            assertTrue(review.changes.single().id.startsWith("hypotheses/"))
            assertEquals(2, agent.generations)
            assertEquals(initial, dao.list().single())
            assertEquals(initial, wizard.state.value.current)
            wizard.dispatch(SkillAction.Assistant.Approve(review.id))
            assertNull(wizard.state.value.assistant.error)
            assertOnlyOneAdded(initial, dao.list().single())
            assertEquals(2, agent.generations)
        }

    @Test
    fun editingAnOlderSavedProposalCanRemoveTheLimitIncreaseAndKeepTheFifthCard() =
        withAssistant { connection, dao, agent, _ ->
            val initial = store(connection, dao, agent).generateFourCards(agent)
            val base = initial.forSnapshot()
            val extra = Hypothesis("Пятая", "Сохрани порядок", generatedByAgent = true)
            val reply = WizardReply(
                WizardKind.Proposal, "Добавлю пятую гипотезу",
                base.copy(limit = 5, hypotheses = base.hypotheses + extra),
            )
            // Restore an already persisted review from before the batch-limit fix, bypassing new reply parsing.
            val review = AssistantDiff.review(base, reply, setOf(), null)
            val pending = AssistantPlan(review, base, reply, 0, null, null, setOf(), null)
            val history = listOf(
                AssistantMessage(text = "Создай новую гипотезу", user = true),
                AssistantMessage(text = reply.message),
            )
            dao.saveAssistant(base.id, Json.encodeToString(AssistantThread(history, pending)))
            val reopened = store(connection, dao, agent)
            reopened.dispatch(SkillAction.Load)
            val loaded = reopened.proposal()
            assertTrue(loaded.changes.any { it.id == "limit" })
            reopened.dispatch(SkillAction.Assistant.Edit(loaded.id, mapOf(), setOf("limit")))
            val edited = reopened.proposal()
            assertEquals("hypotheses/" + extra.id, edited.changes.single().id)
            assertEquals(initial, dao.list().single())
            reopened.dispatch(SkillAction.Assistant.Approve(edited.id))
            assertNull(reopened.state.value.assistant.error)
            val saved = dao.list().single()
            assertOnlyOneAdded(initial, saved)
            assertEquals(extra, saved.hypotheses.last())
            assertEquals(1, agent.generations)
        }

    private fun fourCardBatch(): String = (1..4).joinToString(prefix = "[", postfix = "]") { number ->
        """{"name":"Вариант $number","prompt":"Проверь действие $number","files":{}}"""
    }

    private suspend fun SkillStore.generateFourCards(agent: RecordedAgent): Experiment {
        dispatch(SkillAction.Load)
        val initial = assertNotNull(state.value.current)
        dispatch(SkillAction.Edit(initial.copy(limit = 4, hypotheses = listOf(), throughHypothesesEnabled = false)))
        agent.generationBatch = fourCardBatch()
        dispatch(SkillAction.Generate())
        agent.generationBatch = null
        assertNull(state.value.failure)
        val generated = assertNotNull(state.value.current)
        assertEquals(4, generated.limit)
        assertEquals(4, generated.hypotheses.size)
        assertTrue(generated.hypotheses.all { it.generatedByAgent })
        assertNotNull(generated.generationInputs)
        assertFalse(generated.inputsChangedSinceGeneration)
        return generated
    }

    private fun assertOnlyOneAdded(initial: Experiment, saved: Experiment) {
        assertEquals(4, saved.limit)
        assertEquals(5, saved.hypotheses.size)
        val extra = saved.hypotheses.last()
        assertTrue(extra.generatedByAgent)
        assertTrue(initial.hypotheses.none { it.id == extra.id })
        assertEquals(initial.copy(revision = initial.revision + 1, hypotheses = initial.hypotheses + extra), saved)
        assertFalse(saved.inputsChangedSinceGeneration)
    }
}
