package io.github.aequicor.heartbeat.features.aistudio.ui.components.plantuml

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuPresentation
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageEditor
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ImageEditor.Mark
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraAttachmentLayer
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraControl
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraDiagramPreviews
import io.github.aequicor.heartbeat.features.aistudio.ui.components.AuroraText
import io.github.aequicor.heartbeat.features.aistudio.ui.components.ImageEditorExport
import io.github.aequicor.heartbeat.features.aistudio.ui.components.RenderedDiagram
import io.github.aequicor.heartbeat.features.aistudio.ui.components.auroraCodeFontFamily
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditDocument
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditResult
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorIconButton
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorPrimary
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorViewport
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.resizeMarks
import io.github.aequicor.heartbeat.features.aistudio.ui.components.rememberArtifactSaveLauncher
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_viewer_center
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_viewer_zoom_in
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_viewer_zoom_out
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_close
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_mark
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_redo
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_save
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_undo
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.DiagramEditorLayout as Editor
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private enum class PlantUmlView(val label: String) {

    Split("Рядом"),
    Source("Исходник"),
    Diagram("Диаграмма"),
}

private const val ZoomStep = 1.25f
private const val PercentScale = 100

private class PlantUmlEditorState(source: String, touch: Boolean) {

    var history by mutableStateOf(PlantUmlEditHistory(initialPlantUmlValue(source)))
    var view by mutableStateOf(if (touch) PlantUmlView.Diagram else PlantUmlView.Split)
    var tool by mutableStateOf<PlantUmlTool?>(null)
    var marking by mutableStateOf(false)
    var editedMark by mutableStateOf<Pair<Int?, Mark>?>(null)
    var viewport by mutableStateOf(ImageEditorViewport(fitUpscale = true))
    var saveMenu by mutableStateOf(false)
    var showExport by mutableStateOf(false)
    var description by mutableStateOf(ImageEditor("", listOf()))
    var focusAfterInsert by mutableStateOf(false)
    val sourceFocus = FocusRequester()
    val initialFocus = FocusRequester()

    private var rendered by mutableStateOf<RenderedDiagram?>(null)
    private var completedSource by mutableStateOf<String?>(null)
    private var renderFailed by mutableStateOf(false)
    private var retry by mutableIntStateOf(0)

    val text: String get() = history.value.text
    val preview: RenderedDiagram? get() = rendered.takeIf { text.isNotBlank() && text.length <= Editor.MaxSourceLength }
    val canRetry: Boolean get() = completedSource == text && renderFailed
    val status: String?
        get() = when {
            text.isBlank() -> "Введите исходник PlantUML"
            text.length > Editor.MaxSourceLength -> "Исходник длиннее ${Editor.MaxSourceLength} символов"
            completedSource != text -> if (rendered == null) "Подготавливаю диаграмму…" else "Обновляю диаграмму…"
            renderFailed -> "Не удалось отобразить диаграмму. Проверьте исходник."
            else -> null
        }

    fun retryRender() {
        completedSource = null
        retry++
    }

    @OptIn(FlowPreview::class)
    suspend fun renderChanges(previews: AuroraDiagramPreviews) {
        snapshotFlow { text to retry }
            .debounce(Editor.SourceRefreshDelayMs)
            .conflate()
            .collect { (candidate) ->
                if (candidate.isNotBlank() && candidate.length <= Editor.MaxSourceLength) {
                    render(previews, candidate)
                }
            }
    }

    private suspend fun render(previews: AuroraDiagramPreviews, candidate: String) {
        try {
            val next = previews.preview("PlantUML", candidate, Editor.PreviewBasePixelScale)
            val previous = rendered
            if (previous != null) description = description.resizeMarks(previous.rasterSize(), next.rasterSize())
            if (previous?.bitmap != next.bitmap) editedMark = null
            rendered = next
            renderFailed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            renderFailed = true
        }
        completedSource = candidate
    }

    fun handleKey(event: KeyEvent, onClose: () -> Unit): Boolean {
        val shortcut = event.isCtrlPressed || event.isMetaPressed
        val editShortcut = tool == null && shortcut
        when {
            event.key == Key.Escape -> dismiss(onClose)
            shortcut && event.key == Key.S -> {
                if (text.isNotBlank()) saveMenu = true
            }
            editShortcut && event.key == Key.Z -> history = if (event.isShiftPressed) history.redo() else history.undo()
            editShortcut && event.key == Key.Y -> history = history.redo()
            else -> return false
        }
        return true
    }

    private fun dismiss(onClose: () -> Unit) {
        when {
            editedMark != null -> editedMark = null
            tool != null -> tool = null
            marking -> marking = false
            else -> onClose()
        }
    }
}

@Composable
internal fun AuroraPlantUmlAttachmentEditor(
    file: File,
    source: String,
    previews: AuroraDiagramPreviews,
    touch: Boolean,
    onSaveImage: ((ImageEditResult) -> Unit)?,
    imageSaveFailed: Boolean,
    onClose: () -> Unit,
) {
    key(file.openId) {
        val editor = remember(source) { PlantUmlEditorState(source, touch) }
        var saveFailed by remember { mutableStateOf(false) }
        val save = rememberArtifactSaveLauncher { saveFailed = it }
        // The main window owns the render; the overlay consumes the finished bitmap.
        LaunchedEffect(previews, editor) { editor.renderChanges(previews) }
        val preview = editor.preview
        val document = remember(preview, editor.description) {
            preview?.let { ImageEditDocument(it.rasterSize(), editor.description) }
        }
        val canExport = onSaveImage != null && editor.status == null && document != null
        AuroraAttachmentLayer(onClose) {
            PlantUmlEditorContent(
                name = file.name,
                touch = touch,
                editor = editor,
                document = document,
                onSaveSource = {
                    saveFailed = false
                    save(file.copy(
                        name = "${file.name.substringBeforeLast('.')} — копия.${file.name.substringAfterLast('.')}",
                        content = editor.text,
                        base64Encoded = false,
                    ))
                },
                onSaveImage = if (canExport) { { editor.showExport = true } } else null,
                saveError = when {
                    saveFailed -> "Не удалось сохранить копию PlantUML"
                    imageSaveFailed -> "Не удалось сохранить копию изображения"
                    else -> null
                },
                onClose = onClose,
            )
            if (editor.showExport && onSaveImage != null) {
                if (preview != null && document != null) {
                    ImageEditorExport(
                        original = preview.bitmap,
                        document = document,
                        file = file,
                        draft = false,
                        edited = true,
                        onCancel = { editor.showExport = false },
                        onSave = {
                            editor.showExport = false
                            onSaveImage(it)
                        },
                        bakeMarks = true,
                        onMarks = { editor.description = it },
                    )
                }
            }
        }
    }
}

private fun RenderedDiagram.rasterSize() = IntSize(bitmap.width, bitmap.height)

@Composable
private fun PlantUmlEditorContent(
    name: String,
    touch: Boolean,
    editor: PlantUmlEditorState,
    document: ImageEditDocument?,
    onSaveSource: () -> Unit,
    onSaveImage: (() -> Unit)?,
    saveError: String?,
    onClose: () -> Unit,
) {
    val workspaceInk = Colors.current
    BoxWithConstraints(Modifier.fillMaxSize().background(workspaceInk.ViewerSurface)) {
        val wide = maxWidth >= Editor.HeaderBreakpoint
        val mode = if (editor.view == PlantUmlView.Split && !wide) PlantUmlView.Diagram else editor.view
        SideEffect(editor) {
            if (!touch) editor.initialFocus.requestFocus()
        }
        LaunchedEffect(mode, editor.focusAfterInsert) {
            if (editor.focusAfterInsert && mode != PlantUmlView.Diagram) {
                // The updated selection must be measured before Compose starts the input session.
                withFrameNanos { }
                editor.sourceFocus.requestFocus()
                editor.focusAfterInsert = false
            }
        }
        Column(
            Modifier.fillMaxSize().semantics { paneTitle = "Редактор PlantUML" }
                .onPreviewKeyEvent { it.type == KeyEventType.KeyDown && editor.handleKey(it, onClose) },
        ) {
            EditorHeader(name, editor, onSaveSource, onSaveImage, onClose)
            PlantUmlDivider()
            EditorTools(editor, mode, wide)
            PlantUmlDivider()
            EditorViewOptions(editor, mode, wide)
            PlantUmlDivider()
            saveError?.let { AuroraText(it, Modifier.padding(Layout.ContentInset), color = workspaceInk.Error) }
            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (mode != PlantUmlView.Diagram) PlantUmlSource(
                    editor.history.value, { editor.history = editor.history.edit(it) },
                    Modifier.weight(1f).focusRequester(editor.sourceFocus),
                )
                if (mode == PlantUmlView.Split) {
                    Spacer(Modifier.fillMaxHeight().width(Layout.Stroke).background(workspaceInk.Line))
                }
                if (mode != PlantUmlView.Source) {
                    PlantUmlPreview(
                        editor.preview, document, editor.status, if (editor.canRetry) editor::retryRender else null,
                        editor.viewport, { editor.viewport = it }, editor.marking, editor.editedMark,
                        { editor.editedMark = it }, { editor.description = editor.description.copy(marks = it) },
                        Modifier.weight(1f),
                    )
                }
            }
            PlantUmlDivider()
            EditorFooter(editor, mode)
        }
    }
}

@Composable
private fun EditorHeader(
    name: String,
    editor: PlantUmlEditorState,
    onSaveSource: () -> Unit,
    onSaveImage: (() -> Unit)?,
    onClose: () -> Unit,
) {
    val workspaceInk = Colors.current
    Row(
        Modifier.fillMaxWidth().height(Editor.HeaderHeight).padding(horizontal = Layout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KitText(
            name, Modifier.weight(1f), HbTypography.Label.copy(color = workspaceInk.DesktopInk),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        HbMenu(
            expanded = editor.saveMenu,
            onDismissRequest = { editor.saveMenu = false },
            actions = listOf(
                HbMenuAction("Сохранить копию исходника", onSaveSource),
                HbMenuAction("Сохранить как изображение", { onSaveImage?.invoke() }, enabled = onSaveImage != null),
            ),
            presentation = HbMenuPresentation.AuroraFileActions,
            alignEnd = true,
        ) { trigger ->
            ImageEditorPrimary(
                "Сохранить", { editor.saveMenu = !editor.saveMenu }, enabled = editor.text.isNotBlank(),
                icon = Res.drawable.image_editor_save, modifier = trigger,
            )
        }
        ImageEditorIconButton(
            "Закрыть редактор", Res.drawable.image_editor_close, onClose,
            modifier = Modifier.focusRequester(editor.initialFocus),
        )
    }
}

@Composable
private fun EditorTools(editor: PlantUmlEditorState, mode: PlantUmlView, wide: Boolean) {
    PlantUmlToolbar {
        PlantUmlTool.entries.forEach { choice ->
            ImageEditorIconButton(
                choice.label, choice.icon,
                onClick = {
                    editor.editedMark = null
                    editor.marking = false
                    editor.tool = choice.takeUnless { editor.tool == it }
                },
                active = editor.tool == choice,
                tooltip = choice.hint,
            )
        }
        ImageEditorIconButton(
            "Метка", Res.drawable.image_editor_mark,
            onClick = {
                editor.marking = !editor.marking
                editor.tool = null
                if (mode == PlantUmlView.Source) {
                    editor.view = if (wide) PlantUmlView.Split else PlantUmlView.Diagram
                }
            },
            enabled = editor.preview != null && editor.status == null,
            active = editor.marking,
            tooltip = "Поставить метку на диаграмме",
        )
    }
    val chosen = editor.tool
    if (chosen != null) {
        key(chosen) {
            val value = editor.history.value
            val participants = remember(value.text) { plantUmlParticipants(value.text) }
            val selection = value.text.substring(value.selection.min, value.selection.max)
            PlantUmlToolForm(chosen, participants, selection) { snippet ->
                editor.history = editor.history.edit(value.insertPlantUml(snippet), force = true)
                editor.tool = null
                if (mode == PlantUmlView.Diagram) editor.view = if (wide) PlantUmlView.Split else PlantUmlView.Source
                editor.focusAfterInsert = true
            }
        }
    }
}

@Composable
@Suppress("DEPRECATION") // The viewer uses the common clipboard API on Android and Desktop.
private fun EditorViewOptions(editor: PlantUmlEditorState, mode: PlantUmlView, wide: Boolean) {
    val clipboard = LocalClipboardManager.current
    PlantUmlToolbar {
        PlantUmlView.entries.filter { wide || it != PlantUmlView.Split }.forEach { choice ->
            PlantUmlButton(choice.label, mode == choice) {
                editor.view = choice
                if (choice == PlantUmlView.Source) editor.editedMark = null
            }
        }
        PlantUmlButton("Копировать исходник") { clipboard.setText(AnnotatedString(editor.text)) }
    }
}

@Composable
private fun EditorFooter(editor: PlantUmlEditorState, mode: PlantUmlView) {
    val workspaceInk = Colors.current
    val history = editor.history
    val viewport = editor.viewport
    PlantUmlToolbar {
        ImageEditorIconButton(
            "Отменить правку", Res.drawable.image_editor_undo,
            { editor.history = history.undo() }, enabled = history.canUndo,
        )
        ImageEditorIconButton(
            "Повторить правку", Res.drawable.image_editor_redo,
            { editor.history = history.redo() }, enabled = history.canRedo,
        )
        if (mode != PlantUmlView.Source) {
            ImageEditorIconButton("Уменьшить", Res.drawable.attachment_viewer_zoom_out, {
                editor.viewport = viewport.zoomAround(1f / ZoomStep, Offset.Zero)
            })
            AuroraText("${(viewport.zoom * PercentScale).roundToInt()}%", small = true)
            ImageEditorIconButton("Увеличить", Res.drawable.attachment_viewer_zoom_in, {
                editor.viewport = viewport.zoomAround(ZoomStep, Offset.Zero)
            })
            ImageEditorIconButton("Уместить диаграмму", Res.drawable.attachment_viewer_center, {
                editor.viewport = ImageEditorViewport(fitUpscale = true)
            })
        }
        AuroraText(
            "${editor.text.count { it == '\n' } + 1} строк · ${editor.text.length} симв.",
            small = true, color = workspaceInk.DesktopWorkMuted,
        )
    }
}

@Composable
private fun PlantUmlToolbar(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
            .padding(horizontal = Layout.ContentInset, vertical = Layout.SmallGap),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun PlantUmlButton(label: String, active: Boolean? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val workspaceInk = Colors.current
    AuroraControl(
        onClick, if (active == null) Modifier else Modifier.semantics { selected = active },
        label = label, round = false, enabled = enabled,
        background = if (active == true) workspaceInk.NavigationHover else workspaceInk.ViewerSurface,
        hoverBackground = workspaceInk.WorkHover,
    ) { AuroraText(label, color = if (enabled) workspaceInk.DesktopInk else workspaceInk.DesktopWorkMuted,
    small = true) }
}

@Composable
private fun PlantUmlDivider() {
    val workspaceInk = Colors.current
    Box(Modifier.fillMaxWidth().height(Layout.Stroke).background(workspaceInk.Line))
}

@Composable
private fun PlantUmlSource(
    value: TextFieldValue,
    onEdit: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceInk = Colors.current
    val screenDiagramEditorRoles = Editor.current
    val style = HbTypography.Code.copy(color = workspaceInk.DesktopInk, fontFamily = auroraCodeFontFamily())
    AuroraEditor(
        value, onValueChange = onEdit,
        modifier = modifier.fillMaxSize().background(screenDiagramEditorRoles.SourceSurface)
            .semantics { contentDescription = "Исходник PlantUML" }
            .padding(
                start = Editor.SourceStartInset, end = Editor.SourceEndInset,
                top = Editor.SourceTopInset, bottom = Editor.SourceBottomInset,
            ),
        textStyle = style,
        cursorBrush = SolidColor(workspaceInk.DesktopInk),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize()) {
                if (value.text.isEmpty()) KitText("@startuml", style = style.copy(color =
                    screenDiagramEditorRoles.PlaceholderInk))
                inner()
            }
        },
    )
}
