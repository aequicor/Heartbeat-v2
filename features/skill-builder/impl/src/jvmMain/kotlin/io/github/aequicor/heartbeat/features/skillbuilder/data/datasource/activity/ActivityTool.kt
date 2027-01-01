package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource.activity

import io.github.aequicor.heartbeat.features.aiengine.api.session.SessionTimelineItem.ToolCall
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallKind
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolCallStatus
import io.github.aequicor.heartbeat.features.aiengine.api.session.ToolOutput
import io.github.aequicor.heartbeat.features.aiengine.api.session.chatCommand
import io.github.aequicor.heartbeat.features.aiengine.api.session.chatSearchLinks
import io.github.aequicor.heartbeat.features.aiengine.api.session.chatSearchQuery
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.AgentDataSource.Companion.AssistantPhase
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Activity

private const val ShortCommand = 86
private val PowerShell = Regex("""(?i)^"?([a-z]:[\\/].*?[\\/])?(?:pwsh|powershell)(?:\.exe)?"?(?:\s|$)""")
private val ListDirectory = Regex("""(?i)(?:^|\s)-(?:Command|c)\s+["']?Get-ChildItem(?:\s|$)""")
private val FileListing = Regex("""(?i)^rg(?:\.exe)?\s+--files(?:\s|$)""")
private val ReadCommand = Regex("""^(?:cat|head|tail|sed|less|nl|bat)\s+""")
private val FileArgument = Regex("""(?:^|/|\s)([\p{L}\p{N}_.-]+\.\w{1,12})(?=['"\s;|&]|$)""")
private val SearchCommand = Regex("""^(?:rg|grep|ag)\s+(?:-[a-zA-Z-]+\s+)*(['"]?)([^'"|;&-][^'"|;&]*)\1""")
private val FileKinds = setOf(ToolCallKind.EDIT, ToolCallKind.MOVE, ToolCallKind.DELETE)

/** Some ACP agents send a bare "thinking" placeholder without a THINK kind. */
internal fun ToolCall.isReasoningMarker(): Boolean {
    if (kind == ToolCallKind.THINK) return true
    val generic = kind == null || kind == ToolCallKind.OTHER
    val noAction = command.isNullOrBlank() && paths.isEmpty() && inputPath == null && searchPattern == null
    return generic && noAction && output.isEmpty() && title.trim().equals("thinking", ignoreCase = true)
}

internal fun ToolCall.activity(previous: Activity?, directory: String, phase: String): Activity {
    val files = activityFiles(directory).ifEmpty { previous?.files.orEmpty() }
    val script = chatCommand().orEmpty()
    val command = if (phase == AssistantPhase) script else script.activityCommand(directory)
    val output = activityOutput()
    val detail = buildList {
        if (command.isNotEmpty()) add(command.commandReceipt())
        if (kind == ToolCallKind.SEARCH) addAll(searchDetails(previous))
        if (output.text.isNotEmpty()) add(output.text)
    }.joinToString("\n").ifBlank { previous?.detail.orEmpty() }
    val title = when {
        output.interrupted -> "Отменено через Ctrl+C"
        output.warning -> "В выводе есть ошибки"
        else -> caption(files, command)
    }
    val state = if (output.warning) "" else activityStatus()
    val label = if (phase == AssistantPhase && command.isNotEmpty()) {
        title.lineSequence().first().bounded(ShortCommand)
    } else title.activityTitle()
    return Activity("", phase, "tool", label, detail, state, files = files)
}

private fun ToolCall.searchDetails(previous: Activity?): List<String> {
    val query = chatSearchQuery()?.let { "Запрос · $it" }
        ?: previous?.detail?.lineSequence()?.firstOrNull { it.startsWith("Запрос · ") }
    return listOfNotNull(query) + chatSearchLinks()
}

private fun ToolCall.activityStatus(): String = when (status) {
    ToolCallStatus.PENDING -> "pending"
    ToolCallStatus.IN_PROGRESS -> "running"
    ToolCallStatus.COMPLETED -> "done"
    ToolCallStatus.FAILED -> "failed"
    ToolCallStatus.CANCELLED -> "cancelled"
}

// A continuation prompt distinguishes command lines from diagnostics in saved Activity.detail.
internal fun String.commandReceipt(): String = "$ " + replace("\n", "\n> ")

private fun ToolCall.caption(files: List<String>, command: String): String {
    val filename = files.firstOrNull()?.substringAfterLast('/')
    val pattern = chatSearchQuery()
        ?: SearchCommand.find(command)?.groupValues?.get(2)?.trim()
    return when {
        title == "mcp.cua_repl.js" -> action("Проверяет интерфейс", "Проверил интерфейс")
        kind in FileKinds || output.any { it is ToolOutput.Diff } -> editCaption(filename ?: "файл")
        FileListing.containsMatchIn(command) -> action("Запускает", "Выполнил", "поиск файлов (rg)")
        kind == ToolCallKind.SEARCH || pattern != null -> searchCaption(pattern)
        title.startsWith("List files") -> action("Смотрит список файлов", "Посмотрел список файлов", filename)
        kind == ToolCallKind.READ || ReadCommand.containsMatchIn(command) ->
            readCaption(filename, command)
        else -> otherCaption(command)
    }
}

private fun ToolCall.readCaption(filename: String?, command: String): String =
    action("Читает", "Прочитал", filename ?: FileArgument.find(command)?.groupValues?.get(1) ?: "файл")

private fun ToolCall.otherCaption(command: String): String = when {
    title.substringBefore(':') == "mcp__heartbeat__submit" -> action("Отправляет ответ", "Отправил ответ")
    kind == ToolCallKind.FETCH -> action("Загружает страницу", "Загрузил страницу")
    kind == ToolCallKind.SWITCH_MODE -> action("Меняет режим", "Изменил режим")
    PowerShell.containsMatchIn(command) -> if (ListDirectory.containsMatchIn(command)) {
        action("Смотрит список файлов", "Посмотрел список файлов")
    } else {
        action("Запускает", "Выполнил", "команду PowerShell")
    }
    kind == ToolCallKind.EXECUTE || command.isNotEmpty() ->
        action("Запускает", "Выполнил", command.ifBlank { "команду" }.bounded(ShortCommand))
    else -> action("Вызывает", "Вызвал", title.activityTitle().ifBlank { "инструмент" })
}

private fun ToolCall.searchCaption(pattern: String?): String {
    val query = pattern?.activityTitle()?.takeIf { it.isNotBlank() }?.let { "«$it»" }
    return if (query == null) action("Ищет файлы", "Завершил поиск")
    else action("Ищет", "Завершил поиск", query)
}

private fun ToolCall.editCaption(filename: String): String = when (kind) {
    ToolCallKind.DELETE -> action("Удаляет", "Удалил", filename)
    ToolCallKind.MOVE -> action("Перемещает", "Переместил", filename)
    else -> action("Редактирует", "Изменил", filename)
}

private fun ToolCall.action(active: String, complete: String, target: String? = null): String {
    val verb = when (status) {
        ToolCallStatus.COMPLETED -> complete
        ToolCallStatus.CANCELLED -> "Отменено"
        ToolCallStatus.FAILED -> "Ошибка"
        else -> active
    }
    return when {
        target == null -> verb
        status == ToolCallStatus.FAILED || status == ToolCallStatus.CANCELLED -> "$verb · $target"
        else -> "$verb $target"
    }
}
