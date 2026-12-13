package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SkillFailureStatusTest {

    private val failure = ExecutionResult.Failure(
        stage = ExecutionResult.Failure.Stage.Capture,
        message = "В проекте есть изменения без подтверждения агента.",
        hint = "Повторите запуск.",
        at = "12:00:00",
    )

    @Test
    fun operationFailureDrivesTheStatusBar() {
        val status = SkillState(failure = failure).status()

        assertEquals(SkillStatusTone.Error, status.tone)
        assertEquals("Ошибка · Сохранение артефактов", status.title)
        assertEquals(failure.message, status.detail)
        assertTrue(status.details)
    }

    @Test
    fun interruptedRepeatIsVisibleEvenWithoutAnOperationFailure() {
        val result = ExecutionResult("execution", "baseline", 1, failure = failure)
        val snapshot = ExecutionSnapshot(Experiment("project"), "fingerprint", results = listOf(result))

        val status = SkillState(run = snapshot).status()

        assertEquals(SkillStatusTone.Warning, status.tone)
        assertEquals("Незавершённые повторы · 1", status.title)
        assertEquals("Завершено 0 из 1", status.detail)
    }

    @Test
    fun legacyInterruptedRepeatDoesNotOfferMissingDetails() {
        val result = ExecutionResult(
            "execution",
            "baseline",
            1,
            evidence = listOf("Проверка прервана. Доказательства неполные"),
        )
        val snapshot = ExecutionSnapshot(Experiment("project"), "fingerprint", results = listOf(result))

        val status = SkillState(run = snapshot).status()

        assertEquals(SkillStatusTone.Warning, status.tone)
        assertEquals("Незавершённые повторы · 1", status.title)
        assertTrue(!status.details)
    }

    @Test
    fun failureLogFallsBackToTheStoredLogLine() {
        assertEquals(listOf(failure.logLine), SkillState(failure = failure).failureLog())
        assertEquals(
            listOf("Исполнение · старт", "Оценка · старт"),
            SkillState(failure = failure, log = listOf("Исполнение · старт", "Оценка · старт")).failureLog(),
        )
    }
}
