package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Source text of one inserted element plus the caret and selection it should leave behind. */
internal data class PlantUmlSnippet(
    val text: String,
    val caretOffset: Int = text.length,
    val selectionEndOffset: Int = caretOffset,
)

internal enum class PlantUmlParticipantKind(val keyword: String, val label: String) {

    Participant("participant", "Участник"),
    Actor("actor", "Актор"),
    Boundary("boundary", "Граница"),
    Control("control", "Контроллер"),
    Entity("entity", "Сущность"),
    Database("database", "База данных"),
    Collections("collections", "Коллекции"),
    Queue("queue", "Очередь"),
}

internal enum class PlantUmlMessageArrow(val token: String, val label: String) {

    Solid("->", "Сплошная"),
    Dashed("-->", "Пунктирная"),
    Thin("->>", "Тонкая"),
    Return("-->>", "Возврат"),
}

internal enum class PlantUmlNotePosition(val token: String, val label: String) {

    Over("over", "Над участником"),
    Left("left of", "Слева"),
    Right("right of", "Справа"),
}

internal enum class PlantUmlGroupKind(val keyword: String, val label: String) {

    Alt("alt", "alt — ветвление"),
    Opt("opt", "opt — вариант"),
    Loop("loop", "loop — цикл"),
    Par("par", "par — параллельно"),
    Group("group", "group — группа"),
}

internal enum class PlantUmlLifecycleAction(val keyword: String, val label: String) {

    Activate("activate", "Активировать"),
    Deactivate("deactivate", "Деактивировать"),
    Create("create", "Создать"),
    Destroy("destroy", "Удалить"),
}

internal enum class PlantUmlClassKind(val keyword: String, val label: String) {

    Class("class", "Класс"),
    Interface("interface", "Интерфейс"),
    Enum("enum", "Перечисление"),
    Abstract("abstract class", "Абстрактный класс"),
}

internal fun participantSnippet(kind: PlantUmlParticipantKind, name: String, alias: String): PlantUmlSnippet {
    val display = name.trim().plantUmlReference()
    val aliasName = alias.trim().takeIf { it.isNotEmpty() }
    val declaration = listOfNotNull(kind.keyword, display, aliasName?.let { "as $it" }).joinToString(" ")
    return PlantUmlSnippet(declaration)
}

internal fun messageSnippet(
    from: String,
    to: String,
    arrow: PlantUmlMessageArrow,
    text: String,
): PlantUmlSnippet {
    val body = text.trim().ifEmpty { "сообщение" }
    val line = "${from.trim().plantUmlReference()} ${arrow.token} ${to.trim().plantUmlReference()} : $body"
    val start = line.length - body.length
    return if (text.isBlank()) {
        PlantUmlSnippet(line, caretOffset = start, selectionEndOffset = line.length)
    } else {
        PlantUmlSnippet(line)
    }
}

internal fun noteSnippet(position: PlantUmlNotePosition, target: String, text: String): PlantUmlSnippet {
    val body = text.trim().ifEmpty { "заметка" }
    val line = "note ${position.token} ${target.trim().plantUmlReference()} : $body"
    val start = line.length - body.length
    return if (text.isBlank()) {
        PlantUmlSnippet(line, caretOffset = start, selectionEndOffset = line.length)
    } else {
        PlantUmlSnippet(line)
    }
}

internal fun groupSnippet(kind: PlantUmlGroupKind, label: String, selection: String): PlantUmlSnippet {
    val title = label.trim().ifEmpty { if (kind == PlantUmlGroupKind.Group) "Группа" else "" }
    val header = listOf(kind.keyword, title).filter { it.isNotEmpty() }.joinToString(" ")
    val text = "$header\n${selection.trim('\n')}\nend"
    return PlantUmlSnippet(text, caretOffset = header.length + 1)
}

internal fun lifecycleSnippet(action: PlantUmlLifecycleAction, target: String): PlantUmlSnippet =
    PlantUmlSnippet("${action.keyword} ${target.trim().plantUmlReference()}")

internal fun dividerSnippet(label: String): PlantUmlSnippet {
    val title = label.trim().ifEmpty { "Разделитель" }
    return PlantUmlSnippet("== $title ==")
}

internal fun classSnippet(kind: PlantUmlClassKind, name: String): PlantUmlSnippet {
    val type = name.trim().plantUmlReference()
    val header = "${kind.keyword} $type {"
    val member = when (kind) {
        PlantUmlClassKind.Class -> "поле"
        PlantUmlClassKind.Interface -> "метод()"
        PlantUmlClassKind.Enum -> "ЗНАЧЕНИЕ"
        PlantUmlClassKind.Abstract -> "поле"
    }
    val marker = if (kind == PlantUmlClassKind.Enum) "" else "+ "
    val members = if (kind == PlantUmlClassKind.Class || kind == PlantUmlClassKind.Abstract) {
        "  $marker$member\n  + метод()"
    } else {
        "  $marker$member"
    }
    val text = "$header\n$members\n}"
    val start = header.length + 3 + marker.length
    return PlantUmlSnippet(text, caretOffset = start, selectionEndOffset = start + member.length)
}

internal fun commentSnippet(text: String): PlantUmlSnippet {
    val commented = text.trim().lines().joinToString("\n") { "' $it" }
    return PlantUmlSnippet(commented)
}

/** Inserts [snippet] as a separate line and keeps the surrounding text intact. */
internal fun TextFieldValue.insertPlantUml(snippet: PlantUmlSnippet): TextFieldValue {
    val start = if (selection.collapsed) insertionPoint() else selection.min
    val end = if (selection.collapsed) start else selection.max
    val before = text.substring(0, start)
    val after = text.substring(end)
    val leading = if (before.isEmpty() || before.endsWith('\n')) "" else "\n"
    val trailing = if (after.startsWith('\n')) "" else "\n"
    val snippetStart = before.length + leading.length
    val caret = (snippetStart + snippet.caretOffset.coerceIn(0, snippet.text.length))
    val selectionEnd = (snippetStart + snippet.selectionEndOffset.coerceIn(0, snippet.text.length))
        .coerceAtLeast(caret)
    return copy(
        text = before + leading + snippet.text + trailing + after,
        selection = TextRange(caret, selectionEnd),
        composition = null,
    )
}

internal fun initialPlantUmlValue(source: String): TextFieldValue {
    val text = normalizePlantUmlSource(source)
    val caret = PlantUmlEnd.find(text)?.range?.first ?: text.length
    return TextFieldValue(text, TextRange(caret))
}

private fun TextFieldValue.insertionPoint(): Int {
    val caret = selection.start
    val lineStart = text.lastIndexOf('\n', caret - 1) + 1
    val lineEnd = text.indexOf('\n', caret).takeUnless { it == -1 } ?: text.length
    val closing = PlantUmlEnd.find(text)?.range?.first
    return when {
        closing != null && caret >= closing -> closing
        caret == lineStart -> caret
        else -> lineEnd
    }
}

/** Participant aliases declared in the source, so message and note forms can offer real names. */
internal fun plantUmlParticipants(source: String): List<String> =
    source.lineSequence()
        .mapNotNull { participantName(it) }
        .distinct()
        .take(MaxParticipants)
        .toList()

/** Line endings are normalized before editing: the editor always produces a single line-feed dialect. */
internal fun normalizePlantUmlSource(source: String): String = source.replace("\r\n", "\n").replace('\r', '\n')

private fun participantName(line: String): String? {
    val match = ParticipantDeclaration.find(line) ?: return null
    return match.groupValues[3].takeIf { it.isNotEmpty() }
        ?: match.groupValues[1].takeIf { it.isNotEmpty() }
        ?: match.groupValues[2].takeIf { it.isNotEmpty() }
}

private fun String.plantUmlReference(): String =
    if (isEmpty() || all { it.isLetterOrDigit() || it == '_' }) this else "\"${replace("\"", "\\\"")}\""

private const val MaxParticipants = 16
private val PlantUmlEnd = Regex("""(?im)^[ \t]*@end\w+\b""")
private val ParticipantDeclaration = Regex(
    """^\s*(?:participant|actor|boundary|control|entity|database|collections|queue)\s+""" +
        """(?:"([^"]*)"|([^\s#\[]+))(?:\s+as\s+([^\s#\[]+))?""",
    RegexOption.IGNORE_CASE,
)
