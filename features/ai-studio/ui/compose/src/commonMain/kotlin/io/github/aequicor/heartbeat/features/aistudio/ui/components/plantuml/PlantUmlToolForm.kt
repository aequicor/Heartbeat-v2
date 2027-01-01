package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraText
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorPrimary
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorSelect
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.DiagramEditorLayout as Editor
import ru.aequicor.uikit.workspace.ImageEditorLayout as ImageEditor
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun PlantUmlToolForm(
    tool: PlantUmlTool,
    participants: List<String>,
    selection: String,
    onInsert: (PlantUmlSnippet) -> Unit,
) {
    val workspaceInk = Colors.current
    val fields = remember(tool) { ToolFields(tool, participants) }
    val snippet = fields.snippet(selection)
    FlowRow(
        Modifier.fillMaxWidth().background(workspaceInk.WorkHover)
            .heightIn(min = Editor.ToolSettingsHeight)
            .padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
        horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        PlantUmlToolFields(fields, participants)
        ImageEditorPrimary(
            label = "Вставить",
            onClick = { snippet?.let(onInsert) },
            enabled = snippet != null,
            modifier = Modifier.width(Editor.ToolActionWidth),
        )
    }
}

private class ToolFields(val tool: PlantUmlTool, participants: List<String>) {

    private val needsParticipant = when (tool) {
        PlantUmlTool.Message, PlantUmlTool.Note, PlantUmlTool.Lifecycle -> true
        else -> false
    }

    var text by mutableStateOf("")
    var first by mutableStateOf(if (needsParticipant) participants.firstOrNull().orEmpty() else "")
    var second by mutableStateOf(if (tool == PlantUmlTool.Message) participants.getOrNull(1).orEmpty() else "")
    var participant by mutableStateOf(PlantUmlParticipantKind.Participant)
    var arrow by mutableStateOf(PlantUmlMessageArrow.Solid)
    var position by mutableStateOf(PlantUmlNotePosition.Over)
    var group by mutableStateOf(PlantUmlGroupKind.Alt)
    var lifecycle by mutableStateOf(PlantUmlLifecycleAction.Activate)
    var classKind by mutableStateOf(PlantUmlClassKind.Class)

    private val valid: Boolean
        get() = when (tool) {
            PlantUmlTool.Participant -> first.isNotBlank() && (second.isBlank() || Alias.matches(second.trim()))
            PlantUmlTool.Message -> first.isNotBlank() && second.isNotBlank()
            PlantUmlTool.Note, PlantUmlTool.Lifecycle, PlantUmlTool.Class -> first.isNotBlank()
            PlantUmlTool.Comment -> text.isNotBlank()
            PlantUmlTool.Group, PlantUmlTool.Divider -> true
        }

    fun snippet(selection: String): PlantUmlSnippet? = if (!valid) null else when (tool) {
        PlantUmlTool.Participant -> participantSnippet(participant, first, second)
        PlantUmlTool.Message -> messageSnippet(first, second, arrow, text)
        PlantUmlTool.Note -> noteSnippet(position, first, text)
        PlantUmlTool.Group -> groupSnippet(group, text, selection)
        PlantUmlTool.Lifecycle -> lifecycleSnippet(lifecycle, first)
        PlantUmlTool.Divider -> dividerSnippet(text)
        PlantUmlTool.Class -> classSnippet(classKind, first)
        PlantUmlTool.Comment -> commentSnippet(text)
    }
}

@Composable
private fun PlantUmlToolFields(fields: ToolFields, participants: List<String>) {
    when (fields.tool) {
        PlantUmlTool.Participant -> {
            ImageEditorSelect(
                "Тип", fields.participant, PlantUmlParticipantKind.entries,
                { it.label }, { fields.participant = it }, Editor.ToolFieldWidth,
            )
            PlantUmlField("Имя", fields.first, { fields.first = it })
            PlantUmlField("Псевдоним", fields.second, { fields.second = it })
        }
        PlantUmlTool.Message -> {
            PlantUmlReferenceField("От", fields.first, participants) { fields.first = it }
            ImageEditorSelect(
                "Стрелка", fields.arrow, PlantUmlMessageArrow.entries,
                { it.token }, { fields.arrow = it }, Editor.ToolNarrowFieldWidth,
            )
            PlantUmlReferenceField("Кому", fields.second, participants) { fields.second = it }
            PlantUmlField("Сообщение", fields.text, { fields.text = it }, Editor.ToolMessageFieldWidth)
        }
        PlantUmlTool.Note -> {
            ImageEditorSelect(
                "Положение", fields.position, PlantUmlNotePosition.entries,
                { it.label }, { fields.position = it }, Editor.ToolFieldWidth,
            )
            PlantUmlReferenceField("Участник", fields.first, participants) { fields.first = it }
            PlantUmlField("Заметка", fields.text, { fields.text = it }, Editor.ToolMessageFieldWidth)
        }
        PlantUmlTool.Group -> {
            ImageEditorSelect(
                "Блок", fields.group, PlantUmlGroupKind.entries,
                { it.label }, { fields.group = it }, Editor.ToolFieldWidth,
            )
            PlantUmlField("Подпись", fields.text, { fields.text = it })
        }
        PlantUmlTool.Lifecycle -> {
            ImageEditorSelect(
                "Действие", fields.lifecycle, PlantUmlLifecycleAction.entries,
                { it.label }, { fields.lifecycle = it }, Editor.ToolFieldWidth,
            )
            PlantUmlReferenceField("Участник", fields.first, participants) { fields.first = it }
        }
        PlantUmlTool.Divider -> PlantUmlField("Подпись", fields.text, { fields.text = it })
        PlantUmlTool.Class -> {
            ImageEditorSelect(
                "Тип", fields.classKind, PlantUmlClassKind.entries,
                { it.label }, { fields.classKind = it }, Editor.ToolFieldWidth,
            )
            PlantUmlField("Имя", fields.first, { fields.first = it })
        }
        PlantUmlTool.Comment -> PlantUmlField(
            "Комментарий", fields.text, { fields.text = it }, Editor.ToolMessageFieldWidth,
        )
    }
}

@Composable
private fun PlantUmlReferenceField(
    title: String,
    value: String,
    participants: List<String>,
    onChange: (String) -> Unit,
) {
    if (participants.isEmpty()) {
        PlantUmlField(title, value, onChange)
    } else {
        var manual by remember { mutableStateOf(value !in participants) }
        Column {
            ImageEditorSelect(
                title, if (manual) "" else value, participants + "", { it.ifEmpty { "Ввести имя" } },
                onSelect = {
                    manual = it.isEmpty()
                    onChange(it)
                },
                width = Editor.ToolFieldWidth,
            )
            if (manual) PlantUmlField(title, value, onChange)
        }
    }
}

@Composable
private fun PlantUmlField(title: String, value: String, onChange: (String) -> Unit, width: Dp = Editor.ToolFieldWidth) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val shape = workspaceShapes.rounded(ImageEditor.FormFieldRadius)
    Column(Modifier.width(width)) {
        AuroraText(title, color = workspaceInk.DesktopWorkMuted, small = true)
        AuroraEditor(
            value = value,
            onValueChange = { onChange(it.replace('\r', ' ').replace('\n', ' ')) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            singleLine = true,
            textStyle = HbTypography.Label.copy(color = workspaceInk.DesktopInk),
            cursorBrush = SolidColor(workspaceInk.DesktopInk),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = ImageEditor.ToolSize)
                        .background(workspaceInk.ViewerSurface, shape).border(Layout.Stroke, workspaceInk.Line, shape)
                        .padding(horizontal = Layout.Space),
                    contentAlignment = Alignment.CenterStart,
                ) { inner() }
            },
        )
    }
}

private val Alias = Regex("[\\p{L}_][\\p{L}\\p{N}_]*")
