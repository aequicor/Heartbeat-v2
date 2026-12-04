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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline.Edit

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
        if (pending) AuroraText("Сохранение…", color = Colors.DesktopWorkMuted)
        if (diagnostic != null) AuroraText(diagnostic, color = Colors.Error)
    }
}

@Composable
internal fun PlantUmlEditDialog(
    form: PlantUmlEditForm, outline: DiagramEditorOutline, selected: DiagramEditorOutline.Item?,
    diagnostic: String?, dismiss: () -> Unit, apply: (Edit) -> Unit,
) {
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
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
        if (diagnostic != null) AuroraText(diagnostic, color = Colors.Error)
    }
}

@Composable
private fun PlantUmlDialog(
    title: String, dismiss: () -> Unit, confirmLabel: String, confirm: () -> Unit,
    confirmEnabled: Boolean = true, pending: Boolean = false,
    secondary: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = { if (!pending) dismiss() },
        properties = DialogProperties(dismissOnBackPress = !pending, dismissOnClickOutside = !pending, usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .22f)).padding(16.dp), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 430.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Colors.ViewerSurface)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    AuroraHeaderText(title, Modifier.semantics { heading() },
                        style = HbTypography.Label.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold))
                    content()
                }
                PlantUmlHorizontalLine()
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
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
    val fill = if (primary) Colors.DesktopPrimaryAction else Colors.ViewerSurface
    AuroraHeaderButton(label, onClick, Modifier.border(1.dp, Colors.ViewerDivider, RoundedCornerShape(5.dp)),
        height = 36.dp, radius = 5.dp, fill = fill, hoverFill = if (primary) fill.copy(alpha = .86f) else Colors.ViewerToolbar,
        verticalInset = 0.dp, enabled = enabled, contentPadding = PaddingValues(horizontal = 12.dp)) {
        AuroraHeaderText(label, color = when {
            !enabled -> Colors.DesktopWorkMuted
            primary -> Color.White
            else -> Colors.DesktopInk
        }, style = HbTypography.Label.copy(fontSize = 13.sp))
    }
}

@Composable
private fun PlantUmlField(
    label: String, value: String, update: (String) -> Unit,
    placeholder: String = "", multiline: Boolean = false, enabled: Boolean = true,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AuroraHeaderText(label, style = HbTypography.Label.copy(fontWeight = FontWeight.Medium))
        BasicTextField(value, update, Modifier.fillMaxWidth().semantics { contentDescription = label },
            enabled = enabled, singleLine = !multiline, textStyle = HbTypography.Label.copy(color = Colors.DesktopInk),
            cursorBrush = SolidColor(Colors.DesktopInk), decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = if (multiline) 60.dp else 40.dp)
                    .border(1.dp, Colors.ViewerDivider, RoundedCornerShape(5.dp)).padding(12.dp),
                    contentAlignment = Alignment.TopStart) {
                    if (value.isEmpty()) AuroraText(placeholder, color = Colors.DesktopWorkMuted)
                    inner()
                }
            })
    }
}

@Composable
private fun <T> PlantUmlChoice(
    label: String, value: T, options: List<Pair<T, String>>, enabled: Boolean = true, change: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AuroraHeaderText(label, style = HbTypography.Label.copy(fontWeight = FontWeight.Medium))
        HbMenu(expanded && enabled, { expanded = false }, actions = options.map { (option, description) ->
            HbMenuAction(description, { expanded = false; change(option) }, selected = option == value)
        }, modifier = Modifier.fillMaxWidth()) { modifier ->
            AuroraHeaderButton(label, { expanded = !expanded },
                modifier.fillMaxWidth().border(1.dp, Colors.ViewerDivider, RoundedCornerShape(5.dp)),
                height = 40.dp, radius = 5.dp, enabled = enabled, verticalInset = 0.dp,
                contentPadding = PaddingValues(horizontal = 12.dp)) {
                AuroraHeaderText(options.firstOrNull { it.first == value }?.second.orEmpty(), Modifier.weight(1f))
                if (enabled) {
                    Spacer(Modifier.padding(end = 4.dp))
                    HbIcon(HbIconGlyph.ChevronDown, tint = Colors.DesktopWorkMuted, size = 16.dp)
                }
            }
        }
    }
}
