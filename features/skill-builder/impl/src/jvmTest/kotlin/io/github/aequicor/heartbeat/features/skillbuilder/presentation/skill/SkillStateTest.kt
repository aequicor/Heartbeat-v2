package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.forRole
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.withCriteriaProfile
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkillStateTest {

    @Test
    fun engineWithoutModeIsReadyWithBlankMode() {
        assertTrue(choices(mode = "", supportsMode = false).isReady)
    }

    @Test
    fun engineWithModeRequiresSelectedMode() {
        assertFalse(choices(mode = "", supportsMode = true).isReady)
    }

    @Test
    fun engineWithSelectedModeIsReady() {
        assertTrue(choices(mode = "read-only", supportsMode = true).isReady)
    }

    @Test
    fun assessmentStageReadsTheAssessmentProfile() {
        val input = Experiment("project", engine = "exec", model = "exec-model")
            .withAssessment(EngineProfile("assess", "assess-model"))

        assertEquals("assess", SkillState.Stage.Assessment.profile(input).engine)
        assertEquals("exec", SkillState.Stage.Execution.profile(input).engine)
    }

    @Test
    fun evaluatorKeepsConfiguredModeAndSettingsAreReadOnlyWhileBusy() {
        val assessor = EngineProfile("assess", "assess-model", mode = "yolo")
        val input = Experiment("project", engine = "exec").withAssessment(assessor)

        assertEquals("yolo", input.forRole(evaluating = true).executionProfile.mode)

        val choice = SkillState.Choices(
            assessor, models = mapOf(), efforts = mapOf(), modes = mapOf("yolo" to "YOLO"), supportsMode = true,
        )
        val open = SkillState(
            settingsOpen = true,
            choices = SkillState.Stage.entries.associateWith { choice },
        )
        assertTrue(open.canSaveProfiles)
        assertFalse(open.copy(settingsReadOnly = true).canSaveProfiles)
        assertFalse(open.copy(busy = "Работа").canSaveProfiles)
    }

    @Test
    fun criteriaStageReadsTheCriteriaProfile() {
        val input = Experiment("project", engine = "exec")
            .withCriteriaProfile(EngineProfile("crit", "crit-model"))

        assertEquals("crit", SkillState.Stage.Criteria.profile(input).engine)
        assertEquals("exec", SkillState.Stage.Criteria.profile(Experiment("project", engine = "exec")).engine)
    }

    @Test
    fun busyStateAcceptsNavigationAndEditingButNotProcessOrProjectChanges() {
        val input = Experiment("project", prompt = "Задача")
        val hypothesis = Hypothesis("Гипотеза", "Задача")
        val busy = SkillState(current = input, busy = "Исполнение")

        assertTrue(busy.accepts(SkillAction.Navigate(Step.Hypotheses)))
        assertTrue(busy.accepts(SkillAction.ViewImage(null)))
        assertTrue(busy.accepts(SkillAction.Edit(input)))
        assertTrue(busy.accepts(SkillAction.Draft("project", hypothesis)))
        assertTrue(busy.accepts(SkillAction.Commit("project", hypothesis)))
        assertTrue(busy.accepts(SkillAction.Rubric.Remove("criterion")))
        assertTrue(busy.accepts(SkillAction.SavePromptTemplate(PromptStage.Execution, "Имя", "Текст")))

        assertFalse(busy.accepts(SkillAction.Select("other")))
        assertFalse(busy.accepts(SkillAction.Create("project")))
        assertFalse(busy.accepts(SkillAction.Check))
        assertFalse(busy.accepts(SkillAction.Apply("snapshot", "result")))
    }

    @Test
    fun runningSeriesAcceptsAllTabNavigationAndBlocksNewProcesses() {
        val input = Experiment("project", prompt = "Задача")
        val running = SkillState(
            current = input, busy = "Исполнение", seriesRunning = true,
            run = ExecutionSnapshot(input, "hash"),
        )

        Step.entries.forEach { assertTrue(running.accepts(SkillAction.Navigate(it))) }
        assertTrue(running.accepts(SkillAction.ViewImage(null)))
        assertTrue(running.accepts(SkillAction.LoadReportImages("execution")))

        assertFalse(running.accepts(SkillAction.Start))
        assertFalse(running.accepts(SkillAction.RunExperiment))
        assertFalse(running.accepts(SkillAction.Generate()))
        assertFalse(running.accepts(SkillAction.GenerateCriteria()))
    }

    @Test
    fun idleStateAcceptsAllActions() {
        val input = Experiment("project", prompt = "Задача")
        val idle = SkillState(current = input)

        assertTrue(idle.accepts(SkillAction.Navigate(Step.Queue)))
        assertTrue(idle.accepts(SkillAction.Select("other")))
        assertTrue(idle.accepts(SkillAction.Create("project")))
        assertTrue(idle.accepts(SkillAction.Apply("snapshot", "result")))
    }

    @Test
    fun automaticStepChangesDoNotOverrideAChosenTabWhileWorkRuns() {
        val busy = SkillState(step = Step.Hypotheses, busy = "Исполнение", pinnedStep = Step.Hypotheses)

        assertEquals(Step.Hypotheses, busy.autoStep(Step.Queue))
        assertEquals(Step.Queue, busy.copy(step = Step.Hypotheses, pinnedStep = null).autoStep(Step.Queue))
    }

    @Test
    fun draftChatStartsDuringBusyWorkButNotWhileFolderNeedsRecovery() {
        val input = Experiment("project", prompt = "Задача")
        val busy = SkillState(current = input, busy = "Исполнение", blocked = true)

        assertTrue(busy.acceptsDraftChat(input.id))
        assertFalse(busy.copy(busy = null).acceptsDraftChat(input.id))
        assertFalse(busy.acceptsDraftChat("other"))
        assertFalse(busy.copy(settingsOpen = true).acceptsDraftChat(input.id))
    }

    private fun choices(mode: String, supportsMode: Boolean): SkillState.Choices = SkillState.Choices(
        EngineProfile("dsh", mode = mode),
        models = mapOf(),
        efforts = mapOf(),
        supportsMode = supportsMode,
    )
}
