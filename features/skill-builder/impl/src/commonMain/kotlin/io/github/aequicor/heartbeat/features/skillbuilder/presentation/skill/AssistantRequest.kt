package io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill

import io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor.WizardKind

// A setup grant covers generation only. A run needs a separate user instruction.
private val WorkRequest = Regex(
    """(?:^|[.,!?:;\n]|\s(?:и|потом|затем|and|then)\s+)\s*""" +
        """(?:(?:пожалуйста|давай|можешь|можете|please|can you|could you)\s+)?""" +
        """(?:(?:запусти|перезапусти|прогони|проверь|проведи|повтори|протестируй|подготовь|сделай|""" +
        """сгенерируй|создай|сформируй|доработай|исправь|обнови|измени|добавь|пересоздай)(?:те)?|""" +
        """run|rerun|restart|test|verify|generate|regenerate|create|fix|update|change|add)(?!\p{L})""",
    RegexOption.IGNORE_CASE,
)

private val NoRun = Regex(
    """(?:^|\s)(?:без (?:запуск|прогон)|не (?:запуска|перезапуска|прогоня)|""" +
        """(?:do not|don't|without) (?:run|test|start))""",
    RegexOption.IGNORE_CASE,
)

private val RunRequest = Regex(
    """(?:^|[.,!?:;]|\s(?:и|затем|потом|and|then)\s+)\s*(?:пожалуйста\s+|please\s+)?""" +
        """(?:запусти|перезапусти|прогони|возобнови|опубликуй|проведи пробный|""" +
        """run|start|rerun|resume|publish)(?!\p{L})""",
    RegexOption.IGNORE_CASE,
)

internal fun String.requestsRun(): Boolean = !NoRun.containsMatchIn(this) && RunRequest.containsMatchIn(trim())

internal fun WizardKind.needsWorkRequest(
    text: String,
    preparing: Boolean = AssistantSetup.next(null, text) != null,
): Boolean = when (this) {
    WizardKind.Trial -> if (preparing) !text.requestsRun()
    else NoRun.containsMatchIn(text) || AssistantSetup.limited(text) || !WorkRequest.containsMatchIn(text.trim())
    WizardKind.GenerateHypotheses, WizardKind.GenerateCriteria ->
        AssistantSetup.limited(text) || !preparing && !WorkRequest.containsMatchIn(text.trim())
    else -> false
}

internal fun WizardKind.clarifyWork(): AssistantMessage {
    val action = when (this) {
        WizardKind.GenerateHypotheses -> "Сгенерируй гипотезы"
        WizardKind.GenerateCriteria -> "Сгенерируй критерии"
        else -> "Проверь в пробном запуске"
    }
    return AssistantMessage(
        text = "Как продолжить работу с экспериментом?",
        options = listOf("Оцени по имеющимся данным", action),
    )
}
