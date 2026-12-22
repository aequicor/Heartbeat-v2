package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardContext
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.versionsOf
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class HypothesisVersionsTest : ExperimentFixture() {

    @Test
    fun editHistoricVersionAndRestoreSelection() = withAssistant { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val first = input.hypotheses.single()
        store.dispatch(SkillAction.Commit(input.id, first.copy(prompt = "two")))
        store.dispatch(SkillAction.SelectVersion(first.id, 1))
        val third = first.copy(prompt = "three")
        store.dispatch(SkillAction.Draft(input.id, third))
        val draft = dao.list().single().drafts.getValue(first.id)
        assertEquals(3, draft.version)
        assertEquals(1, draft.parentVersion)
        store.dispatch(SkillAction.Commit(input.id, draft))
        assertNull(store.state.value.failure)
        val saved = dao.list().single()
        assertEquals(3, saved.hypotheses.single().version)
        assertEquals(listOf("three", "two", original), saved.versionsOf(first.id).map { it.prompt })
        store.dispatch(SkillAction.SelectVersion(first.id, 2))
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(2, reopened.state.value.current?.hypotheses?.single()?.version)
    }

    @Test
    fun applyWithoutRunReviewsCurrentFileAndRejectsConcurrentChanges() =
        withAssistant(true) { connection, dao, agent, project ->
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val first = assertNotNull(store.state.value.current).hypotheses.single()
            val target = project.resolve("AGENTS.md")
            val preview = SkillAction.PreviewVersion(first.id, 1)
            store.dispatch(preview)
            assertNotNull(store.state.value.versionPreview, store.state.value.failure.toString())
            store.dispatch(SkillAction.ApplyVersion(false))
            assertFalse(Files.exists(target))
            store.dispatch(preview)
            Files.writeString(target, "external")
            store.dispatch(SkillAction.ApplyVersion(true))
            assertNotNull(store.state.value.failure)
            assertEquals("external", Files.readString(target))
            assertNull(dao.guardFor(project.toString()))
            store.dispatch(preview)
            assertEquals("external", store.state.value.versionPreview?.before?.get("AGENTS.md"))
            store.dispatch(SkillAction.ApplyVersion(true))
            assertNull(store.state.value.failure)
            assertEquals(first.files["AGENTS.md"], Files.readString(target))
            assertTrue(dao.history(dao.list().single().id).isEmpty())
        }

    @Test
    fun quickRunUsesOnlySavedCardAndRetainsHistoryUntilConfirmedReset() =
        withAssistant { connection, dao, agent, _ ->
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val card = input.hypotheses.single().copy(selected = false)
            store.dispatch(SkillAction.Edit(input.copy(
                hypotheses = listOf(card, Hypothesis("B", "other")),
                conflictPolicy = ConflictPolicy.ContinueAndRestore,
            )))
            store.dispatch(SkillAction.Draft(input.id, card.copy(prompt = "unsaved")))
            store.dispatch(SkillAction.RunVersion(card.id, 1))
            assertNull(store.state.value.failure)
            val first = assertNotNull(store.state.value.run)
            assertEquals(original, first.inputs.selected.single().prompt)
            assertEquals(card.id, first.results.single().environment)
            val reopened = store(connection, dao, RecordedAgent(dao, rewrite = false))
            reopened.dispatch(SkillAction.Load)
            reopened.dispatch(SkillAction.RunVersion(card.id, 1))
            assertNull(reopened.state.value.failure)
            val state = reopened.state.value
            assertEquals(2, state.executionCount)
            val report = WizardContext(input, state.run, null, state.earlierRuns)
            assertTrue(first.id in report.read("history"))
            assertTrue(first.results.single().id in report.read(first.id))
            assertTrue("evidence" in report.read(first.results.single().id))
            val other = WizardContext(input.copy(id = "another"), state.run, null, state.earlierRuns)
            assertFalse(first.id in other.read("history"))
            assertFalse("evidence" in other.read(first.results.single().id))
            val current = assertNotNull(state.current)
            val same = current.rubric.criteria.single().copy(id = "regenerated", generatedByAgent = true)
            reopened.dispatch(SkillAction.Edit(current.copy(rubric = current.rubric.copy(criteria = listOf(same)))))
            assertNull(reopened.state.value.pendingCriteria)
            assertEquals(2, dao.history(input.id).size)
            val change = SkillAction.Rubric.SetWeight(same.id, 2.0)
            reopened.dispatch(change)
            assertNotNull(reopened.state.value.pendingCriteria)
            reopened.dispatch(SkillAction.ConfirmCriteria(false))
            assertEquals(2, dao.history(input.id).size)
            assertEquals(same, dao.list().single().rubric.criteria.single())
            reopened.dispatch(change)
            reopened.dispatch(SkillAction.ConfirmCriteria(true))
            assertNull(reopened.state.value.failure)
            assertTrue(dao.history(input.id).isEmpty())
            assertTrue(reopened.state.value.history.isEmpty())
            assertEquals(card, dao.list().single().hypotheses.first())
            assertEquals(2.0, dao.list().single().rubric.criteria.single().weight)
        }

    @Test
    fun agentResetIsPartOfApprovalAndExcludedRunDoesNotExecute() =
        withAssistant { connection, dao, agent, _ ->
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val id = input.hypotheses.single().id
            val criterion = input.rubric.criteria.single().id
            store.dispatch(SkillAction.RunVersion(id, 1))
            assertEquals(1, store.state.value.executionCount)
            agent.assistantScript = {
                """{"kind":"Proposal","message":"Изменить критерий и гипотезу","run":"Start",
                   "changes":{"criteria":[{"id":"$criterion","weight":2}],
                   "hypotheses":[{"id":"$id","description":"новая версия"}]}}"""
            }
            store.dispatch(SkillAction.Assistant.Send(input.id, "Измени вес и описание, запусти"))
            val proposal = store.proposal()
            assertTrue(proposal.clearsHistory)
            store.dispatch(SkillAction.Assistant.Edit(proposal.id, mapOf(), setOf("run")))
            val updated = store.proposal()
            assertTrue(updated.clearsHistory)
            assertEquals(1, dao.history(input.id).size)
            store.dispatch(SkillAction.Assistant.Approve(updated.id))
            assertNull(store.state.value.assistant.error)
            assertEquals(1, agent.workers)
            assertEquals(2, dao.list().single().hypotheses.single().version)
            assertTrue(dao.history(input.id).isEmpty())
            assertTrue(store.state.value.assistant.reports.isEmpty())
            assertTrue(store.state.value.history.isEmpty())
        }

    @Test
    fun contradictoryLevelIsCorrectedWithoutAnotherExecution() = withAssistant { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        agent.workerAnswer = "42"
        agent.assessmentScript = { number ->
            when (number) {
                1 -> """{"rows":[{"id":1,"level":1,"evidence":"Число верно, формат не соблюдён."}],
                    "reportMarkdown":"## Критерий 1. Формат\nУровень 2/3. Нет префикса. Уровень 3/3 требует префикс.",
                    "regressions":[]}"""
                2 -> """{"rows":[{"id":1,"level":2,"evidence":"Нет префикса."}],"regressions":[],
                    "reportMarkdown":"Итог"}"""
                else -> error("unexpected assessment")
            }
        }
        store.dispatch(SkillAction.RunVersion(input.hypotheses.single().id, 1))
        assertNull(store.state.value.failure)
        assertEquals(1, agent.workers)
        assertEquals(2, agent.assessments)
        assertTrue("original ids 1" in agent.assessmentPrompts.last())
        val row = dao.history(input.id).single().results.single()
        assertTrue(row.response.isNotBlank() && row.response in agent.assessmentPrompts.last())
        assertEquals(50.0, row.quality)
        assertEquals(listOf(2), row.levels)
        assertEquals("Итог", row.reportMarkdown)
    }

    @Test
    fun agentPublishesAfterRecoveringOnlyMissingRegressions() = withAssistant { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val id = input.hypotheses.single().id
        agent.assistantScript = {
            """{"kind":"Proposal","message":"Доработать и запустить","run":"Start",
               "changes":{"hypotheses":[{"id":"$id","description":"изменено"}]}}"""
        }
        agent.assessmentScript = { number ->
            when (number) {
                1 -> """{"rows":[{"id":1,"level":3,"evidence":"полное совпадение"}],"reportMarkdown":"Отчёт"}"""
                2 -> """{"regressions":[]}"""
                else -> error("unexpected assessment")
            }
        }
        store.dispatch(SkillAction.Assistant.Send(input.id, "Доработай и запусти"))
        store.dispatch(SkillAction.Assistant.Approve(store.proposal().id))
        assertNull(store.state.value.assistant.error)
        assertEquals(1, agent.workers)
        assertEquals(2, agent.assessments)
        assertTrue("Do not regrade" in agent.assessmentPrompts.last())
        val published = dao.history(input.id).single()
        assertEquals(2, published.inputs.selected.single().version)
        val row = published.results.single()
        assertEquals(100.0, row.quality)
        assertEquals(listOf("полное совпадение"), row.evidence)
        assertTrue("Отчёт" in row.reportMarkdown)
        assertTrue(row.checks.none { "regressions" in it })
    }

    @Test
    fun invalidRegressionSupplementPreservesPreviousReport() = withAssistant(true) { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        store.dispatch(SkillAction.RunVersion(input.hypotheses.single().id, 1))
        val previous = assertNotNull(store.state.value.run)
        agent.assistantScript = { """{"kind":"Proposal","message":"Запуск","run":"Start"}""" }
        agent.assessmentScript = { """{"rows":[{"id":1,"level":3,"evidence":"done"}]}""" }
        store.dispatch(SkillAction.Assistant.Send(input.id, "Запусти ещё одну серию"))
        store.dispatch(SkillAction.Assistant.Approve(store.proposal().id))
        assertTrue("regressions" in assertNotNull(store.state.value.assistant.error))
        assertEquals(2, agent.workers)
        assertEquals(3, agent.assessments)
        assertEquals(listOf(previous.id), dao.history(input.id).map { it.id })
    }

    @Test
    fun agentEditsAnOlderVersionAndRunsOnlyAfterApproval() = withAssistant { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val first = input.hypotheses.single()
        store.dispatch(SkillAction.Commit(input.id, first.copy(prompt = "second")))
        val selected = dao.list().single()
        assertTrue(original in WizardContext(selected, null, null).read("${first.id}:v1"))
        agent.assistantScript = {
            """{"kind":"Proposal","message":"Предлагаю доработку","run":"Start",
               "changes":{"hypotheses":[{"id":"${first.id}","version":1,"description":"third"}]}}"""
        }
        store.dispatch(SkillAction.Assistant.Send(input.id, "Доработай первую версию и запусти"))
        val proposal = store.proposal()
        assertEquals(0, agent.workers)
        assertEquals(2, dao.list().single().hypotheses.single().version)
        store.dispatch(SkillAction.Assistant.Approve(proposal.id))
        assertNull(store.state.value.assistant.error)
        val saved = dao.list().single()
        assertEquals(listOf(3, 2, 1), saved.versionsOf(first.id).map { it.version })
        assertEquals(1, saved.hypotheses.single().parentVersion)
        assertEquals(original, saved.hypotheses.single().prompt)
        assertEquals(3, dao.currentRun(input.id)?.inputs?.selected?.single()?.version)
        assertEquals(1, agent.workers)
    }
}
