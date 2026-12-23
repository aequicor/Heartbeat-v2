package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals

class ProgressFeedTest {

    @Test
    fun savedAssessmentOmitsOnlyTheBareThinkingMarker() {
        val marker = Activity("1", "Оценка", "tool", "Ошибка · thinking", status = "failed")
        val diagnostic = marker.copy(id = "2", detail = "Код выхода · 1")
        val file = marker.copy(id = "3", files = listOf("thinking"))
        val message = marker.copy(id = "4", kind = "message")
        val error = marker.copy(id = "5", title = "Ошибка · сборка")
        val events = listOf(marker, diagnostic, file, message, error)
        val failure = ExecutionResult.Failure(ExecutionResult.Failure.Stage.Evaluate, message = "Нет ответа")
        val result = ExecutionResult("run", "baseline", 1, activity = events, failure = failure)
        val snapshot = ExecutionSnapshot(Experiment("project"), "hash", results = listOf(result))
        val feed = SkillState(run = snapshot).repeatFeed("baseline", 1)

        assertEquals(listOf(diagnostic, file, message, error), feed.events)
        assertEquals(failure, feed.failure)
        assertEquals(events, result.activity)
    }

    @Test
    fun generationFeedShowsTheHypothesesPrompt() {
        val state = SkillState(
            current = Experiment("project", prompt = "Build a sandbox"),
            runningStage = SkillState.Stage.Generation,
        )

        val feed = state.currentFeed()

        assertEquals("Промпт · Гипотезы", feed.taskLabel)
        assertEquals(checkNotNull(state.current).render(PromptStage.Hypotheses).text, feed.task)
    }

    @Test
    fun researchFeedShowsTheResearchPromptWhileTheSeriesIsPrepared() {
        val research = "Build a sandbox\n\nComplete project discovery once"
        val state = SkillState(
            current = Experiment("project", prompt = "Build a sandbox"),
            runningStage = SkillState.Stage.Preparation, busy = "Исследование проекта перед серией",
            seriesPreparation = SkillState.SeriesPreparation(research),
        )

        val feed = state.currentFeed()

        assertEquals("Промпт · Исследование проекта", feed.taskLabel)
        assertEquals(research, feed.task)
        assertEquals("Исследование проекта перед серией", feed.status)
        assertEquals(true, feed.live)
    }
}
