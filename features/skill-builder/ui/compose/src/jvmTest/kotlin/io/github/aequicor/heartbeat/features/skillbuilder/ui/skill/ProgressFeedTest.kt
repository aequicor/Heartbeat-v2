package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProgressFeedTest {

    @Test
    fun generationFeedShowsTheHypothesesPrompt() {
        val state = SkillState(
            current = Experiment("project", prompt = "Build a sandbox"),
            runningStage = SkillState.Stage.Generation,
        )

        val feed = state.currentFeed()

        assertEquals("Промпт · Гипотезы", feed.taskLabel)
        assertTrue(feed.task.contains("НЕ выполняй задачу"))
    }
}
