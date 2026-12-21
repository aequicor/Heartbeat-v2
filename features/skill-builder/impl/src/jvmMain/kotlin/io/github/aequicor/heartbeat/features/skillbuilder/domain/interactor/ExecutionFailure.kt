package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.isProviderConnectionError
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.redactSecrets
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.cancellation.CancellationException

private const val MessageLimit = 600
private const val TechnicalLimit = 1_400
private const val MaxCauseDepth = 6
private val Clock = DateTimeFormatter.ofPattern("HH:mm:ss")

/** Carries a persisted failure through the call stack without losing its stage or recovery hint. */
internal class StructuredFailureException(
    val failure: ExecutionResult.Failure,
    override val cause: Throwable,
) : Exception(failure.message, cause)

internal fun failureOf(
    stage: ExecutionResult.Failure.Stage,
    cause: Throwable,
    at: String = LocalTime.now().format(Clock),
): ExecutionResult.Failure {
    val cancelled = cause is CancellationException
    val detail = cause.message.orEmpty().clean()
    val message = when {
        cancelled -> detail.takeIf { it.isNotBlank() && !it.isCoroutineCancellation() } ?: "Запуск остановлен."
        else -> detail.ifBlank { "Не удалось завершить операцию." }
    }.take(MessageLimit)
    return ExecutionResult.Failure(
        stage = stage,
        kind = if (cancelled) ExecutionResult.Failure.Kind.Cancelled else ExecutionResult.Failure.Kind.Error,
        message = message,
        hint = failureHint(stage, message, cancelled),
        technical = technical(cause),
        at = at,
        retryable = true,
    )
}

internal fun Throwable.asStructuredFailure(failure: ExecutionResult.Failure): Throwable =
    if (this is CancellationException) this else StructuredFailureException(failure, this)

private fun technical(cause: Throwable): String =
    generateSequence(cause) { it.cause }
        .take(MaxCauseDepth)
        .joinToString("\n") { error ->
            val name = error::class.simpleName ?: error::class.qualifiedName ?: "Throwable"
            val message = error.message.orEmpty().clean().take(MessageLimit)
            if (message.isBlank()) name else "$name: $message"
        }
        .clean()
        .take(TechnicalLimit)

private fun String.clean(): String = lineSequence()
    .map(String::trim)
    .filter(String::isNotBlank)
    .joinToString(" ")
    .redactSecrets()

private fun String.isCoroutineCancellation(): Boolean {
    val lower = lowercase()
    return "was cancelled" in lower || "coroutine" in lower && "cancel" in lower
}

@Suppress("CyclomaticComplexMethod") // One readable decision table over known failure messages.
private fun failureHint(
    stage: ExecutionResult.Failure.Stage,
    message: String,
    cancelled: Boolean,
): String? {
    if (cancelled) return "Проверьте восстановление окружения и запустите повтор заново."
    val lower = message.lowercase()
    return when {
        message.isProviderConnectionError() ->
            "Проверьте доступность выбранного поставщика ИИ, адрес API и ключ в настройках движка. " +
                "Проверьте эту же модель в чате."
        "cfapi" in lower && "список файлов" in lower ->
            "Проверьте доступ к указанной папке. Если это кэш или результат сборки, исключите её из снимка."
        "без подтверждения агента" in lower || "неподтвержд" in lower ||
            "внесены изменения в папку проекта" in lower ->
            "Агент изменил файлы, которые не удалось связать с его отчётом. " +
                "Откройте журнал, проверьте перечисленные файлы и повторите запуск."
        "слишком много файлов" in lower || "проект слишком большой" in lower ->
            "Рабочая папка больше предела журнала восстановления. Исключите каталоги сборки и кешей."
        "файл слишком большой" in lower ->
            "Один из файлов превышает допустимый размер для безопасного снимка."
        "символическ" in lower ->
            "Уберите символические ссылки из рабочей папки или исключите их каталог."
        "связь с агентом" in lower || "сессия" in lower && "закры" in lower ->
            "Проверьте подключение движка и состояние сессии, затем повторите запуск."
        "нет ответа агента" in lower || "не завершил задачу" in lower ->
            "Откройте журнал исполнения: агент завершил сессию без итогового ответа."
        "доставка ответа" in lower || "доставка запроса" in lower ->
            "Проверьте статус доставки запроса. Не отправляйте ответ повторно без подтверждения."
        "папк" in lower && ("занят" in lower || "измен" in lower) ->
            "Откройте проверку окружения и восстановите рабочую папку перед новым запуском."
        "не удалось подключить движок" in lower || "учётную запись" in lower ->
            "Проверьте подключение и учётную запись движка в настройках агента."
        "секрет" in lower ->
            "Уберите секреты из запроса или вложений и повторите операцию."
        "нужен выбранный проект" in lower ->
            "Выберите папку проекта в шапке эксперимента и повторите генерацию."
        "журнал восстановления" in lower ->
            "Папка проекта занята другим запуском, либо прошлая генерация не закрыла журнал. " +
                "Откройте проверку окружения и снимите блокировку, затем повторите генерацию."
        else -> when (stage) {
            ExecutionResult.Failure.Stage.Capture ->
                "Проверьте журнал и изменённые файлы. Если ошибка повторяется, сузьте набор изменений."
            ExecutionResult.Failure.Stage.Evaluate ->
                "Повторите оценку после проверки ответа исполнителя и настроек оценивающего агента."
            ExecutionResult.Failure.Stage.Execute ->
                "Проверьте журнал исполнения, доступ к движку и права на рабочую папку."
            ExecutionResult.Failure.Stage.Restore ->
                "Откройте проверку окружения. Не запускайте новую серию до подтверждения восстановления."
            else -> null
        }
    }
}
