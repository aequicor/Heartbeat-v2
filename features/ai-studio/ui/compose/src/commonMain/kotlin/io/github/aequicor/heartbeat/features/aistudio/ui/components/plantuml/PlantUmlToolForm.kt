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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraImageEditor as ImageEditor
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraPlantUmlEditor as Editor
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraText
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorPrimary
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorSelect

@Composable
internal fun PlantUmlToolForm(
    tool: PlantUmlTool,
    participants: List<String>,
    selection: String,
    onInsert: (PlantUmlSnippet) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var first by remember {
        val target = when (tool) {
            PlantUmlTool.Message, PlantUmlTool.Note, PlantUmlTool.Lifecycle -> participants.firstOrNull().orEmpty()
            else -> ""
        }
        mutableStateOf(target)
    }
    var second by remember {
        mutableStateOf(if (tool == PlantUmlTool.Message) participants.getOrNull(1).orEmpty() else "")
    }
    var participant by remember { mutableStateOf(PlantUmlParticipantKind.Participant) }
    var arrow by remember { mutableStateOf(PlantUmlMessageArrow.Solid) }
    var position by remember { mutableStateOf(PlantUmlNotePosition.Over) }
    var group by remember { mutableStateOf(PlantUmlGroupKind.Alt) }
    var lifecycle by remember { mutableStateOf(PlantUmlLifecycleAction.Activate) }
    var classKind by remember { mutableStateOf(PlantUmlClassKind.Class) }
    val snippet = when (tool) {
        PlantUmlTool.Participant -> if (first.isNotBlank() && (second.isBlank() || Alias.matches(second.trim()))) {
            participantSnippet(participant, first, second)
        } else null
        PlantUmlTool.Message -> if (first.isNotBlank() && second.isNotBlank()) messageSnippet(first, second, arrow, text) else null
        PlantUmlTool.Note -> if (first.isNotBlank()) noteSnippet(position, first, text) else null
        PlantUmlTool.Group -> groupSnippet(group, text, selection)
        PlantUmlTool.Lifecycle -> if (first.isNotBlank()) lifecycleSnippet(lifecycle, first) else null
        PlantUmlTool.Divider -> dividerSnippet(text)
        PlantUmlTool.Class -> if (first.isNotBlank()) classSnippet(classKind, first) else null
        PlantUmlTool.Comment -> if (text.isNotBlank()) commentSnippet(text) else null
    }
    FlowRow(
        Modifier.fillMaxWidth().background(Colors.WorkHover)
            .heightIn(min = Editor.ToolSettingsHeight).padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
        horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
        itemVerticalAlignment = Alignment.Bottom,
    ) {
        when (tool) {
            PlantUmlTool.Participant -> {
                ImageEditorSelect("Тип", participant, PlantUmlParticipantKind.entries, { it.label }, { participant = it }, Editor.ToolFieldWidth)
                PlantUmlField("Имя", first, { first = it })
                PlantUmlField("Псевдоним", second, { second = it })
            }
            PlantUmlTool.Message -> {
                PlantUmlReferenceField("От", first, participants) { first = it }
                ImageEditorSelect("Стрелка", arrow, PlantUmlMessageArrow.entries, { it.token }, { arrow = it }, Editor.ToolNarrowFieldWidth)
                PlantUmlReferenceField("Кому", second, participants) { second = it }
                PlantUmlField("Сообщение", text, { text = it }, Editor.ToolMessageFieldWidth)
            }
            PlantUmlTool.Note -> {
                ImageEditorSelect("Положение", position, PlantUmlNotePosition.entries, { it.label }, { position = it }, Editor.ToolFieldWidth)
                PlantUmlReferenceField("Участник", first, participants) { first = it }
                PlantUmlField("Заметка", text, { text = it }, Editor.ToolMessageFieldWidth)
            }
            PlantUmlTool.Group -> {
                ImageEditorSelect("Блок", group, PlantUmlGroupKind.entries, { it.label }, { group = it }, Editor.ToolFieldWidth)
                PlantUmlField("Подпись", text, { text = it })
            }
            PlantUmlTool.Lifecycle -> {
                ImageEditorSelect("Действие", lifecycle, PlantUmlLifecycleAction.entries, { it.label }, { lifecycle = it }, Editor.ToolFieldWidth)
                PlantUmlReferenceField("Участник", first, participants) { first = it }
            }
            PlantUmlTool.Divider -> PlantUmlField("Подпись", text, { text = it })
            PlantUmlTool.Class -> {
                ImageEditorSelect("Тип", classKind, PlantUmlClassKind.entries, { it.label }, { classKind = it }, Editor.ToolFieldWidth)
                PlantUmlField("Имя", first, { first = it })
            }
            PlantUmlTool.Comment -> PlantUmlField("Комментарий", text, { text = it }, Editor.ToolMessageFieldWidth)
        }
        ImageEditorPrimary(
            label = "Вставить",
            onClick = { snippet?.let(onInsert) },
            enabled = snippet != null,
            modifier = Modifier.width(Editor.ToolActionWidth),
        )
    }
}

@Composable
private fun PlantUmlReferenceField(title: String, value: String, participants: List<String>, onChange: (String) -> Unit) {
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
    val shape = RoundedCornerShape(ImageEditor.FormFieldRadius)
    Column(Modifier.width(width)) {
        AuroraText(title, color = Colors.DesktopWorkMuted, small = true)
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.replace('\r', ' ').replace('\n', ' ')) },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            singleLine = true,
            textStyle = HbTypography.Label.copy(color = Colors.DesktopInk),
            cursorBrush = SolidColor(Colors.DesktopInk),
            decorationBox = { inner ->
                Box(
                    Modifier.fillMaxWidth().heightIn(min = ImageEditor.ToolSize)
                        .background(Colors.ViewerSurface, shape).border(Layout.Stroke, Colors.Line, shape)
                        .padding(horizontal = Layout.Space),
                    contentAlignment = Alignment.CenterStart,
                ) { inner() }
            },
        )
    }
}

private val Alias = Regex("[\\p{L}_][\\p{L}\\p{N}_]*")
