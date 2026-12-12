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
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraPlantUmlEditor as Editor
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlin.math.roundToInt

private enum class PlantUmlView(val label: String) {

    Split("Рядом"),
    Source("Исходник"),
    Diagram("Диаграмма"),
}

@Composable
@OptIn(FlowPreview::class)
internal fun AuroraPlantUmlAttachmentEditor(
    file: File,
    source: String,
    previews: AuroraDiagramPreviews,
    touch: Boolean,
    onSaveImage: ((ImageEditResult) -> Unit)?,
    imageSaveFailed: Boolean,
    onClose: () -> Unit,
) = key(file.openId) {
    val initial = remember(source) { initialPlantUmlValue(source) }
    var history by remember(initial) { mutableStateOf(PlantUmlEditHistory(initial)) }
    var retry by remember(initial) { mutableIntStateOf(0) }
    var rendered by remember(initial) { mutableStateOf<RenderedDiagram?>(null) }
    var completedSource by remember(initial) { mutableStateOf<String?>(null) }
    var renderFailed by remember(initial) { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var description by remember(initial) { mutableStateOf(ImageEditor("", emptyList())) }
    var showExport by remember { mutableStateOf(false) }
    val save = rememberArtifactSaveLauncher { saveFailed = it }
    val text = history.value.text

    // The main window owns the render; the overlay consumes the finished bitmap.
    LaunchedEffect(previews, initial) {
        snapshotFlow { history.value.text to retry }
            .debounce(Editor.SourceRefreshDelayMs)
            .conflate()
            .collect { (candidate) ->
                if (candidate.isBlank() || candidate.length > Editor.MaxSourceLength) return@collect
                try {
                    val next = previews.preview("PlantUML", candidate, Editor.PreviewBasePixelScale)
                    rendered?.let { previous -> description = description.resizeMarks(previous.rasterSize(), next.rasterSize()) }
                    rendered = next
                    renderFailed = false
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    renderFailed = true
                }
                completedSource = candidate
            }
    }
    val status = when {
        text.isBlank() -> "Введите исходник PlantUML"
        text.length > Editor.MaxSourceLength -> "Исходник длиннее ${Editor.MaxSourceLength} символов"
        completedSource != text -> if (rendered == null) "Подготавливаю диаграмму…" else "Обновляю диаграмму…"
        renderFailed -> "Не удалось отобразить диаграмму. Проверьте исходник."
        else -> null
    }
    val preview = rendered.takeIf { text.isNotBlank() && text.length <= Editor.MaxSourceLength }
    val document = remember(preview, description) { preview?.let { ImageEditDocument(it.rasterSize(), description) } }
    AuroraAttachmentLayer(onClose) {
        PlantUmlEditorContent(
            name = file.name,
            touch = touch,
            history = history,
            onEdit = { history = it },
            preview = preview,
            document = document,
            previewStatus = status,
            onMarks = { description = description.copy(marks = it) },
            onRetry = if (completedSource == text && renderFailed) {
                {
                    completedSource = null
                    retry++
                }
            } else null,
            onSaveSource = {
                saveFailed = false
                save(file.copy(
                    name = "${file.name.substringBeforeLast('.')} — копия.${file.name.substringAfterLast('.')}",
                    content = text,
                    base64Encoded = false,
                ))
            },
            onSaveImage = if (onSaveImage != null && status == null && document != null) {
                { showExport = true }
            } else null,
            saveError = when {
                saveFailed -> "Не удалось сохранить копию PlantUML"
                imageSaveFailed -> "Не удалось сохранить копию изображения"
                else -> null
            },
            onClose = onClose,
        )
        if (showExport && onSaveImage != null && preview != null && document != null) {
            ImageEditorExport(
                original = preview.bitmap,
                document = document,
                file = file,
                draft = false,
                edited = true,
                onCancel = { showExport = false },
                onSave = {
                    showExport = false
                    onSaveImage(it)
                },
                bakeMarks = true,
                onMarks = { description = it },
            )
        }
    }
}

private fun RenderedDiagram.rasterSize() = IntSize(bitmap.width, bitmap.height)

@Composable
@Suppress("DEPRECATION") // The viewer uses the common clipboard API on Android and Desktop.
private fun PlantUmlEditorContent(
    name: String,
    touch: Boolean,
    history: PlantUmlEditHistory,
    onEdit: (PlantUmlEditHistory) -> Unit,
    preview: RenderedDiagram?,
    document: ImageEditDocument?,
    previewStatus: String?,
    onMarks: (List<Mark>) -> Unit,
    onRetry: (() -> Unit)?,
    onSaveSource: () -> Unit,
    onSaveImage: (() -> Unit)?,
    saveError: String?,
    onClose: () -> Unit,
) {
    var view by remember { mutableStateOf(if (touch) PlantUmlView.Diagram else PlantUmlView.Split) }
    var tool by remember { mutableStateOf<PlantUmlTool?>(null) }
    var marking by remember { mutableStateOf(false) }
    var editedMark by remember(preview?.bitmap) { mutableStateOf<Pair<Int?, Mark>?>(null) }
    var viewport by remember { mutableStateOf(ImageEditorViewport(fitUpscale = true)) }
    var saveMenu by remember { mutableStateOf(false) }
    val sourceFocus = remember { FocusRequester() }
    val initialFocus = remember { FocusRequester() }
    var focusAfterInsert by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val value = history.value

    BoxWithConstraints(Modifier.fillMaxSize().background(Colors.ViewerSurface)) {
        val wide = maxWidth >= Editor.HeaderBreakpoint
        val mode = if (view == PlantUmlView.Split && !wide) PlantUmlView.Diagram else view
        LaunchedEffect(initialFocus) {
            if (!touch) initialFocus.requestFocus()
        }
        LaunchedEffect(mode, focusAfterInsert) {
            if (focusAfterInsert && mode != PlantUmlView.Diagram) {
                // The updated selection must be measured before Compose starts the input session.
                withFrameNanos { }
                sourceFocus.requestFocus()
                focusAfterInsert = false
            }
        }
        Column(
            Modifier.fillMaxSize().semantics { paneTitle = "Редактор PlantUML" }.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val shortcut = event.isCtrlPressed || event.isMetaPressed
                when {
                    event.key == Key.Escape -> {
                        when {
                            editedMark != null -> editedMark = null
                            tool != null -> tool = null
                            marking -> marking = false
                            else -> onClose()
                        }
                        true
                    }
                    shortcut && event.key == Key.S -> {
                        if (value.text.isNotBlank()) saveMenu = true
                        true
                    }
                    tool == null && shortcut && event.key == Key.Z -> {
                        onEdit(if (event.isShiftPressed) history.redo() else history.undo())
                        true
                    }
                    tool == null && shortcut && event.key == Key.Y -> {
                        onEdit(history.redo())
                        true
                    }
                    else -> false
                }
            },
        ) {
            Row(
                Modifier.fillMaxWidth().height(Editor.HeaderHeight).padding(horizontal = Layout.ContentInset),
                horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    name, Modifier.weight(1f), HbTypography.Label.copy(color = Colors.DesktopInk),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                HbMenu(
                    expanded = saveMenu,
                    onDismissRequest = { saveMenu = false },
                    actions = listOf(
                        HbMenuAction("Сохранить копию исходника", onSaveSource),
                        HbMenuAction("Сохранить как изображение", { onSaveImage?.invoke() }, enabled = onSaveImage != null),
                    ),
                    presentation = HbMenuPresentation.AuroraFileActions,
                    alignEnd = true,
                ) { trigger ->
                    ImageEditorPrimary(
                        "Сохранить", { saveMenu = !saveMenu }, enabled = value.text.isNotBlank(),
                        icon = Res.drawable.image_editor_save, modifier = trigger,
                    )
                }
                ImageEditorIconButton(
                    "Закрыть редактор", Res.drawable.image_editor_close, onClose, modifier = Modifier.focusRequester(initialFocus),
                )
            }
            PlantUmlDivider()
            PlantUmlToolbar {
                PlantUmlTool.entries.forEach { choice ->
                    ImageEditorIconButton(
                        choice.label, choice.icon,
                        onClick = {
                            editedMark = null
                            marking = false
                            tool = choice.takeUnless { tool == it }
                        },
                        active = tool == choice,
                        tooltip = choice.hint,
                    )
                }
                ImageEditorIconButton(
                    "Метка", Res.drawable.image_editor_mark,
                    onClick = {
                        marking = !marking
                        tool = null
                        if (mode == PlantUmlView.Source) view = if (wide) PlantUmlView.Split else PlantUmlView.Diagram
                    },
                    enabled = preview != null && previewStatus == null,
                    active = marking,
                    tooltip = "Поставить метку на диаграмме",
                )
            }
            tool?.let { chosen ->
                key(chosen) {
                    val participants = remember(value.text) { plantUmlParticipants(value.text) }
                    PlantUmlToolForm(chosen, participants, value.text.substring(value.selection.min, value.selection.max)) { snippet ->
                        onEdit(history.edit(value.insertPlantUml(snippet), force = true))
                        tool = null
                        if (mode == PlantUmlView.Diagram) view = if (wide) PlantUmlView.Split else PlantUmlView.Source
                        focusAfterInsert = true
                    }
                }
            }
            PlantUmlDivider()
            PlantUmlToolbar {
                PlantUmlView.entries.filter { wide || it != PlantUmlView.Split }.forEach { choice ->
                    PlantUmlButton(choice.label, mode == choice) {
                        view = choice
                        if (choice == PlantUmlView.Source) editedMark = null
                    }
                }
                PlantUmlButton("Копировать исходник") { clipboard.setText(AnnotatedString(value.text)) }
            }
            PlantUmlDivider()
            saveError?.let { AuroraText(it, Modifier.padding(Layout.ContentInset), color = Colors.Error) }
            Row(Modifier.fillMaxWidth().weight(1f)) {
                if (mode != PlantUmlView.Diagram) PlantUmlSource(
                    value, { onEdit(history.edit(it)) }, Modifier.weight(1f).focusRequester(sourceFocus),
                )
                if (mode == PlantUmlView.Split) {
                    Spacer(Modifier.fillMaxHeight().width(Layout.Stroke).background(Colors.Line))
                }
                if (mode != PlantUmlView.Source) {
                    PlantUmlPreview(
                        preview, document, previewStatus, onRetry, viewport, { viewport = it },
                        marking, editedMark, { editedMark = it }, onMarks, Modifier.weight(1f),
                    )
                }
            }
            PlantUmlDivider()
            PlantUmlToolbar {
                ImageEditorIconButton("Отменить правку", Res.drawable.image_editor_undo, { onEdit(history.undo()) }, enabled = history.canUndo)
                ImageEditorIconButton("Повторить правку", Res.drawable.image_editor_redo, { onEdit(history.redo()) }, enabled = history.canRedo)
                if (mode != PlantUmlView.Source) {
                    ImageEditorIconButton("Уменьшить", Res.drawable.attachment_viewer_zoom_out, { viewport = viewport.zoomAround(0.8f, Offset.Zero) })
                    AuroraText("${(viewport.zoom * 100).roundToInt()}%", small = true)
                    ImageEditorIconButton("Увеличить", Res.drawable.attachment_viewer_zoom_in, { viewport = viewport.zoomAround(1.25f, Offset.Zero) })
                    ImageEditorIconButton("Уместить диаграмму", Res.drawable.attachment_viewer_center, {
                        viewport = ImageEditorViewport(fitUpscale = true)
                    })
                }
                AuroraText("${value.text.count { it == '\n' } + 1} строк · ${value.text.length} симв.", small = true, color = Colors.DesktopWorkMuted)
            }
        }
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
    AuroraControl(
        onClick, if (active == null) Modifier else Modifier.semantics { selected = active },
        label = label, round = false, enabled = enabled,
        background = if (active == true) Colors.NavigationHover else Colors.ViewerSurface, hoverBackground = Colors.WorkHover,
    ) { AuroraText(label, color = if (enabled) Colors.DesktopInk else Colors.DesktopWorkMuted, small = true) }
}

@Composable
private fun PlantUmlDivider() {
    Box(Modifier.fillMaxWidth().height(Layout.Stroke).background(Colors.Line))
}

@Composable
private fun PlantUmlSource(value: TextFieldValue, onEdit: (TextFieldValue) -> Unit, modifier: Modifier) {
    val style = HbTypography.Code.copy(color = Colors.DesktopInk, fontFamily = auroraCodeFontFamily())
    BasicTextField(
        value, onValueChange = onEdit,
        modifier = modifier.fillMaxSize().background(Editor.SourceSurface)
            .semantics { contentDescription = "Исходник PlantUML" }
            .padding(
                start = Editor.SourceStartInset, end = Editor.SourceEndInset,
                top = Editor.SourceTopInset, bottom = Editor.SourceBottomInset,
            ),
        textStyle = style,
        cursorBrush = SolidColor(Colors.DesktopInk),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize()) {
                if (value.text.isEmpty()) BasicText("@startuml", style = style.copy(color = Editor.PlaceholderInk))
                inner()
            }
        },
    )
}
