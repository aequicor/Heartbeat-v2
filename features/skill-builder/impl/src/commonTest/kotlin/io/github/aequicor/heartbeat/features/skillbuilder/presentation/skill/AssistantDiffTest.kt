package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardRun
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistantDiffTest {

    private val file = "skills/sales/SKILL.md"
    private val original = Experiment(
        project = "project", id = "exp", prompt = "Проверь итоги", expected = "Итог",
        hypotheses = listOf(
            Hypothesis("A", "Покажи результат", id = "a"),
            Hypothesis("B", "Проверь итоги", id = "b", files = mapOf(file to "Subtract returns")),
        ),
    )
    private val proposal = original.copy(expected = "Итог с возвратами", repeats = 3)

    @Test
    fun editingFieldAndRemovingStartAlsoClearsOneTimeFilter() {
        val reply = WizardReply(
            WizardKind.Proposal, "Проверю итог", proposal, run = WizardRun.Start,
            skipPromptOnly = true, reasons = mapOf("expected" to "Уточняю обработку возвратов"),
        )
        val plan = plan(reply)
        assertTrue(plan.view.changes.single { it.id == "expected" }.reason.contains("возвратов"))
        assertTrue("A" in plan.view.changes.single { it.id == "filter" }.after)
        val changes = SkillAction.Assistant.Edit(plan.view.id, mapOf("repeats" to "2"), setOf("run"))
        val actual = AssistantDiff.edit(plan, changes)
        assertEquals(WizardRun.None, actual.run)
        assertFalse(actual.skipPromptOnly)
        assertEquals(proposal.copy(repeats = 2), actual.draft)
        assertEquals(3, plan.reply.draft.repeats)
        assertEquals(original.hypotheses, actual.draft.hypotheses)
        assertEquals(
            setOf("expected", "repeats"),
            AssistantDiff.review(original, actual, setOf(), null).changes.map { it.id }.toSet(),
        )
    }

    @Test
    fun changingCheckedValueInvalidatesPublicationAndInstallation() {
        val plan = plan(publish())
        val edited = AssistantDiff.edit(
            plan, SkillAction.Assistant.Edit(plan.view.id, mapOf("expected" to "Новый итог"), setOf()),
        )
        assertEquals("Новый итог", edited.draft.expected)
        assertEquals(WizardRun.Start, edited.run)
        assertNull(edited.applyResult)
        val revised = AssistantDiff.review(original, edited, setOf("a"), null)
        assertTrue(revised.id != plan.view.id)
        assertTrue(revised.changes.none { it.id == "apply" })
        assertTrue("Запустить" in revised.changes.single { it.id == "run" }.after)
    }

    @Test
    fun omittingOnlyProjectFilesKeepsPublicationButChangingTheScopeInvalidatesIt() {
        val plan = plan(publish())
        val apply = plan.view.changes.single { it.id == "apply" }
        assertTrue(file in apply.after)
        assertTrue("Sum rows" in apply.before)
        assertTrue("Subtract returns" in apply.after)
        val edit = SkillAction.Assistant.Edit(plan.view.id, mapOf(), setOf("apply"))
        val result = AssistantDiff.edit(plan, edit)
        assertEquals(WizardRun.Publish, result.run)
        assertEquals(proposal, result.draft)
        assertNull(result.applyResult)
        val changedScope = AssistantDiff.edit(plan, edit.copy(excluded = setOf("filter")))
        assertFalse(changedScope.skipPromptOnly)
        assertEquals(WizardRun.Start, changedScope.run)
        assertNull(changedScope.applyResult)
    }

    @Test
    fun staleRevisionAndHiddenOrNoneditableFieldsCannotBeSubmitted() {
        val plan = plan(publish())
        val action = SkillAction.Assistant.Edit(plan.view.id, mapOf(), setOf())
        assertFailsWith<IllegalArgumentException> { AssistantDiff.edit(plan, action.copy(id = "old")) }
        for (key in listOf("id", "project", "revision", "run", "apply", "filter")) {
            assertFailsWith<IllegalArgumentException> {
                AssistantDiff.edit(plan, action.copy(values = mapOf(key to "override")))
            }
        }
    }

    private fun publish() = WizardReply(
        WizardKind.Proposal, "Принять отчёт", proposal, run = WizardRun.Publish,
        skipPromptOnly = true, applyResult = "result",
    )

    private fun plan(reply: WizardReply): AssistantPlan {
        val skipped = setOf("a")
        val snapshot = if (reply.run != WizardRun.Publish) null else ExecutionSnapshot(
            inputs = proposal,
            fingerprint = "project-state",
            results = listOf(
                ExecutionResult(
                    id = "result", environment = "b", number = 1, restored = true,
                    artifacts = ExecutionResult.Artifacts(configurationBefore = mapOf(file to "Sum rows")),
                ),
            ),
        )
        return AssistantPlan(
            AssistantDiff.review(original, reply, skipped, snapshot), original, reply, firstMessage = 0,
            runId = null, trialId = snapshot?.id, skipped = skipped, fingerprint = snapshot?.fingerprint,
        )
    }
}
