package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionSettings
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Assistant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class AssistantCatalogTest : ExperimentFixture() {

    private fun catalog(model: String) = SessionSettings(
        model = SessionSettings.Selector("model", model, listOf(
            SessionSettings.Choice("small", "Same", groupName = "First"),
            SessionSettings.Choice("large", "Same", groupName = "Second"),
        )),
        reasoning = SessionSettings.Selector("effort", "high", listOf(SessionSettings.Choice("high", "High"))),
        options = listOf(
            SessionSettings.Option("fast", "Fast", null, null, SessionSettings.Value.Toggle(true)),
            SessionSettings.Option("token", "Secret option", null, null, SessionSettings.Value.Toggle(true)),
        ),
    )

    @Test
    fun previewAndApprovalCheckTheActualCatalog() = withAssistant { connection, dao, agent, _ ->
        val base = dao.list().single()
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        var available = true
        agent.catalog = { input ->
            if (input.engine == "side") catalog(if (available) input.model.ifEmpty { "small" } else "small") else null
        }
        var step = 0
        val options = """{"engine":"side","model":"large","subagentEffort":"high","options":{"fast":"true"}}"""
        agent.assistantScript = {
            if (step++ == 0) """{"kind":"Read","target":"models:assistant","engine":"side","message":"Модели"}"""
            else """{"kind":"Proposal","message":"Предлагаю","changes":{"profiles":{"assistant":$options}}}"""
        }
        wizard.dispatch(Assistant.Send(base.id, "Подбери модель чата"))
        val plan = wizard.proposal()
        assertTrue("First · Same" in agent.lastDraftPrompt && "Second · Same" in agent.lastDraftPrompt)
        assertFalse("Secret option" in agent.lastDraftPrompt)
        assertEquals(base, dao.list().single())
        available = false
        wizard.dispatch(Assistant.Approve(plan.id))
        assertNotNull(wizard.state.value.assistant.error)
        assertEquals(base, dao.list().single())
        available = true
        wizard.dispatch(Assistant.Approve(plan.id))
        assertNull(wizard.state.value.assistant.error)
        val saved = dao.list().single()
        assertEquals(EngineProfile("side", "large", options = mapOf("fast" to "true"), subagentEffort = "high"),
            saved.assistantProfile)
        assertEquals(base.generationProfile, saved.generationProfile)
    }

    @Test
    fun generationUsesSavedModelUntilApproval() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val base = dao.list().single()
        agent.catalog = { input -> if (input.engine == "side") catalog(input.model) else null }
        var modelAtGeneration: String? = null
        agent.onGeneration = { input, _, _ -> modelAtGeneration = input.engine }
        val profile = """{"generation":{"engine":"side","model":"large","effort":"high"}}"""
        var step = 0
        agent.assistantScript = {
            if (step++ == 0) {
                """{"kind":"GenerateHypotheses","message":"Варианты","append":true,"changes":{"profiles":$profile}}"""
            } else """{"kind":"Proposal","message":"Проверьте"}"""
        }
        wizard.dispatch(Assistant.Send(base.id, "Настрой эксперимент"))
        val plan = wizard.proposal()
        assertEquals(base.generationProfile.engine, modelAtGeneration)
        assertEquals(base, dao.list().single())
        wizard.dispatch(Assistant.Approve(plan.id))
        assertNull(wizard.state.value.assistant.error)
        val saved = dao.list().single()
        assertEquals(EngineProfile("side", "large", "high"), saved.generationProfile)
        assertEquals(base.assistantProfile, saved.assistantProfile)
        assertEquals(base.criteriaProfile, saved.criteriaProfile)
        assertEquals(1, agent.generations)
        assertEquals(0, agent.workers)
    }

    @Test
    fun staleBreakpointProposalCannotOverwriteAConcurrentEdit() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        val base = dao.list().single()
        val id = base.hypotheses.single().id
        agent.draftReply = """{"kind":"Proposal","message":"Пауза","changes":{"breakpoints":{"$id":[1]}}}"""
        wizard.dispatch(Assistant.Send(base.id, "Поставь паузу"))
        val proposal = wizard.proposal()
        val edited = base.copy(breakpoints = mapOf("baseline" to setOf(1)))
        dao.saveDrafts(edited)
        wizard.dispatch(Assistant.Approve(proposal.id))
        assertNotNull(wizard.state.value.assistant.error)
        assertEquals(edited, dao.list().single())
    }

    @Test
    fun breakpointsCanBeEditedAndApprovedWithoutBumpingRunInputs() = withAssistant { connection, dao, agent, _ ->
        val wizard = store(connection, dao, agent)
        wizard.dispatch(SkillAction.Load)
        wizard.dispatch(SkillAction.Edit(dao.list().single().copy(repeats = 2)))
        val base = dao.list().single()
        val id = base.hypotheses.single().id
        agent.draftReply = """{"kind":"Proposal","message":"Пауза","changes":{"breakpoints":{"$id":[1]}}}"""
        wizard.dispatch(Assistant.Send(base.id, "Поставь паузу"))
        val proposal = wizard.proposal()
        assertEquals("breakpoints", proposal.changes.single().id)
        assertEquals(base, dao.list().single())
        wizard.dispatch(Assistant.Edit(proposal.id, mapOf("breakpoints" to """{"$id":[2]}"""), setOf()))
        wizard.dispatch(Assistant.Approve(wizard.proposal().id))
        assertNull(wizard.state.value.assistant.error)
        val saved = dao.list().single()
        assertEquals(base.revision, saved.revision)
        assertEquals(mapOf(id to setOf(2)), saved.breakpoints)
    }
}
