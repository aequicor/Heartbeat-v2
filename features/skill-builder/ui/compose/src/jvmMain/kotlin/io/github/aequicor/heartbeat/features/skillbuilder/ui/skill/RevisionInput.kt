package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val InputHint = "Что ещё изменить?"
private const val SuggestionCount = 4
private const val ComposerLines = 6
private val Commands = mapOf(
    "/причина" to "Разбери причину ошибки в инструкциях гипотезы. ",
    "/сравнить" to "Сравни изменения с предыдущей версией гипотезы. ",
    "/проверить" to "Проверь, нет ли в гипотезе противоречий. ",
    "/исправить" to "Предложи изменения харнесса по результату проверки. ",
)

private fun suggestions(token: String, files: List<String>): List<String> = when {
    token.startsWith('@') -> files.asSequence().filter { it.contains(token.drop(1), ignoreCase = true) }
        .take(SuggestionCount).map { "@$it" }.toList()
    token.startsWith('/') -> Commands.keys.filter { it.startsWith(token, ignoreCase = true) }
    else -> listOf()
}

@Composable
internal fun RevisionInput(
    text: String,
    active: Boolean,
    canSend: Boolean,
    source: MutableInteractionSource,
    files: List<String>,
    onText: (String) -> Unit,
    onSend: () -> Unit,
) {
    val authoringInk = Tokens.current
    var field by remember(active) { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val value = field.copy(text = text)
    val cursor = value.selection.start
    val token = text.take(cursor).takeLastWhile { !it.isWhitespace() }
    var closed by remember(token) { mutableStateOf(false) }
    val options = remember(token, files, closed, value.selection) {
        if (closed || !value.selection.collapsed) listOf() else suggestions(token, files)
    }
    var selected by remember(options) { mutableIntStateOf(0) }

    fun update(next: TextFieldValue) {
        field = next
        if (next.text != text) onText(next.text)
    }

    fun choose(item: String) {
        val replacement = Commands[item] ?: if (' ' in item) "@\"${item.drop(1)}\" " else "$item "
        val start = cursor - token.length
        update(TextFieldValue(text.replaceRange(start, cursor, replacement), TextRange(start + replacement.length)))
    }

    options.forEachIndexed { index, item ->
        val color = if (index == selected) authoringInk.SelectionSurface else Color.Transparent
        SkillText(item, Modifier.fillMaxWidth().background(color, SkillUi.shape).clickable { choose(item) }
            .padding(Layout.Space), size = 13)
    }
    AuroraEditor(
        value = value, onValueChange = ::update,
        enabled = !active, interactionSource = source, maxLines = ComposerLines,
        textStyle = HbTypography.Body.copy(color = authoringInk.InputsInk, fontSize = Tokens.BodySize),
        modifier = Modifier.fillMaxWidth().heightIn(min = Tokens.InputsCountHeight)
            .padding(Layout.SmallGap).skillFocus().semantics { contentDescription = InputHint }
            .onPreviewKeyEvent { event ->
                event.handleComposerKey(
                    options, selected, canSend, { selected = it }, { closed = true }, ::choose, onSend,
                )
            },
        decorationBox = { inner ->
            Box {
                if (text.isEmpty()) SkillText(if (active) "Ждём ответа…" else InputHint,
                    color = authoringInk.FieldMuted)
                inner()
            }
        },
    )
}

private fun KeyEvent.handleComposerKey(
    options: List<String>,
    selected: Int,
    canSend: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onChoose: (String) -> Unit,
    onSend: () -> Unit,
): Boolean {
    if (type != KeyEventType.KeyDown || isShiftPressed) return false
    return when (key) {
        Key.Enter, Key.NumPadEnter -> {
            if (options.isNotEmpty()) onChoose(options[selected]) else if (canSend) onSend()
            true
        }
        else -> options.isNotEmpty() && handleSuggestionKey(options, selected, onSelect, onDismiss, onChoose)
    }
}

private fun KeyEvent.handleSuggestionKey(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    onChoose: (String) -> Unit,
): Boolean {
    when (key) {
        Key.Escape -> onDismiss()
        Key.DirectionDown -> onSelect((selected + 1) % options.size)
        Key.DirectionUp -> onSelect((selected - 1).mod(options.size))
        Key.Tab -> onChoose(options[selected])
        else -> return false
    }
    return true
}
