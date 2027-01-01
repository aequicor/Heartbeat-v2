package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline.Edit
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.ViewerLayout as Viewer
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun PlantUmlCloseDialog(canExport: Boolean, dismiss: () -> Unit, discard: () -> Unit, export: () -> Unit) {
    PlantUmlDialog("Закрыть редактор?", dismiss, "Закрыть без сохранения", discard,
        secondary = if (canExport) ({ PlantUmlDialogButton("Сохранить копию…", onClick = export) }) else null) {
        AuroraText("В исходнике есть несохранённые правки.")
    }
}

@Composable
internal fun PlantUmlExportDialog(
    fileName: String, initial: PlantUmlExport, pending: Boolean, diagnostic: String?,
    dismiss: () -> Unit, save: (PlantUmlExport, String, String) -> Unit, sourceExtension: String,
) {
    val workspaceInk = Colors.current
    var format by remember(initial) { mutableStateOf(initial) }
    val stem = fileName.substringBeforeLast('.', fileName)
    fun suggestedName(format: PlantUmlExport): String = when (format) {
        PlantUmlExport.Source -> "$stem-copy$sourceExtension"
        PlantUmlExport.Image -> "$stem.png"
    }
    var name by remember(initial) { mutableStateOf(suggestedName(initial)) }
    var description by remember { mutableStateOf("") }
    PlantUmlDialog("Вложение в текущую сессию", dismiss, "Сохранить", { save(format, name, description) },
        pending = pending, confirmEnabled = name.isNotBlank()) {
        PlantUmlChoice("Формат", format, listOf(
            PlantUmlExport.Source to "Копия $sourceExtension", PlantUmlExport.Image to "Изображение .png",
        ), enabled = !pending) {
            if (name == suggestedName(format)) name = suggestedName(it)
            format = it
        }
        PlantUmlField("Имя файла", name, { name = it }, enabled = !pending)
        PlantUmlField("Описание", description, { description = it }, multiline = true, enabled = !pending)
        if (pending) AuroraText("Сохранение…", color = workspaceInk.DesktopWorkMuted)
        if (diagnostic != null) AuroraText(diagnostic, color = workspaceInk.Error)
    }
}

@Composable
internal fun PlantUmlEditDialog(
    form: PlantUmlEditForm, outline: DiagramEditorOutline, selected: DiagramEditorOutline.Item?,
    diagnostic: String?, dismiss: () -> Unit, apply: (Edit) -> Unit,
) {
    val workspaceInk = Colors.current
    val element = selected as? DiagramEditorOutline.Element
    val relation = selected as? DiagramEditorOutline.Relation
    val note = selected as? DiagramEditorOutline.Note
    var text by remember(form, selected) {
        mutableStateOf(when (form) {
            PlantUmlEditForm.Rename -> element?.label.orEmpty()
            PlantUmlEditForm.Relation -> relation?.label.orEmpty()
            PlantUmlEditForm.Note -> note?.label.orEmpty()
            else -> ""
        })
    }
    val aliases = outline.elements.map { it.alias to (it.label + " (" + it.alias + ")") }
    var from by remember(form, selected) {
        mutableStateOf(relation?.from ?: note?.anchor ?: element?.alias ?: aliases.firstOrNull()?.first.orEmpty())
    }
    var to by remember(form, selected) { mutableStateOf(relation?.to ?: aliases.firstOrNull { it.first != from }?.first.orEmpty()) }
    var color by remember(form, selected) { mutableStateOf((element?.color ?: relation?.color).orEmpty()) }
    var style by remember(form, selected) { mutableStateOf<Boolean?>(null) }
    var offset by remember(form, selected) { mutableStateOf(-1) }

    val title = when (form) {
        PlantUmlEditForm.Add -> "Добавить компонент"
        PlantUmlEditForm.Rename -> "Переименовать"
        PlantUmlEditForm.Order -> "Изменить порядок"
        PlantUmlEditForm.Color -> if (relation != null) "Цвет связи" else "Цвет компонента"
        PlantUmlEditForm.Remove -> "Удалить"
        PlantUmlEditForm.Relation -> if (relation == null) "Добавить связь" else "Изменить связь"
        PlantUmlEditForm.Note -> if (note == null) "Добавить метку" else "Изменить метку"
    }
    val operation = when (form) {
        PlantUmlEditForm.Add -> Edit.Add(text)
        PlantUmlEditForm.Rename -> element?.let { Edit.Rename(it, text) }
        PlantUmlEditForm.Order -> element?.let { Edit.Reorder(it, offset) }
        PlantUmlEditForm.Color -> when {
            element != null -> Edit.Color(element, color)
            relation != null -> Edit.ChangeRelation(relation, relation.from, relation.to, relation.label, null, color)
            else -> null
        }
        PlantUmlEditForm.Remove -> selected?.let(Edit::Remove)
        PlantUmlEditForm.Relation -> Edit.ChangeRelation(relation, from, to, text, style, color)
        PlantUmlEditForm.Note -> Edit.ChangeNote(note, from, text)
    }
    PlantUmlDialog(title, dismiss, if (form == PlantUmlEditForm.Remove) "Удалить" else "Применить",
        { operation?.let(apply) }, confirmEnabled = operation != null) {
        when (form) {
            PlantUmlEditForm.Add, PlantUmlEditForm.Rename -> PlantUmlField("Имя", text, { text = it })
            PlantUmlEditForm.Order -> PlantUmlChoice("Позиция", offset, listOf(-1 to "Выше", 1 to "Ниже")) { offset = it }
            PlantUmlEditForm.Color -> PlantUmlField("Код цвета", color, { color = it }, placeholder = "Как в исходнике")
            PlantUmlEditForm.Remove -> AuroraText("Удалить «" + selected?.label.orEmpty() + "»?")
            PlantUmlEditForm.Relation -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset)) {
                    Box(Modifier.weight(1f)) {
                        PlantUmlChoice("Откуда", from, aliases, enabled = relation == null) { from = it }
                    }
                    Box(Modifier.weight(1f)) {
                        PlantUmlChoice("Куда", to, aliases, enabled = relation == null) { to = it }
                    }
                }
                PlantUmlField("Подпись", text, { text = it })
                val originalStyle = if (!outline.supportsColor && relation != null) "Как в исходнике" else {
                    if (relation?.arrow?.contains("--") == true) "Пунктирная" else "Сплошная"
                }
                PlantUmlChoice("Стиль стрелки", style, listOf(
                    null to originalStyle, false to "Сплошная", true to "Пунктирная",
                ).distinctBy { it.second }) { style = it }
                if (outline.supportsColor) {
                    PlantUmlField("Цвет связи", color, { color = it }, placeholder = "Как в исходнике")
                }
            }
            PlantUmlEditForm.Note -> {
                PlantUmlChoice("Компонент", from, aliases) { from = it }
                PlantUmlField("Текст метки", text, { text = it })
            }
        }
        if (diagnostic != null) AuroraText(diagnostic, color = workspaceInk.Error)
    }
}

@Composable
private fun PlantUmlDialog(
    title: String, dismiss: () -> Unit, confirmLabel: String, confirm: () -> Unit,
    confirmEnabled: Boolean = true, pending: Boolean = false,
    secondary: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val screenViewerRoles = Viewer.current
    Dialog(onDismissRequest = { if (!pending) dismiss() },
        properties = DialogProperties(dismissOnBackPress = !pending, dismissOnClickOutside = !pending, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(screenViewerRoles.Scrim.copy(alpha = .22f))
            .padding(Viewer.DialogMargin), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = Viewer.DialogWidth).fillMaxWidth()
                .clip(workspaceShapes.rounded(Layout.SmallRadius)).background(workspaceInk.ViewerSurface)) {
                Column(Modifier.weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(Viewer.DialogInset),
                    verticalArrangement = Arrangement.spacedBy(Viewer.SectionInset)) {
                    AuroraHeaderText(title, Modifier.semantics { heading() },
                        style = HbTypography.Label.copy(fontSize = Viewer.DialogTitle,
                            fontWeight = FontWeight.SemiBold))
                    content()
                }
                PlantUmlHorizontalLine()
                Row(Modifier.fillMaxWidth().padding(horizontal = Viewer.DialogInset, vertical = Viewer.DialogMargin),
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.End)) {
                    PlantUmlDialogButton("Отмена", enabled = !pending, onClick = dismiss)
                    secondary?.invoke()
                    PlantUmlDialogButton(confirmLabel, primary = true, enabled = !pending && confirmEnabled, onClick = confirm)
                }
            }
        }
    }
}

@Composable
private fun PlantUmlDialogButton(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val fill = if (primary) workspaceInk.DesktopPrimaryAction else workspaceInk.ViewerSurface
    AuroraHeaderButton(label, onClick,
        Modifier.border(Layout.Stroke, workspaceInk.ViewerDivider, workspaceShapes.rounded(Viewer.FieldRadius)),
        height = Viewer.ActionHeight, radius = Viewer.FieldRadius, fill = fill,
            hoverFill = if (primary) fill.copy(alpha = .86f) else workspaceInk.ViewerToolbar,
        verticalInset = Dp.Hairline, enabled = enabled,
            contentPadding = PaddingValues(horizontal = Layout.ContentInset)) {
        AuroraHeaderText(label, color = when {
            !enabled -> workspaceInk.DesktopWorkMuted
            primary -> workspaceInk.DesktopOnPrimaryAction
            else -> workspaceInk.DesktopInk
        }, style = HbTypography.Label.copy(fontSize = Viewer.ActionSize))
    }
}

@Composable
private fun PlantUmlField(
    label: String, value: String, update: (String) -> Unit,
    placeholder: String = "", multiline: Boolean = false, enabled: Boolean = true,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
        AuroraHeaderText(label, style = HbTypography.Label.copy(fontWeight = FontWeight.Medium))
        AuroraEditor(value, update, Modifier.fillMaxWidth().semantics { contentDescription = label },
            enabled = enabled, singleLine = !multiline, textStyle = HbTypography.Label.copy(color =
                workspaceInk.DesktopInk),
            cursorBrush = SolidColor(workspaceInk.DesktopInk), decorationBox = { inner ->
                Box(Modifier.fillMaxWidth()
                    .heightIn(min = if (multiline) Viewer.MultilineHeight else Viewer.FieldHeight)
                    .border(Layout.Stroke, workspaceInk.ViewerDivider, workspaceShapes.rounded(Viewer.FieldRadius))
                        .padding(Layout.ContentInset),
                    contentAlignment = Alignment.TopStart) {
                    if (value.isEmpty()) AuroraText(placeholder, color = workspaceInk.DesktopWorkMuted)
                    inner()
                }
            })
    }
}

@Composable
private fun <T> PlantUmlChoice(
    label: String, value: T, options: List<Pair<T, String>>, enabled: Boolean = true, change: (T) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
        AuroraHeaderText(label, style = HbTypography.Label.copy(fontWeight = FontWeight.Medium))
        HbMenu(expanded && enabled, { expanded = false }, actions = options.map { (option, description) ->
            HbMenuAction(description, { expanded = false; change(option) }, selected = option == value)
        }, modifier = Modifier.fillMaxWidth()) { modifier ->
            AuroraHeaderButton(label, { expanded = !expanded },
                modifier.fillMaxWidth()
                    .border(Layout.Stroke, workspaceInk.ViewerDivider, workspaceShapes.rounded(Viewer.FieldRadius)),
                height = Viewer.FieldHeight, radius = Viewer.FieldRadius,
                    enabled = enabled, verticalInset = Dp.Hairline,
                contentPadding = PaddingValues(horizontal = Layout.ContentInset)) {
                AuroraHeaderText(options.firstOrNull { it.first == value }?.second.orEmpty(), Modifier.weight(1f))
                if (enabled) {
                    Spacer(Modifier.padding(end = Layout.SmallGap))
                    HbIcon(HbIconGlyph.ChevronDown, tint = workspaceInk.DesktopWorkMuted, size = Layout.Glyph)
                }
            }
        }
    }
}
