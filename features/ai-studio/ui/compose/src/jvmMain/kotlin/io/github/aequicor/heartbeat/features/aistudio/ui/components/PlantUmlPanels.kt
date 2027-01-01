package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline
import java.awt.Cursor
import org.jetbrains.compose.resources.painterResource
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.DiagramLayout as Diagram
import ru.aequicor.uikit.workspace.ViewerLayout as Viewer
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private val SelectionFill: Color @Composable @ReadOnlyComposable get() = Diagram.current.Selection
private val OutlineEntryHeight = Diagram.OutlineHeight
private val SourceLineHeight = Diagram.SourceLineHeight
private val MermaidSyntaxPattern = Regex(
    """(?m)(^\h*(?:%%[^\r\n]*|flowchart\b|graph\b|sequenceDiagram\b|participant\b|actor\b|note\b|subgraph\b|end\b)|-->>|->>|-->|-\.->|==>)|("[^"\r\n]*"|\|[^|\r\n]*\|)|(#[A-Za-z0-9]+)""",
)
private val AliasTypo = Regex("""(^\s*\w+\s+"(?:\\.|[^"])*"\s+)(aass)(\s+\w+)""")
private val SyntaxErrorFill: Color
    @Composable @ReadOnlyComposable get() = Diagram.current.SyntaxError.copy(alpha = .15f)
private const val DiagnosticBlankLines = "\n\n\n\n"
private val SyntaxPattern = Regex("""(?m)(^\h*(?:@\w+|!\w+|title\b|participant\b|actor\b|class\b|state\b|note\b|end note\b|skinparam\b))|("(?:\\.|[^"])*"|(?<=:)\h*[^\r\n]+)|(#[A-Za-z0-9]+)""")

@Composable
internal fun PlantUmlGlyph(icon: PlantUmlIcon, tint: Color? = null) {
    Image(
        painterResource(icon.resource), contentDescription = null,
        modifier = Modifier.size(icon.width.dp, icon.height.dp),
        colorFilter = tint?.let(ColorFilter::tint),
    )
}

@Composable
internal fun PlantUmlTool(
    label: String,
    modifier: Modifier = Modifier,
    glyph: HbIconGlyph? = null,
    asset: PlantUmlIcon? = null,
    enabled: Boolean = true,
    showText: Boolean = glyph == null && asset == null,
    fill: Color = Color.Transparent,
    ink: Color = Colors.current.DesktopInk,
    onClick: () -> Unit,
) {
    val workspaceInk = Colors.current
    val tint = if (enabled) ink else workspaceInk.DesktopWorkMuted.copy(alpha = .55f)
    HbTooltip(label, modifier) {
        AuroraHeaderButton(label, onClick, verticalInset = Dp.Hairline, enabled = enabled,
            fill = fill,
                contentPadding = PaddingValues(horizontal = if (showText) Layout.Space else Layout.ControlGap)) {
            if (asset != null) PlantUmlGlyph(asset, if (enabled) null else tint)
            if (glyph != null) HbIcon(glyph, tint = tint, size = Layout.Glyph)
            if (showText) {
                if (asset != null || glyph != null) Spacer(Modifier.width(Diagram.IconGap))
                AuroraHeaderText(label, color = tint, style = HbTypography.Label.copy(fontSize = Viewer.ActionSize))
            }
        }
    }
}

@Composable
internal fun PlantUmlPanelButton(
    label: String, left: Boolean, active: Boolean = false, onClick: () -> Unit,
) = PlantUmlTool(label, asset = if (left) PlantUmlIcon.LeftPanel else PlantUmlIcon.RightPanel,
    fill = if (active) Colors.current.ViewerToolbar else Color.Transparent, onClick = onClick)

@Composable
internal fun PlantUmlToolbar(
    name: String, dirty: Boolean, narrow: Boolean, outline: DiagramEditorOutline?, selected: DiagramEditorOutline.Item?,
    diagramOnly: Boolean, showTree: (() -> Unit)?, showSource: (() -> Unit)?, sourceMode: Boolean, toggleDiagramMode: () -> Unit,
    onOpenForm: (PlantUmlEditForm) -> Unit, reveal: AttachmentRevealAction?, onClose: () -> Unit,
) {
    val workspaceInk = Colors.current
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(closeFocus) { closeFocus.requestFocus() }
    val add = outline != null
    val element = selected as? DiagramEditorOutline.Element
    val relation = selected as? DiagramEditorOutline.Relation
    val note = selected as? DiagramEditorOutline.Note
    val links = outline != null && (relation != null || outline.elements.size > 1)
    val notes = outline?.supportsNotes == true && (element != null || note != null)
    val color = outline?.supportsColor == true && (element != null || relation != null)
    var more by remember { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth().height(Diagram.ToolbarHeight).padding(horizontal = Diagram.ToolbarInset),
            verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            PlantUmlGlyph(PlantUmlIcon.FileCode)
            Column(Modifier.padding(start = Diagram.NameInset, end = Layout.Space)
                .width(if (narrow) Diagram.NarrowNameWidth else Diagram.NameWidth)) {
                AuroraHeaderText(name,
                    style = HbTypography.Label.copy(fontSize = Diagram.TitleSize, fontWeight = FontWeight.SemiBold))
                if (dirty) AuroraText("Есть правки", color = workspaceInk.DesktopWorkMuted, small = true, lines = 1)
            }
            if (sourceMode) {
                AuroraText("Правка через исходник", color = workspaceInk.DesktopWorkMuted, small = true, lines = 1)
            } else {
            Spacer(Modifier.width(Layout.Stroke).height(Diagram.DividerHeight).background(workspaceInk.HeaderOutline))
            PlantUmlTool("Добавить", glyph = HbIconGlyph.Plus, enabled = add, showText = true,
                fill = workspaceInk.ViewerToolbar, ink = workspaceInk.DesktopPrimaryAction) {
                    onOpenForm(PlantUmlEditForm.Add) }
            if (!narrow) {
                PlantUmlTool("Переименовать", asset = PlantUmlIcon.Rename, enabled = element != null, showText = true) {
                    onOpenForm(PlantUmlEditForm.Rename)
                }
                PlantUmlTool("Порядок", asset = PlantUmlIcon.Order, enabled = element != null && outline?.supportsReorder == true,
                    showText = true) { onOpenForm(PlantUmlEditForm.Order) }
                PlantUmlTool("Цвет", asset = PlantUmlIcon.Color, enabled = color,
                    showText = true) { onOpenForm(PlantUmlEditForm.Color) }
                PlantUmlTool("Удалить", asset = PlantUmlIcon.Delete, enabled = selected != null, showText = true) {
                    onOpenForm(PlantUmlEditForm.Remove)
                }
                Spacer(Modifier.width(Layout.Stroke).height(Diagram.DividerHeight)
                    .background(workspaceInk.HeaderOutline))
            }
            PlantUmlTool("Связь", asset = PlantUmlIcon.Link, enabled = links, showText = true) { onOpenForm(PlantUmlEditForm.Relation) }
            PlantUmlTool("Метка", asset = PlantUmlIcon.Bookmark, enabled = notes, showText = true) { onOpenForm(PlantUmlEditForm.Note) }
            }
            Spacer(Modifier.weight(1f))
            if (showTree != null) PlantUmlPanelButton("Показать структуру", left = true, onClick = showTree)
            if (showSource != null) PlantUmlPanelButton("Показать исходник", left = false, onClick = showSource)
            HbMenu(more, { more = false },
                actions = listOf(
                    HbMenuAction(
                        if (diagramOnly) "Вернуться в редактор" else "Развернуть схему на весь экран",
                        toggleDiagramMode,
                        leadingIcon = { PlantUmlGlyph(PlantUmlIcon.Maximize, it) },
                    ),
                    HbMenuAction("Переименовать", { onOpenForm(PlantUmlEditForm.Rename) }, enabled = element != null),
                    HbMenuAction("Порядок", { onOpenForm(PlantUmlEditForm.Order) }, enabled = element != null && outline?.supportsReorder == true),
                    HbMenuAction("Цвет", { onOpenForm(PlantUmlEditForm.Color) }, enabled = color),
                    HbMenuAction("Удалить", { onOpenForm(PlantUmlEditForm.Remove) }, enabled = selected != null),
                ).take(if (sourceMode) 1 else 5) + listOfNotNull(reveal?.menuItem),
                alignEnd = true, presentation = HbMenuPresentation.AuroraFileActions) { modifier ->
                PlantUmlTool("Дополнительные действия", modifier, glyph = HbIconGlyph.More) { more = !more }
            }
            PlantUmlTool("Закрыть просмотр", Modifier.focusRequester(closeFocus), glyph = HbIconGlyph.Close, onClick = onClose)
        }
        PlantUmlHorizontalLine()
    }
}

@Composable
internal fun PlantUmlStructure(
    outline: DiagramEditorOutline?, selectedLine: Int?, onSelect: (DiagramEditorOutline.Item) -> Unit,
    onHide: () -> Unit, modifier: Modifier, selectedItem: DiagramEditorOutline.Item? = null,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    var elementsOpen by rememberSaveable { mutableStateOf(true) }
    var relationsOpen by rememberSaveable { mutableStateOf(true) }
    var collapsed by rememberSaveable { mutableStateOf(emptyList<Int>()) }
    Column(modifier) {
        PlantUmlPaneHeader("Структура") {
            Spacer(Modifier.weight(1f))
            PlantUmlPanelButton("Скрыть структуру", left = true, active = true, onClick = onHide)
        }
        fun isSelected(item: DiagramEditorOutline.Item) = selectedItem?.let { it == item } ?: (item.line == selectedLine)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Layout.Space)) {
            val elements = outline?.elements.orEmpty()
            val relations = outline?.relations.orEmpty()
            val notes = outline?.notes.orEmpty()
            PlantUmlBranch("Компоненты", elements.size, elementsOpen) { elementsOpen = !elementsOpen }
            if (elementsOpen) {
                for (element in elements) {
                    val parents = generateSequence(element.parent) { parent -> elements.firstOrNull { it.line == parent }?.parent }.toList()
                    if (parents.any { it in collapsed }) continue
                    val children = notes.filter { it.anchor == element.alias }
                    val expandable = children.isNotEmpty() || elements.any { it.parent == element.line }
                    PlantUmlEntry(element.label, element.alias, isSelected(element), 20 + parents.size * 16,
                        PlantUmlIcon.Layers, { onSelect(element) },
                        onExpand = if (expandable) {
                            { collapsed = if (element.line in collapsed) collapsed - element.line else collapsed + element.line }
                        } else null, expanded = element.line !in collapsed)
                    if (element.line !in collapsed) {
                        for (note in children) {
                            PlantUmlEntry(note.label, "", isSelected(note), 42 + parents.size * 16, PlantUmlIcon.Bookmark,
                                { onSelect(note) })
                        }
                    }
                }
            }
            PlantUmlBranch("Связи", relations.size, relationsOpen) { relationsOpen = !relationsOpen }
            if (relationsOpen) {
                for (relation in relations) {
                    val direction = relation.from + " " + (if ("<" in relation.arrow && ">" !in relation.arrow) "←" else "→") + " " + relation.to
                    PlantUmlEntry(relation.label.ifBlank { direction }, direction.takeIf { relation.label.isNotBlank() }.orEmpty(), isSelected(relation), 22,
                        PlantUmlIcon.Link, { onSelect(relation) })
                }
            }
            val selected = (elements + relations + notes).firstOrNull(::isSelected)
            val color = when (selected) {
                is DiagramEditorOutline.Element -> selected.color
                is DiagramEditorOutline.Relation -> selected.color
                else -> null
            }
            if (color != null) {
                Spacer(Modifier.height(Diagram.DetailGap))
                Column(Modifier.fillMaxWidth().background(workspaceInk.ViewerToolbar,
                    workspaceShapes.rounded(Diagram.DetailRadius)).padding(Layout.ContentInset)) {
                    PlantUmlProperty("Цвет", color)
                }
            }
        }
    }
}

@Composable
private fun PlantUmlProperty(label: String, value: String) {
    val workspaceInk = Colors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        AuroraText(label, color = workspaceInk.DesktopWorkMuted, small = true, lines = 1)
        AuroraText(value, Modifier.padding(start = Diagram.NameInset), small = true, lines = 1)
    }
}

@Composable
private fun PlantUmlBranch(label: String, count: Int, expanded: Boolean, toggle: () -> Unit) {
    val workspaceInk = Colors.current
    Row(Modifier.fillMaxWidth().height(OutlineEntryHeight).clickable(role = Role.Button, onClick = toggle)
        .padding(horizontal = Layout.SmallGap), verticalAlignment = Alignment.CenterVertically) {
        HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else -90f),
            tint = workspaceInk.DesktopWorkMuted, size = Layout.SmallGlyph)
        AuroraHeaderText(label, Modifier.weight(1f).padding(start = Diagram.NameInset),
            style = HbTypography.Label.copy(fontWeight = FontWeight.SemiBold))
        AuroraText(count.toString(), color = workspaceInk.DesktopWorkMuted, small = true)
    }
}

@Composable
private fun PlantUmlEntry(
    label: String, detail: String, selected: Boolean, indent: Int, icon: PlantUmlIcon?,
    onClick: () -> Unit, onExpand: (() -> Unit)? = null, expanded: Boolean = true,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    Row(Modifier.fillMaxWidth().height(OutlineEntryHeight).clip(workspaceShapes.rounded(Diagram.NodeRadius))
        .background(if (selected) SelectionFill else Color.Transparent)
        .semantics { this.selected = selected }.clickable(role = Role.Button, onClick = onClick)
        .padding(start = indent.dp, end = Layout.ControlGap), verticalAlignment = Alignment.CenterVertically) {
        if (onExpand != null) {
            Box(Modifier.size(Diagram.ExpandTarget).clickable(role = Role.Button, onClick = onExpand)
                .semantics { contentDescription = if (expanded) "Свернуть ветку" else "Развернуть ветку" },
                contentAlignment = Alignment.Center) {
                HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else -90f),
                    tint = workspaceInk.DesktopWorkMuted, size = Layout.SmallGlyph)
            }
        } else Spacer(Modifier.size(Diagram.ExpandTarget))
        if (icon != null) PlantUmlGlyph(icon, workspaceInk.DesktopWorkMuted)
        AuroraText(label, Modifier.weight(1f).padding(horizontal = Layout.ControlGap), lines = 1)
        if (detail.isNotEmpty()) KitText(detail,
            style = HbTypography.Code.copy(color = workspaceInk.DesktopWorkMuted, fontSize = Diagram.DetailSize))
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun PlantUmlSource(
    input: TextFieldValue, selectedLine: Int?, diagnostic: String?, diagnosticLine: Int?,
    onEdit: (TextFieldValue) -> Unit, onHide: () -> Unit, modifier: Modifier, revealLine: Int? = null, revealRequest: Int = 0, mermaid: Boolean = false,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current
    var wrap by rememberSaveable { mutableStateOf(false) }
    val codeStyle = HbTypography.Code.copy(color = workspaceInk.DesktopInk,
        fontSize = Diagram.CodeSize, lineHeight = Diagram.CodeLine)
    val text = input.text
    val cursor = input.selection.start
    val lineStarts = remember(text) {
        buildList {
            add(0)
            text.forEachIndexed { index, character -> if (character == '\n') add(index + 1) }
        }
    }
    val line = lineStarts.indexOfLast { it <= cursor }
    val column = cursor - lineStarts[line] + 1
    val errorLine = diagnosticLine?.takeIf { diagnostic != null && it in lineStarts.indices }
    val errorLineEnd = errorLine?.let { lineStarts.getOrNull(it + 1)?.minus(1) ?: text.length }
    val spelling = if (!mermaid && errorLine != null && errorLineEnd != null) {
        AliasTypo.find(text.substring(lineStarts[errorLine], errorLineEnd))?.groups?.get(2)?.range?.let {
            (it.first + lineStarts[errorLine])..(it.last + lineStarts[errorLine])
        }
    } else null
    val selected = selectedLine ?: line
    val diagramInk = Diagram.current
    val transformation = remember(selected, errorLine, errorLineEnd, mermaid, workspaceInk, diagramInk) {
        VisualTransformation { raw ->
            styleDiagramSource(raw, selected, errorLine, errorLineEnd, mermaid, workspaceInk, diagramInk)
        }
    }
    var layout by remember(text, wrap, diagnosticLine) { mutableStateOf<TextLayoutResult?>(null) }
    fun offsetOf(sourceOffset: Int): Int = if (errorLineEnd != null && sourceOffset > errorLineEnd) {
        sourceOffset + DiagnosticBlankLines.length
    } else sourceOffset
    fun lineTop(offset: Int): Dp? = layout?.let {
        with(density) { it.getLineTop(it.getLineForOffset(offsetOf(offset))).toDp() }
    }

    val sourceScroll = rememberScrollState()
    val revealPosition = revealLine?.let { lineStarts.getOrNull(it) }?.let(::lineTop)
    LaunchedEffect(revealLine, revealPosition, sourceScroll.maxValue, revealRequest) {
        if (revealPosition != null) sourceScroll.scrollTo(with(density) {
            (revealPosition - SourceLineHeight * 5).roundToPx().coerceAtLeast(0)
        })
    }

    Column(modifier.background(workspaceInk.Pearl)) {
        PlantUmlPaneHeader("Исходник") {
            Spacer(Modifier.weight(1f))
            PlantUmlTool("Перенос строк", asset = PlantUmlIcon.Wrap,
                fill = if (wrap) SelectionFill else workspaceInk.ViewerToolbar) { wrap = !wrap }
            PlantUmlTool("Копировать исходник", asset = PlantUmlIcon.Copy, fill = workspaceInk.ViewerToolbar) {
                clipboard.setText(AnnotatedString(text))
            }
            PlantUmlPanelButton("Скрыть исходник", left = false, active = true, onClick = onHide)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Spacer(Modifier.fillMaxHeight().width(Diagram.GutterWidth).background(workspaceInk.ViewerToolbar))
            Row(Modifier.fillMaxSize().verticalScroll(sourceScroll).padding(top = Layout.Space)) {
                Column(Modifier.width(Diagram.GutterWidth)) {
                    lineStarts.forEachIndexed { index, offset ->
                        val start = lineTop(offset)
                        val following = lineStarts.getOrNull(index + 1)?.let(::lineTop)
                        val height = if (start != null && following != null) (following - start).coerceAtLeast(SourceLineHeight)
                            else SourceLineHeight
                        Box(Modifier.height(height).fillMaxWidth().background(when (index) {
                            errorLine -> SyntaxErrorFill
                            selected -> SelectionFill
                            else -> Color.Transparent
                        }), contentAlignment = Alignment.TopCenter) {
                            KitText((index + 1).toString(),
                                style = codeStyle.copy(color = workspaceInk.DesktopWorkMuted,
                                    fontSize = Diagram.NumberSize))
                        }
                    }
                }
                BoxWithConstraints(Modifier.weight(1f)) {
                    val sourceWidth = maxWidth
                    val horizontal = rememberScrollState()
                    val scroller = if (wrap) Modifier else Modifier.horizontalScroll(horizontal)
                    Column(Modifier.fillMaxWidth().then(scroller)) {
                        AuroraEditor(input, onEdit,
                            Modifier.widthIn(min = sourceWidth).padding(horizontal = Layout.Space)
                            .semantics { contentDescription = if (mermaid) "Исходник Mermaid" else "Исходник PlantUML" }.heightIn(min = SourceLineHeight),
                            onTextLayout = { layout = it }, textStyle = codeStyle, cursorBrush = SolidColor(workspaceInk.DesktopInk),
                            visualTransformation = transformation,
                        )
                        if (diagnostic != null && errorLine == null) PlantUmlMessage(diagnostic, true)
                    }
                    if (errorLine != null && errorLineEnd != null && diagnostic != null) {
                        val top = layout?.let {
                            with(density) { it.getLineBottom(it.getLineForOffset(errorLineEnd)).toDp() }
                        }
                        if (top != null) {
                            Column(Modifier.offset(y = top + Layout.SmallGap)
                                .fillMaxWidth().padding(horizontal = Layout.Space)
                                .background(SyntaxErrorFill, workspaceShapes.rounded(Diagram.ErrorRadius))
                                .border(Layout.Stroke, workspaceInk.Error, workspaceShapes.rounded(Diagram.ErrorRadius))
                                    .padding(Layout.Space)) {
                                AuroraText("Строка " + (errorLine + 1) + " · " +
                                    if (spelling == null) diagnostic else "ожидается as", color = workspaceInk.Error)
                                if (spelling != null) {
                                    PlantUmlTool("Исправить на as", fill = workspaceInk.Pearl) {
                                        val updated = text.replaceRange(spelling, "as")
                                        onEdit(input.copy(text = updated, selection = TextRange(spelling.first + 2)))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        PlantUmlHorizontalLine()
        Row(Modifier.fillMaxWidth().height(Diagram.StatusHeight).padding(horizontal = Diagram.ToolbarInset),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            KitText("Стр. " + (line + 1) + ", ст. " + column,
                style = codeStyle.copy(color = workspaceInk.DesktopWorkMuted, fontSize = Diagram.StatusSize))
            KitText("UTF-8", style = codeStyle.copy(color = workspaceInk.DesktopWorkMuted,
                fontSize = Diagram.StatusSize))
        }
    }
}

private fun styleDiagramSource(
    raw: AnnotatedString, selected: Int, errorLine: Int?, lineEnd: Int?, mermaid: Boolean,
    colors: ru.aequicor.uikit.workspace.WorkspaceColorsRoles,
    diagram: ru.aequicor.uikit.workspace.DiagramLayoutRoles,
): TransformedText {
    val styled = buildAnnotatedString {
        append(raw)
        for (match in (if (mermaid) MermaidSyntaxPattern else SyntaxPattern).findAll(raw.text)) {
            val color = when {
                match.groups[1] != null -> colors.DesktopPrimaryAction
                match.groups[2] != null -> diagram.SyntaxString
                else -> diagram.SyntaxNumber
            }
            addStyle(SpanStyle(color = color), match.range.first, match.range.last + 1)
        }
        var start = 0
        raw.text.split('\n').forEachIndexed { index, sourceLine ->
            val end = start + sourceLine.length
            if (end > start && index == selected) addStyle(SpanStyle(background = diagram.Selection), start, end)
            if (end > start && index == errorLine) {
                addStyle(
                    SpanStyle(background = diagram.SyntaxError.copy(alpha = .15f), color = colors.Error), start, end,
                )
            }
            start = end + 1
        }
    }
    if (lineEnd == null || lineEnd > styled.length) return TransformedText(styled, OffsetMapping.Identity)
    val mapping = object : OffsetMapping {
        override fun originalToTransformed(offset: Int): Int = if (offset > lineEnd) offset + DiagnosticBlankLines.length else offset

        override fun transformedToOriginal(offset: Int): Int = when {
            offset <= lineEnd -> offset
            offset <= lineEnd + DiagnosticBlankLines.length -> lineEnd
            else -> offset - DiagnosticBlankLines.length
        }
    }
    return TransformedText(buildAnnotatedString {
        append(styled.subSequence(0, lineEnd))
        append(DiagnosticBlankLines)
        append(styled.subSequence(lineEnd, styled.length))
    }, mapping)
}

@Composable
internal fun PlantUmlDivider(onResize: (Dp) -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val drag = rememberDraggableState { onResize(with(density) { it.toDp() }) }
    Box(Modifier.width(Diagram.SplitWidth).fillMaxHeight().semantics { contentDescription = "Изменить ширину панели" }
        .onKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (it.key) {
                Key.DirectionLeft -> onResize(-Layout.ReadingWidthStep)
                Key.DirectionRight -> onResize(Layout.ReadingWidthStep)
                else -> return@onKeyEvent false
            }
            true
        }
        .focusable(interactionSource = interaction).draggable(drag, Orientation.Horizontal)
        .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR))),
        contentAlignment = Alignment.Center) {
        Spacer(Modifier.fillMaxHeight().width(Layout.Stroke).background(workspaceInk.HeaderOutline))
        Spacer(Modifier.height(Diagram.HandleHeight).width(Diagram.HandleWidth).background(
            if (focused) workspaceInk.DesktopPrimaryAction else workspaceInk.DesktopWorkMuted,
                workspaceShapes.rounded(Diagram.HandleRadius)))
    }
}
