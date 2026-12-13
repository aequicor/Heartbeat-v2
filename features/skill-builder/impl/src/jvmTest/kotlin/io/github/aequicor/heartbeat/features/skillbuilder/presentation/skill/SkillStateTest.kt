package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.EngineProfile
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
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
    fun criteriaStageReadsTheCriteriaProfile() {
        val input = Experiment("project", engine = "exec")
            .withCriteriaProfile(EngineProfile("crit", "crit-model"))

        assertEquals("crit", SkillState.Stage.Criteria.profile(input).engine)
        assertEquals("exec", SkillState.Stage.Criteria.profile(Experiment("project", engine = "exec")).engine)
    }

    private fun choices(mode: String, supportsMode: Boolean): SkillState.Choices = SkillState.Choices(
        EngineProfile("dsh", mode = mode),
        models = mapOf(),
        efforts = mapOf(),
        supportsMode = supportsMode,
    )
}
