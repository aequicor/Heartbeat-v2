package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ExecutionFailureTest {

    @Test
    fun mentioningARequestDoesNotImplyADeliveryFailure() {
        val stage = ExecutionResult.Failure.Stage.Generation
        val parse = failureOf(stage, IllegalStateException("Не удалось распознать гипотезу. Повторите запрос."))
        assertTrue("доставк" !in parse.hint.orEmpty())
        val delivery = failureOf(stage, IllegalStateException("Доставка ответа не подтверждена."))
        assertTrue("доставк" in assertNotNull(delivery.hint))
    }

    @Test
    fun providerConnectionErrorPointsToTheSelectedProvider() {
        val reason = "Internal error: turn failed: Не удалось подключиться к провайдеру ИИ."
        val failure = failureOf(ExecutionResult.Failure.Stage.Execute, IllegalStateException("Ошибка агента. $reason"))
        assertTrue("поставщик" in assertNotNull(failure.hint))
        assertTrue(reason in failure.technical)
    }

    @Test
    fun keepsTheStoppingStageAndTheCauseChain() {
        val cause = IllegalStateException(
            "В проекте есть изменения без подтверждения агента. Файлы: src/App.kt. Проверка остановлена.",
        )

        val failure = failureOf(ExecutionResult.Failure.Stage.Capture, cause)

        assertEquals(ExecutionResult.Failure.Stage.Capture, failure.stage)
        assertEquals(ExecutionResult.Failure.Kind.Error, failure.kind)
        assertTrue(failure.message.contains("без подтверждения агента"))
        assertTrue(failure.technical.contains("IllegalStateException"))
        val hint = assertNotNull(failure.hint)
        assertTrue(hint.contains("не удалось связать"))
    }

    @Test
    fun cancellationUsesTheCancelledKind() {
        val failure = failureOf(
            ExecutionResult.Failure.Stage.Execute,
            CancellationException("Запуск остановлен пользователем."),
        )

        assertEquals(ExecutionResult.Failure.Kind.Cancelled, failure.kind)
        assertEquals(ExecutionResult.Failure.Stage.Execute, failure.stage)
    }

    @Test
    fun internalCoroutineCancellationUsesTheReadableMessage() {
        val failure = failureOf(
            ExecutionResult.Failure.Stage.Execute,
            CancellationException("LazyStandaloneCoroutine was cancelled"),
        )

        assertEquals(ExecutionResult.Failure.Kind.Cancelled, failure.kind)
        assertEquals("Запуск остановлен.", failure.message)
        assertTrue(failure.technical.contains("LazyStandaloneCoroutine"))
    }

    @Test
    fun explainsHowToSelectAProjectForFileChanges() {
        val failure = failureOf(
            ExecutionResult.Failure.Stage.Generation,
            IllegalStateException("Для изменения файлов нужен выбранный проект."),
        )

        assertTrue(assertNotNull(failure.hint).contains("папку проекта"))
    }

    @Test
    fun explainsHowToRecoverFromAMissingWriteJournal() {
        val failure = failureOf(
            ExecutionResult.Failure.Stage.Generation,
            IllegalStateException("Для изменения файлов нужен журнал восстановления."),
        )

        assertTrue(assertNotNull(failure.hint).contains("снимите блокировку"))
    }

    @Test
    fun redactsSecretsFromStoredDetails() {
        val failure = failureOf(
            ExecutionResult.Failure.Stage.Evaluate,
            IllegalStateException("token api_key=abcdefghijklmnop"),
        )

        assertTrue(failure.message.contains("[скрыто]"))
        assertTrue(failure.technical.contains("[скрыто]"))
    }
}
