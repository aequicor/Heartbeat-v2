package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind
import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardReply
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptAttachment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AssistantThreadTest {

    @Test
    fun rejectionKeepsTheRequestAndPriorContextButArchivesTheWholeBranchAcrossRestart() {
        val earlier = AssistantMessage(text = "Ранее утверждённый выбор")
        val original = AssistantMessage(
            text = "Снизь стоимость", user = true,
            files = listOf(PromptAttachment("budget", "budget.csv", managedPath = "skill-builder/budget.csv")),
        )
        val question = AssistantMessage(text = "Уменьшить число повторов?", options = listOf("Да", "Нет"))
        val clarification = AssistantMessage(
            text = "Попробуй заменить модель", user = true,
            files = listOf(PromptAttachment("other", "excluded.png", managedPath = "skill-builder/excluded.png")),
        )
        val response = AssistantMessage(
            text = "Предлагаю альтернативный движок",
            activity = listOf(ExecutionResult.Activity("1", "Проба", "tool", "Изучен отчёт", detail = "excluded")),
            reportId = "excluded-report",
        )
        val base = Experiment("p", model = "standard")
        val reply = WizardReply(WizardKind.Proposal, response.text, base.copy(model = "different-model"))
        val plan = AssistantPlan(
            AssistantDiff.review(base, reply, setOf(), null), base, reply,
            firstMessage = 1, runId = null, trialId = "excluded-trial", skipped = setOf(), fingerprint = null,
        )
        val thread = AssistantThread(listOf(earlier, original, question, clarification, response), pending = plan)
        val rejected = thread.reject(plan)
        val restored = Json.decodeFromString<AssistantThread>(Json.encodeToString(rejected))
        assertNull(restored.pending)
        assertEquals(listOf(earlier, original), restored.context)
        assertTrue(restored.messages.drop(2).all { it.rejected && it.options.isEmpty() })
        assertTrue("different-model" in restored.messages.last().text)
        assertTrue(restored.messages.any { it.reportId == response.reportId && it.rejected })
        val next = restored.copy(messages = restored.messages + AssistantMessage(text = "Попробуй иначе", user = true))
        val active = Json.encodeToString(next.context)
        assertTrue("Снизь стоимость" in active && "budget.csv" in active && "Попробуй иначе" in active)
        assertFalse("excluded" in active)
        assertFalse("different-model" in active)
        assertFalse("заменить модель" in active)
    }
}
