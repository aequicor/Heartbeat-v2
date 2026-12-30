package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review.Decision
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class BreakpointTest : ExperimentFixture() {

    @Test
    fun restartInspectConfirmAndEvaluateOriginal() = withAssistant(true) { connection, dao, agent, project ->
        val first = store(connection, dao, agent)
        first.dispatch(SkillAction.Load)
        val input = assertNotNull(first.state.value.current)
        first.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        first.dispatch(SkillAction.Start)
        val waiting = assertNotNull(first.state.value.waiting, first.state.value.failure.toString())
        assertNull(first.state.value.reviewConflict)
        assertEquals(0, agent.assessments)
        assertNull(first.state.value.continuation)
        assertEquals("Keep useful actions.", Files.readString(project.resolve("AGENTS.md")))
        val panel = project.resolve("panel.kt")
        assertEquals("message action", Files.readString(panel))
        Files.writeString(panel, "manual correction")
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(waiting, reopened.state.value.waiting)
        assertEquals("manual correction", Files.readString(panel))
        val changes = assertNotNull(reopened.state.value.manualChanges)
        assertTrue("manual correction" in changes.getValue("panel.kt"))
        val evaluate = Review(waiting.id, Decision.Evaluate)
        reopened.dispatch(evaluate)
        assertEquals(0, agent.assessments)
        Files.writeString(panel, "subsequent edit")
        reopened.dispatch(evaluate.copy(confirmed = changes))
        assertEquals("subsequent edit", Files.readString(panel))
        assertEquals(0, agent.assessments)
        reopened.dispatch(evaluate.copy(confirmed = reopened.state.value.manualChanges))
        assertNull(reopened.state.value.failure)
        assertEquals("initial", Files.readString(panel))
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
        assertEquals(1, agent.workers)
        assertEquals(1, agent.assessments)
        assertFalse("manual correction" in agent.lastAssessment)
        assertTrue(assertNotNull(reopened.state.value.run).results.single().restored)
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun lateBreakpointRestoresCreatedDeletedAndUncommittedFiles() = withAssistant { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val panel = project.resolve("panel.kt")
        val old = project.resolve("old.txt")
        Files.writeString(panel, "unsaved user work")
        Files.writeString(old, "old")
        store.dispatch(SkillAction.Edit(input.copy(
            skipBaseline = false, hypotheses = listOf(),
            conflictPolicy = ConflictPolicy.Stop,
        )))
        agent.onExecution = { working ->
            assertFalse(working == project)
            if (working.fileSystem.separator == "\\") {
                // A real worker runs out of process. In-process directory reads bypass CfAPI enumeration.
                val listing = ProcessBuilder("cmd.exe", "/d", "/c", "dir /b").directory(working.toFile()).start()
                assertEquals(0, listing.waitFor())
            }
            Files.delete(working.resolve("old.txt"))
            Files.writeString(Files.createDirectories(working.resolve("sub")).resolve("empty.txt"), "")
            store.dispatch(SkillAction.Breakpoint(input.id, "baseline", 1, true))
        }
        store.dispatch(SkillAction.Start)
        val row = assertNotNull(store.state.value.waiting, store.state.value.failure.toString())
        assertNull(store.state.value.reviewConflict)
        assertFalse(Files.exists(old))
        assertTrue(Files.exists(project.resolve("sub/empty.txt")))
        store.dispatch(Review(row.id, Decision.Evaluate))
        assertNull(store.state.value.failure)
        assertEquals("unsaved user work", Files.readString(panel))
        assertEquals("old", Files.readString(old))
        assertFalse(Files.exists(project.resolve("sub")))
        assertEquals(1, agent.assessments)
    }

    @Test
    fun conflictNeverOverwritesUserChanges() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        agent.onExecution = { Files.writeString(project.resolve("panel.kt"), "local edit") }
        store.dispatch(SkillAction.Start)
        val row = assertNotNull(store.state.value.waiting)
        assertTrue("panel.kt" in assertNotNull(store.state.value.reviewConflict))
        assertEquals("local edit", Files.readString(project.resolve("panel.kt")))
        assertFalse(Files.exists(project.resolve("AGENTS.md")))
        assertEquals(0, agent.assessments)
        Files.writeString(project.resolve("panel.kt"), "initial")
        store.dispatch(Review(row.id, Decision.Retry))
        assertNull(store.state.value.failure)
        assertNull(store.state.value.reviewConflict)
        assertEquals("message action", Files.readString(project.resolve("panel.kt")))
        store.dispatch(Review(row.id, Decision.Skip))
        assertNull(dao.guardFor(project.toString()))
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
    }

    @Test
    fun discussionIncludesOnlySelectedCorrections() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val pending = assertNotNull(store.state.value.waiting)
        Files.writeString(project.resolve("panel.kt"), "user correction")
        Files.writeString(project.resolve("other.kt"), "unrelated change")
        store.dispatch(Review(pending.id, Decision.Inspect))
        val changes = assertNotNull(store.state.value.manualChanges)
        agent.draftReply = "I will refine the rule."
        store.dispatch(Review(pending.id, Decision.Edit, setOf("panel.kt"), changes))
        assertTrue(agent.lastDraftPrompt.isEmpty())
        val editor = assertNotNull(store.state.value.reviewEditor)
        store.dispatch(SkillAction.SendDraft(input.id, editor.copy(draft = "Check the button")))
        assertNull(store.state.value.failure)
        assertTrue("Check the button" in agent.lastDraftPrompt)
        assertTrue("user correction" in agent.lastDraftPrompt)
        assertTrue("message action" in agent.lastDraftPrompt)
        assertFalse("unrelated change" in agent.lastDraftPrompt)
        assertFalse(Files.exists(project.resolve("other.kt")))
        assertEquals(0, agent.assessments)
    }

    @Test
    fun skippedRoundRequiresFeedbackForAutomaticRefinement() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val card = input.hypotheses.single().copy(throughRepeatLimit = 2, prompt = "Версия 1")
        store.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(card))))
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val first = assertNotNull(store.state.value.waiting, store.state.value.failure.toString())
        Files.writeString(project.resolve("panel.kt"), "user correction")
        store.dispatch(Review(first.id, Decision.Inspect))
        val changes = assertNotNull(store.state.value.manualChanges)
        store.dispatch(Review(first.id, Decision.Skip, changes.keys, changes))
        assertNull(store.state.value.failure)
        val second = assertNotNull(store.state.value.waiting)
        assertEquals(1, agent.refinements)
        assertEquals(2, second.number)
        store.dispatch(Review(second.id, Decision.Edit))
        val current = assertNotNull(store.state.value.current)
        val revised = current.hypotheses.single().asDraftIn(current).copy(prompt = "Исправленная версия")
        store.dispatch(SkillAction.Commit(input.id, revised))
        assertNull(store.state.value.failure)
        val manual = assertNotNull(store.state.value.waiting)
        assertEquals(1, manual.number)
        val run = assertNotNull(store.state.value.run)
        assertEquals(1, run.spentRounds[manual.environment])
        store.dispatch(Review(manual.id, Decision.Skip))
        assertNull(store.state.value.failure)
        assertNull(store.state.value.waiting)
        assertNull(store.state.value.continuation)
        assertEquals(1, agent.refinements)
        assertEquals(0, agent.assessments)
        assertFalse(assertNotNull(store.state.value.run).isStable(manual.environment))
    }

    @Test
    fun manualRevisionPreservesBaselineAndContinuesOtherCards() = withAssistant { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val files = mapOf("AGENTS.md" to "Keep useful actions.")
        val card = input.hypotheses.single().copy(files = files)
        val other = Hypothesis("B", "Next", files = files)
        store.dispatch(SkillAction.Edit(input.copy(skipBaseline = false, hypotheses = listOf(card, other))))
        store.dispatch(SkillAction.Breakpoint(input.id, card.id, 1, true))
        store.dispatch(SkillAction.Start)
        val pending = assertNotNull(store.state.value.waiting, store.state.value.failure.toString())
        assertEquals(2, agent.workers)
        store.dispatch(Review(pending.id, Decision.Edit))
        val current = assertNotNull(store.state.value.current)
        val draft = card.asDraftIn(current).copy(prompt = "Revised")
        store.dispatch(SkillAction.Draft(input.id, draft))
        store.dispatch(SkillAction.Commit(input.id, draft))
        assertNull(store.state.value.failure)
        val next = assertNotNull(store.state.value.waiting)
        assertEquals(3, agent.workers)
        assertEquals(1, agent.assessments)
        store.dispatch(SkillAction.Breakpoint(input.id, card.id, 1, false))
        agent.assessmentScript = {
            """{"rows":[{"id":1,"level":3,"evidence":"verified"}],"regressions":[],"reportMarkdown":"OK"}"""
        }
        store.dispatch(Review(next.id, Decision.Skip))
        assertNull(store.state.value.failure)
        val complete = assertNotNull(store.state.value.run)
        assertEquals(listOf("baseline", card.id, other.id), complete.results.map { it.environment })
        assertEquals(4, agent.workers)
        assertEquals(2, agent.assessments)
        assertTrue(complete.results.all { it.restored })
        assertTrue(dao.list().single().breakpoints.isEmpty())
    }

    @Test
    fun settingsPersistIncludingDormantPoints() = withAssistant { connection, dao, agent, _ ->
        val first = store(connection, dao, agent)
        first.dispatch(SkillAction.Load)
        val input = assertNotNull(first.state.value.current)
        val card = input.hypotheses.single()
        first.dispatch(SkillAction.Edit(input.copy(repeats = 3, skipBaseline = false)))
        first.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        first.dispatch(SkillAction.Breakpoint(input.id, "baseline", enabled = false))
        first.dispatch(SkillAction.Edit(assertNotNull(first.state.value.current).copy(repeats = 1)))
        val restored = store(connection, dao, agent)
        restored.dispatch(SkillAction.Load)
        val saved = assertNotNull(restored.state.value.current)
        assertEquals(mapOf(card.id to setOf(1, 2, 3)), saved.breakpoints)
        restored.dispatch(SkillAction.Edit(saved.copy(repeats = 3)))
        assertEquals(saved.breakpoints, dao.list().single().breakpoints)
    }

    @Test
    fun closingEditorDoesNotPlanAnotherThroughRound() = withAssistant(true) { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val card = input.hypotheses.single().copy(throughRepeatLimit = 1)
        store.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(card))))
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val pending = assertNotNull(store.state.value.waiting)
        store.dispatch(Review(pending.id, Decision.Edit))
        store.dispatch(SkillAction.Navigate(SkillState.Step.Queue))
        val run = assertNotNull(store.state.value.run)
        assertEquals(1, run.plannedRepeats(card.id))
        assertEquals(1, run.completed)
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        assertEquals(1, assertNotNull(reopened.state.value.run).plannedRepeats(card.id))
        assertEquals("Продолжить исполнение", reopened.state.value.continuation?.label)
        assertEquals(1, agent.workers)
        assertEquals(0, agent.assessments)
        assertEquals(0, agent.refinements)
    }

    @Test
    fun unchangedHarnessCannotRestartEvenThroughDirectCommit() = withAssistant(true) { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val card = input.hypotheses.single()
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val pending = assertNotNull(store.state.value.waiting)
        store.dispatch(Review(pending.id, Decision.Edit))
        val draft = card.asDraftIn(input).copy(name = "Уточнение", description = "Новый заголовок",
            conversation = listOf(Hypothesis.Exchange("Вопрос", "Ответ")))
        store.dispatch(SkillAction.Draft(input.id, draft))
        store.dispatch(SkillAction.Commit(input.id, draft))
        assertEquals(1, agent.workers)
        assertEquals(1, dao.history(input.id).size)
        assertEquals(card.version, dao.list().single().hypotheses.single().version)
        assertEquals(pending.id, store.state.value.editingResult?.id)
        assertEquals(0, agent.assessments)
    }

    @Test
    fun identicalAutomaticProposalDoesNotScheduleAnotherWorker() = withAssistant(true) { connection, dao, agent, _ ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val card = input.hypotheses.single().copy(throughRepeatLimit = 1, prompt = "Версия 1")
        store.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(card))))
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        agent.unchangedRefinement = true
        agent.assessmentScript = {
            """{"rows":[{"id":1,"level":2,"evidence":"partial"}],"regressions":[],"reportMarkdown":"Review"}"""
        }
        store.dispatch(SkillAction.Start)
        val pending = assertNotNull(store.state.value.waiting)
        store.dispatch(Review(pending.id, Decision.Evaluate))
        val failure = assertNotNull(store.state.value.failure)
        assertEquals(ExecutionResult.Failure.Stage.Generation, failure.stage)
        assertEquals(1, agent.refinements)
        assertEquals(1, agent.workers)
        assertNull(store.state.value.waiting)
        assertEquals(1, dao.list().single().hypotheses.single().version)
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        val run = assertNotNull(reopened.state.value.run)
        assertEquals(1, run.visibleRepeats(card.id))
        assertTrue(run.nextCheckpoint()?.refine == true)
    }

    @Test
    fun continuingFromClosedEditorAdvancesToNextSelectedHypothesis() =
        withAssistant(true) { connection, dao, agent, _ ->
            val first = store(connection, dao, agent)
            first.dispatch(SkillAction.Load)
            val input = assertNotNull(first.state.value.current)
            val card = input.hypotheses.single()
            val second = Hypothesis("B", "Second", files = card.files)
            first.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(card, second))))
            first.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
            first.dispatch(SkillAction.Start)
            val pending = assertNotNull(first.state.value.waiting)
            first.dispatch(Review(pending.id, Decision.Edit))
            first.dispatch(SkillAction.Navigate(SkillState.Step.Queue))
            val resumed = store(connection, dao, agent)
            resumed.dispatch(SkillAction.Load)
            resumed.dispatch(assertNotNull(resumed.state.value.continuation).action)
            assertNull(resumed.state.value.failure)
            assertEquals(2, agent.workers)
            assertEquals(1, agent.assessments)
            val rows = assertNotNull(resumed.state.value.run).results
            assertEquals(listOf(card.id, second.id), rows.map { it.environment })
            assertEquals(pending.id, rows.first().id)
            assertNotNull(rows.first().quality)
            assertEquals(second.id, resumed.state.value.waiting?.environment)
            resumed.dispatch(Review(rows.last().id, Decision.Skip))
            assertNull(resumed.state.value.continuation)
        }

    @Test
    fun automaticallyRefinedVersionRunsBeforeNextHypothesisAndKeepsItsOwnBreakpoint() =
        withAssistant(true) { connection, dao, agent, _ ->
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val card = input.hypotheses.single().copy(throughRepeatLimit = 1, prompt = "Версия 1")
            val second = Hypothesis("B", "Next", files = card.files)
            store.dispatch(SkillAction.Edit(input.copy(hypotheses = listOf(card, second))))
            store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
            store.dispatch(SkillAction.Start)
            val original = assertNotNull(store.state.value.waiting)
            store.dispatch(Review(original.id, Decision.Edit))
            agent.assessmentScript = {
                """{"rows":[{"id":1,"level":2,"evidence":"tested"}],"regressions":[],"reportMarkdown":"OK"}"""
            }
            store.dispatch(SkillAction.ResumeEvaluation)
            assertNull(store.state.value.failure)
            val refined = assertNotNull(store.state.value.waiting)
            assertEquals(2, refined.variant?.version)
            assertEquals(1, agent.refinements)
            assertEquals(2, agent.workers)
            store.dispatch(Review(refined.id, Decision.Evaluate))
            assertNull(store.state.value.failure)
            val last = assertNotNull(store.state.value.waiting)
            assertEquals(second.id, last.environment)
            assertEquals(listOf("Версия 1", "Версия 2", "Next"), agent.prompts)
            store.dispatch(Review(last.id, Decision.Skip))
            assertNull(store.state.value.continuation)
        }

    @Test
    fun continueAfterEditingReplaysOnlySavedWorkerResult() = withAssistant(true) { connection, dao, agent, project ->
        val first = store(connection, dao, agent)
        first.dispatch(SkillAction.Load)
        val input = assertNotNull(first.state.value.current)
        first.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        val existing = project.resolve("notes.txt")
        Files.writeString(existing, "before\r\nunchanged\r\n")
        agent.onExecution = { view ->
            Files.writeString(view.resolve("notes.txt"), "after\r\nunchanged\r\n")
            Files.writeString(view.resolve("added.kt"), "no trailing newline")
        }
        first.dispatch(SkillAction.Start)
        val pending = assertNotNull(first.state.value.waiting, first.state.value.failure.toString())
        val series = assertNotNull(first.state.value.run).id
        first.dispatch(Review(pending.id, Decision.Edit))
        assertNull(first.state.value.failure)
        assertFalse(Files.exists(project.resolve("added.kt")))
        val reopened = store(connection, dao, agent)
        reopened.dispatch(SkillAction.Load)
        val command = assertNotNull(reopened.state.value.continuation)
        assertEquals("Продолжить исполнение", command.label)
        agent.onAssessment = { view ->
            assertFalse(view == project)
            assertEquals("after\r\nunchanged\r\n", Files.readString(view.resolve("notes.txt")))
            assertEquals("no trailing newline", Files.readString(view.resolve("added.kt")))
            assertEquals("Keep useful actions.", Files.readString(view.resolve("AGENTS.md")))
            assertEquals("message action", Files.readString(view.resolve("panel.kt")))
            assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        }
        agent.assessmentScript = { error("offline") }
        reopened.dispatch(command.action)
        assertNotNull(reopened.state.value.failure)
        assertEquals(command, reopened.state.value.continuation)
        assertNull(dao.guardFor(project.toString()))
        agent.assessmentScript = {
            """{"rows":[{"id":1,"level":2,"evidence":"checked"}],"regressions":[],"reportMarkdown":"OK"}"""
        }
        reopened.dispatch(command.action)
        assertNull(reopened.state.value.failure)
        val saved = assertNotNull(reopened.state.value.run)
        assertEquals(series, saved.id)
        val result = saved.results.single()
        assertEquals(pending.id, result.id)
        assertEquals(pending.response, result.response)
        assertEquals(pending.artifacts, result.artifacts)
        assertTrue(result.restored)
        assertNotNull(result.quality)
        assertNull(result.review)
        assertEquals(1, agent.workers)
        assertEquals(2, agent.assessments)
        assertEquals(0, agent.refinements)
        assertEquals(1, dao.history(input.id).size)
        assertEquals("before\r\nunchanged\r\n", Files.readString(existing))
        assertFalse(Files.exists(project.resolve("added.kt")))
        assertNull(dao.guardFor(project.toString()))
    }

    @Test
    fun evaluatorFilesAreIsolatedButEditsToExistingFilesStillBlockAssessment() =
        withAssistant(true) { connection, dao, agent, project ->
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val original = Files.writeString(project.resolve("untouched.kt"), "source")
            store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
            store.dispatch(SkillAction.Start)
            val pending = assertNotNull(store.state.value.waiting)
            store.dispatch(Review(pending.id, Decision.Edit))
            agent.assessmentScript = {
                """{"rows":[{"id":1,"level":2,"evidence":"tested"}],"regressions":[],"reportMarkdown":"OK"}"""
            }
            for (file in listOf("panel.kt", "untouched.kt")) {
                agent.onAssessment = { view -> Files.writeString(view.resolve(file), "modified by assessor") }
                store.dispatch(SkillAction.ResumeEvaluation)
                assertNotNull(store.state.value.failure, file)
                assertEquals(pending.id, store.state.value.editingResult?.id)
                assertEquals("source", Files.readString(original))
            }
            agent.onAssessment = { view ->
                val probe = Files.createDirectories(view.resolve("check-artifacts/harness"))
                Files.writeString(probe.resolve("Probe.kt"), "render()")
                Files.writeString(probe.parent.resolve("check.gradle"), "test")
            }
            store.dispatch(SkillAction.ResumeEvaluation)
            assertNull(store.state.value.failure)
            val result = assertNotNull(store.state.value.run).results.single()
            assertEquals(pending.id, result.id)
            assertEquals(pending.artifacts, result.artifacts)
            assertNotNull(result.quality)
            assertFalse(Files.exists(project.resolve("check-artifacts")))
            assertEquals("source", Files.readString(original))
            assertEquals(1, agent.workers)
            assertEquals(3, agent.assessments)
        }

    @Test
    fun missingCriterionCanBeCompletedWithoutReplacingAcceptedGradesOrRunningWorker() =
        withAssistant(true) { connection, dao, agent, _ ->
            val store = store(connection, dao, agent)
            store.dispatch(SkillAction.Load)
            val input = assertNotNull(store.state.value.current)
            val criterion = input.rubric.criteria.single()
            val second = criterion.copy(id = "another", title = "second")
            store.dispatch(SkillAction.Edit(input.copy(
                conflictPolicy = ConflictPolicy.Stop, rubric = input.rubric.copy(criteria = listOf(criterion, second)),
            )))
            agent.assessmentScript = {
                """{"rows":[{"id":1,"level":2,"evidence":"first"},
                    {"id":2,"level":null,"attempt":"verify-panel","evidence":"device unavailable",
                    "alternative":"probe-panel","alternativeResult":"simulator unavailable"}],
                    "regressions":[],"reportMarkdown":"Initial"}"""
            }
            store.dispatch(SkillAction.Start)
            assertNull(store.state.value.failure)
            val incomplete = assertNotNull(store.state.value.run).results.single()
            assertEquals(listOf(2, null), incomplete.levels)
            assertTrue(store.state.value.canCompleteAssessment(incomplete))
            agent.assessmentScript = {
                """{"rows":[{"id":1,"level":1,"evidence":"overwrite"},{"id":2,"level":3,"evidence":"measured"}],
                    "regressions":[],"reportMarkdown":"Follow-up"}"""
            }
            store.dispatch(SkillAction.CompleteAssessment(incomplete.id))
            assertNull(store.state.value.failure)
            val after = assertNotNull(dao.currentRun(input.id)).results.single()
            assertEquals(incomplete.id, after.id)
            assertEquals(incomplete.artifacts, after.artifacts)
            assertEquals(listOf(2, 3), after.levels)
            assertEquals("first", after.evidence.first())
            assertEquals("measured", after.evidence.last())
            assertNotNull(after.quality)
            assertEquals(1, agent.workers)
        }

    @Test
    fun skipAndContinueOnlyOnce() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val id = input.hypotheses.single().id
        store.dispatch(SkillAction.Edit(input.copy(repeats = 2)))
        store.dispatch(SkillAction.Breakpoint(input.id, id, 1, true))
        store.dispatch(SkillAction.Start)
        val row = assertNotNull(store.state.value.waiting, store.state.value.failure.toString())
        store.dispatch(Review(row.id, Decision.Skip))
        assertNull(store.state.value.failure)
        assertEquals(2, agent.workers)
        assertEquals(1, agent.assessments)
        val run = assertNotNull(store.state.value.run)
        assertEquals(ExecutionResult.Review.Skipped, run.results.first().review)
        assertNull(run.results.first().quality)
        assertEquals(run.results.last().quality, run.mean(id))
        assertNull(store.state.value.recommendation?.leader)
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
    }

    @Test
    fun editCreatesNewVersionAndStopsAtInheritedPoint() = withAssistant(true) { connection, dao, agent, project ->
        val store = store(connection, dao, agent)
        store.dispatch(SkillAction.Load)
        val input = assertNotNull(store.state.value.current)
        val card = input.hypotheses.single()
        store.dispatch(SkillAction.Breakpoint(input.id, enabled = true))
        store.dispatch(SkillAction.Start)
        val old = assertNotNull(store.state.value.waiting, store.state.value.failure.toString())
        store.dispatch(Review(old.id, Decision.Edit))
        assertNull(store.state.value.failure)
        assertEquals("initial", Files.readString(project.resolve("panel.kt")))
        val draft = card.asDraftIn(input).copy(prompt = "Changed prompt")
        store.dispatch(SkillAction.Commit(input.id, draft))
        assertNull(store.state.value.failure)
        val revised = assertNotNull(store.state.value.waiting)
        assertEquals(1, revised.number)
        assertEquals(2, agent.workers)
        assertEquals(0, agent.assessments)
        val versions = dao.history(input.id)
        assertEquals(2, versions.size)
        assertEquals(old.id, versions.last().results.single().id)
        assertEquals(2, versions.first().variantFor(revised)?.version)
        store.dispatch(Review(revised.id, Decision.Keep))
        assertNull(store.state.value.continuation)
        assertNull(dao.guardFor(project.toString()))
        assertEquals("message action", Files.readString(project.resolve("panel.kt")))
    }
}
