package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

class ThroughWizardTest {

    private val first = Hypothesis("Исходная", "Задача", throughRepeatLimit = 2)
    private val next = first.copy(name = "Результат", version = 2, parentVersion = 1)
    private val single = ExecutionResult("run1", first.id, 1, variant = first, restored = true)
    private val input = Experiment("p", hypotheses = listOf(first), drafts = mapOf(first.id to first),
        rubric = Rubric(listOf(Criterion(title = "Без регрессий"))))
    private val frozen = ExecutionSnapshot(input, "basis", results = listOf(single), rubric = input.rubric)
    private val state = MutableStateFlow(SkillState(current = input, run = frozen, step = Step.Hypotheses))

    @Test
    fun automaticallyOpensTheEditorAndReturnsViaTheFrozenCriteria() = runBlocking {
        val visible = mutableListOf<Step>()
        val wizard = ThroughWizard(state) { visible.add(state.value.step) }
        wizard.creatingCriteria()
        assertEquals(SkillState.Stage.Criteria, state.value.runningStage)
        wizard.criteria()
        wizard.queue()
        assertEquals(Step.Queue, state.value.step)
        wizard.compare(single, continuing = true)
        assertEquals(single.id, state.value.comparedResult)
        wizard.startEdit(first, "Исправить регрессию")
        assertEquals(Step.Hypotheses, state.value.step)
        assertEquals(first, state.value.automaticEdit?.parent)
        assertNull(state.value.automaticEdit?.proposal)
        wizard.showProposal(next)
        assertEquals(next, state.value.automaticEdit?.proposal)
        wizard.criteria()
        assertNull(state.value.automaticEdit)
        assertEquals(frozen, state.value.run)
        assertEquals(input, state.value.current)
        wizard.queue()
        assertEquals(Step.Queue, state.value.step)
        val last = single.copy(id = "run2", number = 2, variant = next)
        wizard.compare(last, continuing = false)
        assertEquals(Step.Comparison, state.value.step)
        assertEquals(last.id, state.value.comparedResult)
        assertEquals(listOf(Step.Criteria, Step.Comparison, Step.Hypotheses, Step.Criteria), visible)
    }

    @Test
    fun cancellationDuringReviewDoesNotEnterTheEditorOrChangeInputs() = runBlocking {
        val wizard = ThroughWizard(state) { throw CancellationException("operator stopped") }
        assertFailsWith<CancellationException> { wizard.compare(single, continuing = true) }
        assertEquals(input, state.value.current)
        assertEquals(frozen, state.value.run)
        assertNull(state.value.automaticEdit)
        assertTrue(state.value.step == Step.Comparison)
    }
}
