package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HypothesisGenerationLimitTest {

    private val domain = ExperimentInteractor()
    private val input = Experiment(
        "project", prompt = "Сверь результат", limit = 4,
        hypotheses = (1..5).map { Hypothesis("Сохранена $it", "Задача $it", generatedByAgent = true) },
    )

    private fun batch(count: Int) = (1..count).joinToString(prefix = "[", postfix = "]") {
        """{"name":"Новая $it","prompt":"Выполни задачу $it"}"""
    }

    @Test
    fun onlyTheIncomingGenerationIsBoundedEvenWhenTheListIsLarger() {
        val prompt = domain.generation(input, null).getOrThrow()
        assertTrue("up to 4 hypotheses" in prompt.contract)
        assertEquals(4, domain.proposals(input, batch(4), null).getOrThrow().size)
        val overrun = domain.proposals(input, batch(5), null).getOrThrow()
        assertEquals(4, overrun.size)
        assertEquals((1..4).map { "Выполни задачу $it" }, overrun.map { it.prompt })
        assertTrue(domain.proposals(input, batch(0), null).isFailure)
        assertTrue(domain.validate(input).isSuccess)
        assertTrue(domain.validate(input.copy(limit = 11)).isFailure)
    }

    @Test
    fun savedTemplatesKeepTheirVariablesAndRefinementStillReturnsOne() {
        val template = "Размер \${params.hypothesis_limit}, в ответе \${params.remaining}"
        val saved = input.copy(templates = input.prompts.with(PromptStage.Hypotheses, template))
        assertTrue("Размер 4, в ответе 4" in domain.generation(saved, null).getOrThrow().body)
        val id = saved.hypotheses.first().id
        val refined = domain.proposals(saved, batch(2), id).getOrThrow()
        assertEquals(5, refined.size)
        assertEquals("Выполни задачу 1", refined.first { it.id == id }.prompt)
        assertEquals(5, domain.proposals(saved, batch(1), id).getOrThrow().size)
    }

    @Test
    fun directAdditionsCanExceedTheBatchSizeWithoutReservingMorePlaces() {
        val changes = """{"limit":10,"hypotheses":${batch(6)}}"""
        val reply = WizardAgentProtocol.parse(
            """{"kind":"Proposal","message":"Добавлю варианты","changes":$changes}""", input,
        ).getOrThrow()
        assertEquals(4, reply.draft.limit)
        assertEquals(input.hypotheses, reply.draft.hypotheses.take(5))
        assertEquals(11, reply.draft.hypotheses.size)
        assertTrue(reply.draft.hypotheses.all { it.generatedByAgent })
        assertFalse(reply.draft.hypotheses.any { it.name.isBlank() })
    }

    @Test
    fun oldAppendRepliesCannotIncreaseTheBatchSizeToFitExtraCards() {
        val reply = WizardAgentProtocol.parse(
            """{"kind":"GenerateHypotheses","message":"Добавлю варианты","append":true,"changes":{"limit":6}}""",
            input,
        ).getOrThrow()
        assertEquals(input, reply.draft)
        assertTrue(reply.append)
    }

    @Test
    fun explicitGenerationSizeRemainsEditableIndependentlyOfTheTotal() {
        val reply = WizardAgentProtocol.parse(
            """
            {"kind":"Proposal","message":"За раз будем создавать по две гипотезы",
              "changes":{"hypothesesPerGeneration":2,"hypotheses":${batch(1)}},
              "reasons":{"hypothesesPerGeneration":"Уменьшить следующую генерацию"}}
            """, input,
        ).getOrThrow()
        assertEquals(2, reply.draft.limit)
        assertEquals(6, reply.draft.hypotheses.size)
        assertEquals("Уменьшить следующую генерацию", reply.reasons["limit"])
    }
}
