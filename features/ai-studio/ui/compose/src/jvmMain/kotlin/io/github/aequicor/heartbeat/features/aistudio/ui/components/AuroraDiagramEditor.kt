package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction.SaveViewedDiagram
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDiagramKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.DiagramEditorOutline
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.PlantUmlNavigation
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.canWriteDiagramSource
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.diagramKind
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorViewport
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.workspace.DiagramLayout as Diagram
import ru.aequicor.uikit.workspace.ViewerLayout as Viewer
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private val NarrowEditorWidth = Diagram.NarrowWidth
private const val HistoryLimit = 100

@Composable
internal fun AuroraDiagramEditor(
    file: File,
    initialSource: String,
    sessionId: String?,
    previews: AuroraDiagramPreviews,
    onAction: (SaveViewedDiagram) -> Unit,
    onClose: () -> Unit,
) {
    val workspaceInk = Colors.current
    val mermaid = file.diagramKind == ReplyDiagramKind.Mermaid
    val sourceFormat = if (mermaid) "mermaid" else "plantuml"
    val sourceExtension = if (mermaid) ".mmd" else ".puml"
    val canWrite = file.canWriteDiagramSource
    var input by remember { mutableStateOf(TextFieldValue(initialSource)) }
    var saved by remember { mutableStateOf(initialSource) }
    val undo = remember { mutableStateListOf<TextFieldValue>() }
    val redo = remember { mutableStateListOf<TextFieldValue>() }
    var outline by remember { mutableStateOf<DiagramEditorOutline?>(null) }
    var navigation by remember { mutableStateOf<PlantUmlNavigation?>(null) }
    var sourceMode by remember { mutableStateOf(false) }
    var parsedSource by remember { mutableStateOf<String?>(null) }
    var renderedSource by remember { mutableStateOf<String?>(null) }
    var focusedRow by remember { mutableStateOf<String?>(null) }
    var focusRequest by remember { mutableStateOf(0) }
    var fit by remember { mutableStateOf(1f) }
    var cameraMoved by remember { mutableStateOf(false) }
    var selectedItem by remember { mutableStateOf<DiagramEditorOutline.Item?>(null) }
    var selectedLine by remember { mutableStateOf<Int?>(null) }
    var rendered by remember { mutableStateOf<RenderedDiagram?>(null) }
    var diagnostic by remember { mutableStateOf<String?>(null) }
    var diagnosticLine by remember { mutableStateOf<Int?>(null) }
    var pending by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var editDialog by remember { mutableStateOf<PlantUmlEditForm?>(null) }
    var closeDialog by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf<PlantUmlExport?>(null) }
    var exportText by remember { mutableStateOf(initialSource) }
    var formSource by remember { mutableStateOf<String?>(null) }
    var camera by remember { mutableStateOf(ImageEditorViewport()) }
    var showTree by remember { mutableStateOf(true) }
    var showSource by remember { mutableStateOf(true) }
    var narrowPane by remember { mutableStateOf(PlantUmlPane.Source) }
    var onlyDiagram by remember { mutableStateOf(false) }
    var treeWidth by remember { mutableStateOf(Diagram.TreeWidth) }
    var sourceWidth by remember { mutableStateOf(Diagram.SourceWidth) }
    val dirty = input.text != saved
    val sourceLine = selectedLine ?: input.text.take(input.selection.start).count { it == '\n' }
    val scope = rememberCoroutineScope()
    val panels = rememberSaveableStateHolder()
    val reveal = rememberAttachmentRevealAction(file)

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3500)
            notice = null
        }
    }

    LaunchedEffect(input.text) {
        val requested = input.text
        val mixed = !mermaid && withContext(Dispatchers.Default) { PlantUmlNavigation.isSourceMode(requested) }
        val structure = if (mixed) withContext(Dispatchers.Default) { PlantUmlNavigation.read(requested) } else null
        val parsedOutline = when {
            mermaid -> DiagramEditorOutline.readMermaid(requested)
            mixed -> null
            else -> DiagramEditorOutline.read(requested)
        }
        if (requested != input.text) return@LaunchedEffect
        sourceMode = mixed || parsedOutline == null || (!mermaid && parsedOutline.elements.isEmpty())
        navigation = structure?.takeIf { it.roots.isNotEmpty() }
        focusedRow = focusedRow?.takeIf { structure?.byId?.containsKey(it) == true }
        parsedSource = requested
        outline = parsedOutline.also { parsed ->
            if (selectedLine == null) parsed?.elements?.lastOrNull()?.let { element ->
                selectedLine = element.line
                val start = requested.lineSequence().take(element.line).sumOf { it.length + 1 }
                input = input.copy(selection = TextRange(start.coerceAtMost(requested.length)))
            }
        }
        diagnostic = null
        diagnosticLine = null
        if (rendered != null) delay(250)
        try {
            val result = if (mermaid) previews.preview(sourceFormat, requested)
            else previews.preview(sourceFormat, requested, pixelScale = 1f, clearBackground = true)
            if (input.text == requested) {
                rendered = result
                renderedSource = requested
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (input.text != requested) return@LaunchedEffect
            val syntax = failure as? PlantUmlSyntaxException
            val mermaidSyntax = failure as? MermaidSyntaxException
            diagnosticLine = (syntax?.line ?: mermaidSyntax?.line)?.minus(1)
            diagnostic = when {
                requested.isBlank() -> "Нет данных для диаграммы"
                syntax != null -> "Ошибка синтаксиса PlantUML"
                mermaidSyntax != null -> "Ошибка синтаксиса Mermaid"
                else -> "Не удалось построить схему. Проверьте исходник."
            }
        }
    }

    fun update(next: TextFieldValue) {
        if (next.text != input.text) {
            if (undo.size == HistoryLimit) undo.removeAt(0)
            undo += input
            redo.clear()
            error = null
            notice = null
        }
        input = next
    }

    fun moveHistory(repeat: Boolean) {
        val from = if (repeat) redo else undo
        val to = if (repeat) undo else redo
        if (from.isEmpty()) return
        to += input
        if (mermaid) {
            selectedItem = null
            selectedLine = null
        }
        input = from.removeAt(from.lastIndex)
        error = null
        notice = null
    }

    fun requestClose() {
        if (!pending) {
            if (input.text == saved) onClose() else closeDialog = true
        }
    }

    fun saveSource() {
        if (pending || input.text == saved || !canWrite) return
        val text = input.text
        val completion = CompletableDeferred<String?>()
        pending = true
        error = null
        onAction(SaveViewedDiagram.Source(file.openId, sessionId, saved, text, completion))
        scope.launch {
            try {
                error = completion.await()
                if (error == null) {
                    saved = text
                    notice = "Сохранено"
                }
            } finally {
                completion.cancel()
                pending = false
            }
        }
    }

    fun saveCopy(format: PlantUmlExport, name: String, description: String) {
        if (pending || sessionId == null) return
        val text = exportText
        pending = true
        error = null
        scope.launch {
            val completion = CompletableDeferred<String?>()
            try {
                val content = when (format) {
                    PlantUmlExport.Source -> if (mermaid) SaveViewedDiagram.Copy.Content.Mermaid(text)
                    else SaveViewedDiagram.Copy.Content.PlantUml(text)
                    PlantUmlExport.Image -> SaveViewedDiagram.Copy.Content.Png(previews.preview(sourceFormat, text).png)
                }
                onAction(SaveViewedDiagram.Copy(file.openId, sessionId, name, description, content, completion))
                error = completion.await()
                if (error == null) {
                    export = null
                    val suffix = if (format == PlantUmlExport.Image) ".png" else sourceExtension
                    val displayName = name.trim().let { if (it.endsWith(suffix, true)) it else it + suffix }
                    notice = "Сохранено: " + displayName
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Не удалось построить изображение из текущего исходника"
            } finally {
                completion.cancel()
                pending = false
            }
        }
    }

    fun openForm(form: PlantUmlEditForm) {
        formSource = input.text
        error = null
        editDialog = form
    }

    fun openExport(format: PlantUmlExport) {
        exportText = input.text
        error = null
        export = format
    }

    fun edit(edit: DiagramEditorOutline.Edit) {
        if (formSource != input.text) {
            error = "Исходник изменился. Откройте форму снова."
            editDialog = null
            return
        }
        val current = outline?.takeIf { it.source == input.text } ?: return
        scope.launch {
            val result = current.apply(edit)
            if (input.text != current.source) return@launch
            result.onSuccess { text ->
                if (mermaid) {
                    selectedItem = null
                    selectedLine = null
                }
                update(TextFieldValue(text, selection = TextRange(input.selection.start.coerceAtMost(text.length))))
                editDialog = null
            }.onFailure { error = it.message ?: "Не удалось применить правку" }
        }
    }

    AuroraAttachmentLayer(::requestClose) {
        BoxWithConstraints(Modifier.fillMaxSize().background(workspaceInk.ViewerSurface)) {
            val windowWidth = maxWidth
            val narrow = windowWidth < NarrowEditorWidth
            val hasTree = navigation != null || !sourceMode
            val activePane = if (!hasTree && narrowPane == PlantUmlPane.Tree) PlantUmlPane.Source else narrowPane
            val treeVisible = hasTree && !onlyDiagram && if (narrow) activePane == PlantUmlPane.Tree else showTree
            val sourceVisible = !onlyDiagram && if (narrow) activePane == PlantUmlPane.Source else showSource
            val focused = focusedRow?.let { navigation?.byId?.get(it) }.takeIf { parsedSource == input.text }
            val geometry = rendered?.geometry.takeIf { renderedSource == input.text }
            val edge = focused?.endpoints?.takeIf { it.size == 2 }?.let {
                geometry?.edges?.get(it[0] to it[1]) ?: geometry?.edges?.get(it[1] to it[0])
            }
            val marks = when {
                focused == null || geometry == null -> emptyList()
                focused.endpoints.isNotEmpty() -> focused.endpoints.mapNotNull(geometry.elements::get)
                focused.kind == PlantUmlNavigation.Kind.Field -> listOfNotNull(focused.reference?.let { geometry.rows[it to focused.label] })
                else -> listOfNotNull(focused.reference?.let(geometry.elements::get))
            }
            val selected = outline?.takeIf { it.source == input.text }?.let { current ->
                val items = current.elements + current.relations + current.notes
                selectedItem?.takeIf { it in items } ?: items.firstOrNull { it.line == selectedLine }
            }
            Column(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Escape -> { requestClose(); true }
                    event.key == Key.Z && (event.isCtrlPressed || event.isMetaPressed) -> {
                        moveHistory(event.isShiftPressed)
                        true
                    }
                    mermaid && event.key == Key.S && (event.isCtrlPressed || event.isMetaPressed) -> {
                        if (canWrite) saveSource() else if (sessionId != null && !pending) openExport(PlantUmlExport.Source)
                        true
                    }
                    event.key == Key.Y && (event.isCtrlPressed || event.isMetaPressed) -> { moveHistory(true); true }
                    else -> false
                }
            }) {
                PlantUmlToolbar(
                    file.name, dirty, narrow, outline?.takeIf { it.source == input.text }, selected, onlyDiagram,
                    showTree = if (hasTree && !treeVisible) ({
                        onlyDiagram = false
                        if (narrow) narrowPane = PlantUmlPane.Tree else showTree = true
                    }) else null,
                    showSource = if (!sourceVisible) ({
                        onlyDiagram = false
                        if (narrow) narrowPane = PlantUmlPane.Source else showSource = true
                    }) else null,
                    sourceMode = sourceMode,
                    toggleDiagramMode = { onlyDiagram = !onlyDiagram },
                    onOpenForm = ::openForm,
                    reveal = reveal,
                    onClose = ::requestClose,
                )
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (treeVisible) {
                        panels.SaveableStateProvider("structure") {
                            val width = Modifier.width(treeWidth.coerceAtMost(windowWidth * .36f) -
                                if (narrow) Dp.Hairline else Diagram.SplitWidth).fillMaxHeight()
                            val hide = { if (narrow) narrowPane = PlantUmlPane.Hidden else showTree = false }
                            val current = navigation
                            if (current != null) {
                                PlantUmlNavigationPanel(current, focusedRow, onSelect = { row ->
                                    val line = row.line
                                    if (parsedSource == input.text && line != null) {
                                        focusedRow = row.id
                                        focusRequest++
                                        selectedLine = line
                                        val start = input.text.lineSequence().take(line).sumOf { it.length + 1 }
                                        input = input.copy(selection = TextRange(start.coerceAtMost(input.text.length)))
                                    }
                                }, onHide = hide, modifier = width)
                            } else {
                                PlantUmlStructure(outline, sourceLine, onSelect = { item ->
                                    if (parsedSource == input.text) {
                                        if (mermaid) {
                                            selectedItem = item
                                            focusRequest++
                                            if (!narrow) showSource = true
                                        }
                                        selectedLine = item.line
                                        val start = input.text.lineSequence().take(item.line).sumOf { it.length + 1 }
                                        input = input.copy(selection = TextRange(start.coerceAtMost(input.text.length)))
                                    }
                                }, onHide = hide, modifier = width, selectedItem = selected.takeIf { mermaid })
                            }
                        }
                        if (narrow) PlantUmlVerticalLine() else PlantUmlDivider { delta ->
                            treeWidth = (treeWidth + delta).coerceIn(Diagram.TreeMin, Diagram.TreeMax)
                        }
                    }
                    PlantUmlCanvas(
                        rendered, diagnostic, { camera }, { cameraMoved = true; camera = camera.copy(pan = camera.pan + it) },
                        { factor, anchor -> cameraMoved = true; camera = camera.zoomAround(factor, anchor) },
                        Modifier.weight(1f).fillMaxHeight(),
                        marks = marks, edge = edge, focusRequest = focusRequest,
                        onFitChanged = { next ->
                            if (cameraMoved && fit != next) camera = camera.copy(zoom = camera.zoom * fit / next)
                            fit = next
                        },
                        onReveal = { position -> cameraMoved = true; camera = position },
                        updating = mermaid && renderedSource != input.text && diagnostic == null,
                    )
                    if (sourceVisible) {
                        if (narrow) PlantUmlVerticalLine() else PlantUmlDivider { delta ->
                            sourceWidth = (sourceWidth - delta).coerceIn(Diagram.SourceMin, Diagram.SourceMax)
                        }
                        panels.SaveableStateProvider("source") {
                            PlantUmlSource(
                                input, sourceLine, diagnostic, diagnosticLine, onEdit = { value ->
                                    focusedRow = null
                                    selectedItem = null
                                    selectedLine = value.text.take(value.selection.start).count { it == '\n' }
                                    update(value)
                                },
                                onHide = { if (narrow) narrowPane = PlantUmlPane.Hidden else showSource = false },
                                modifier = Modifier
                                    .width(if (narrow) Diagram.NarrowSourceWidth.coerceAtMost(windowWidth * .55f)
                                    else sourceWidth.coerceAtMost(windowWidth * .46f) - Diagram.SplitWidth)
                                        .fillMaxHeight(),
                                revealLine = focused?.line ?: selectedItem?.line.takeIf { mermaid },
                                revealRequest = if (mermaid) focusRequest else 0,
                                mermaid = mermaid,
                            )
                        }
                    }
                }
                if (error != null && export == null && editDialog == null) PlantUmlMessage(error.orEmpty(), true)
                reveal?.error?.let { PlantUmlMessage(it, true) }
                if (notice != null) PlantUmlMessage(notice.orEmpty(), false)
                PlantUmlFooter(
                    zoom = camera.zoom * fit,
                    onZoom = { cameraMoved = true; camera = camera.zoomAround(it, Offset.Zero) },
                    onCenter = { cameraMoved = false; camera = ImageEditorViewport() },
                    canUndo = undo.isNotEmpty(),
                    canRedo = redo.isNotEmpty(),
                    undo = { moveHistory(false) },
                    redo = { moveHistory(true) },
                    canSave = dirty && !pending,
                    canExport = sessionId != null,
                    canWrite = canWrite,
                    allowExportWithoutEdits = mermaid && !pending,
                    save = ::saveSource,
                    export = ::openExport,
                )
            }
            if (closeDialog) {
                PlantUmlCloseDialog(
                    canExport = sessionId != null,
                    dismiss = { closeDialog = false },
                    discard = onClose,
                    export = { closeDialog = false; openExport(PlantUmlExport.Source) },
                )
            }
            export?.let { format ->
                PlantUmlExportDialog(
                    file.name, format, pending, error, { error = null; export = null }, ::saveCopy, sourceExtension,
                )
            }
            val current = outline?.takeIf { it.source == input.text }
            editDialog?.let { form ->
                if (current != null) PlantUmlEditDialog(form, current, selected, error, { editDialog = null; error = null }, ::edit)
            }
        }
    }
}

@Composable
internal fun PlantUmlPaneHeader(label: String, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().height(Diagram.PaneHeader).padding(horizontal = Layout.ContentInset),
            verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            AuroraHeaderText(label,
                style = HbTypography.Label.copy(fontSize = Diagram.TitleSize, fontWeight = FontWeight.SemiBold))
            actions()
        }
        PlantUmlHorizontalLine()
    }
}

@Composable
private fun PlantUmlFooter(
    zoom: Float, onZoom: (Float) -> Unit, onCenter: () -> Unit, canUndo: Boolean, canRedo: Boolean,
    undo: () -> Unit, redo: () -> Unit, canSave: Boolean, canExport: Boolean, canWrite: Boolean, save: () -> Unit,
    export: (PlantUmlExport) -> Unit, allowExportWithoutEdits: Boolean,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    Column {
        PlantUmlHorizontalLine()
        Row(Modifier.fillMaxWidth().height(Diagram.FooterHeight).padding(horizontal = Diagram.ToolbarInset),
            verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            Row(Modifier.width(Diagram.ZoomWidth).height(Viewer.ActionHeight)
                .background(workspaceInk.ViewerToolbar, workspaceShapes.rounded(Diagram.ZoomRadius))
                .padding(horizontal = Layout.SmallGap), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                PlantUmlTool("Уменьшить", glyph = HbIconGlyph.Minus) { onZoom(1f / 1.25f) }
                AuroraHeaderText((zoom * 100).roundToInt().toString() + "%",
                    style = HbTypography.Code.copy(fontSize = Diagram.ZoomSize))
                PlantUmlTool("Увеличить", glyph = HbIconGlyph.Plus) { onZoom(1.25f) }
            }
            PlantUmlTool("Центрировать", asset = PlantUmlIcon.Center, showText = true, onClick = onCenter)
            Spacer(Modifier.weight(1f))
            PlantUmlTool("Отменить", asset = PlantUmlIcon.Undo, enabled = canUndo, onClick = undo)
            PlantUmlTool("Повторить", asset = PlantUmlIcon.Redo, enabled = canRedo, onClick = redo)
            Spacer(Modifier.width(Layout.ContentInset))
            PlantUmlSaveButton(canSave, canExport, save, export, canWrite, allowExportWithoutEdits)
        }
    }
}

@Composable
internal fun PlantUmlSaveButton(
    enabled: Boolean, canExport: Boolean, save: () -> Unit, export: (PlantUmlExport) -> Unit, canWrite: Boolean = true,
    allowExportWithoutEdits: Boolean = false,
) {
    val workspaceInk = Colors.current
    val screenDiagramRoles = Diagram.current
    val screenViewerRoles = Viewer.current
    val available = enabled || (allowExportWithoutEdits && canExport)
    var expanded by remember(available) { mutableStateOf(false) }
    HbMenu(
        expanded && available, { expanded = false },
        actions = listOf(
            HbMenuAction(if (canWrite) "Сохранить изменения" else "Нельзя записать в исходник",
                { expanded = false; save() }, enabled = canWrite && enabled),
            HbMenuAction("Сохранить копию…", { expanded = false; export(PlantUmlExport.Source) }, enabled = canExport),
            HbMenuAction("Сохранить изображение…", { expanded = false; export(PlantUmlExport.Image) }, enabled = canExport),
        ),
        presentation = HbMenuPresentation.AuroraAttachment,
        alignEnd = true,
        popupWidth = Diagram.SaveMenuWidth,
    ) { modifier ->
        val ink = if (available) workspaceInk.DesktopOnPrimaryAction else screenDiagramRoles.DisabledInk
        AuroraHeaderButton(
            "Сохранить", { expanded = !expanded }, modifier.width(Diagram.SaveWidth),
            height = Viewer.ActionHeight, radius = Viewer.FieldRadius, verticalInset = Dp.Hairline, enabled = available,
            fill = if (available) screenViewerRoles.Primary else screenDiagramRoles.DisabledFill,
            hoverFill = screenDiagramRoles.HoverFill,
            contentPadding = PaddingValues(start = Diagram.SaveInset),
        ) {
            AuroraHeaderText("Сохранить", color = ink, style = HbTypography.Label.copy(fontSize = Viewer.ActionSize))
            Spacer(Modifier.width(Layout.Space))
            HbIcon(HbIconGlyph.ChevronDown, size = Layout.SmallGlyph, tint = ink)
        }
    }
}

@Composable
internal fun PlantUmlHorizontalLine() {
    val workspaceInk = Colors.current
    Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(workspaceInk.HeaderOutline))
}

@Composable
internal fun PlantUmlVerticalLine() {
    val workspaceInk = Colors.current
    Spacer(Modifier.fillMaxHeight().width(Layout.Stroke).background(workspaceInk.HeaderOutline))
}

@Composable
internal fun PlantUmlMessage(message: String, error: Boolean, modifier: Modifier = Modifier) {
    val workspaceInk = Colors.current
    AuroraText(message, modifier.background(workspaceInk.ViewerSurface)
        .padding(horizontal = Layout.ContentInset, vertical = Layout.ControlGap),
        color = if (error) workspaceInk.Error else workspaceInk.DesktopWorkMuted)
}
