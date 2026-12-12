package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraHtmlViewer as Html
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraImageEditor as Editor
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioAction
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditAnnotation
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorColorSelect
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorIconButton
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorSelect
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.drawAnnotation
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.withLongSide
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_brush
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_mark
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_redo
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_save
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_shapes
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_text
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.image_editor_undo
import kotlin.io.encoding.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun HtmlMarkupToolbar(editor: HtmlMarkupEditor) {
    Row(
        Modifier.widthIn(max = Html.ToolbarMaxWidth).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        HtmlMarkupMode.entries.forEach { mode ->
            val glyph = when (mode) {
                HtmlMarkupMode.View -> null
                HtmlMarkupMode.Markers -> Res.drawable.image_editor_mark
                HtmlMarkupMode.Brush -> Res.drawable.image_editor_brush
                HtmlMarkupMode.Shapes -> Res.drawable.image_editor_shapes
                HtmlMarkupMode.Text -> Res.drawable.image_editor_text
            }
            val selected = editor.mode == mode
            AuroraControl(
                { editor.select(mode) }, Modifier.semantics { this.selected = selected },
                enabled = !editor.saving, round = false,
                background = if (selected) Editor.ToolMenuSelection else Colors.ViewerSurface,
                hoverBackground = Colors.WorkHover,
            ) {
                glyph?.let { Image(painterResource(it), null, Modifier.padding(end = Layout.SmallGap)) }
                AuroraText(mode.label, small = true)
            }
        }
    }
}

@Composable
internal fun HtmlMarkupSave(editor: HtmlMarkupEditor, canSave: Boolean, onSave: () -> Unit) {
    val enabled = canSave && !editor.saving && (editor.draft.strokes.isNotEmpty() || editor.draft.marks.isNotEmpty())
    HbTooltip("Сохранить разметку") {
        AuroraControl(
            onSave, label = "Сохранить разметку", enabled = enabled, round = false,
            background = if (enabled) Colors.Primary else Colors.Canvas,
        ) {
            Image(
                painterResource(Res.drawable.image_editor_save), null,
                colorFilter = ColorFilter.tint(if (enabled) Colors.DesktopOnPrimaryAction else Colors.Muted),
            )
        }
    }
}

@Composable
internal fun HtmlMarkupFooter(editor: HtmlMarkupEditor) {
    if (editor.mode != HtmlMarkupMode.Brush && editor.mode != HtmlMarkupMode.Shapes && editor.mode != HtmlMarkupMode.Text) return
    val settings = editor.settings
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Layout.ContentInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        ImageEditorIconButton(
            "Отменить правку", Res.drawable.image_editor_undo, editor.draft::undo,
            enabled = editor.draft.strokes.isNotEmpty(),
        )
        ImageEditorIconButton(
            "Повторить правку", Res.drawable.image_editor_redo, editor.draft::redo,
            enabled = editor.draft.undone.isNotEmpty(),
        )
        AuroraText(editor.mode.label, small = true)
        when (editor.mode) {
            HtmlMarkupMode.Brush -> {
                ImageEditorColorSelect("Цвет", settings.brushColor, { color ->
                    if (color != null) editor.settings = settings.copy(brushColor = color)
                })
                ImageEditorSelect("Толщина", settings.brushWidth, listOf(1, 2, 4, 8, 12), { "$it px" },
                    { editor.settings = settings.copy(brushWidth = it) }, Editor.ToolSettingThicknessWidth)
            }
            HtmlMarkupMode.Shapes -> {
                ImageEditorSelect("Фигура", settings.shape, ImageEditAnnotation.Shape.Kind.entries,
                    { it.label }, { editor.settings = settings.copy(shape = it) }, Editor.ToolSettingShapeWidth)
                ImageEditorColorSelect("Цвет", settings.shapeColor, { color ->
                    if (color != null) editor.settings = settings.copy(shapeColor = color)
                })
            }
            HtmlMarkupMode.Text -> {
                ImageEditorColorSelect("Цвет", settings.textColor, { color ->
                    if (color != null) editor.settings = settings.copy(textColor = color)
                })
                ImageEditorSelect("Размер", settings.textSize, listOf(12, 16, 20, 24, 32, 48), { "$it px" },
                    { editor.settings = settings.copy(textSize = it) }, Editor.ToolSettingSizeWidth)
            }
            else -> Unit
        }
    }
}

@Composable
internal fun BoxScope.HtmlMarkupOverlay(editor: HtmlMarkupEditor) {
    val density = LocalDensity.current
    val pageScale = LocalHtmlPageZoom.current
    val measurer = rememberTextMeasurer()
    val accent = Colors.DesktopPrimaryAction
    val labelStyle = HbTypography.Label
    var pending by remember(editor.mode) { mutableStateOf<ImageEditAnnotation?>(null) }
    var textAt by remember(editor.mode) { mutableStateOf<Offset?>(null) }
    val mode = editor.mode
    val selectors = (editor.choices.map(HtmlMarkupTarget::selector) + listOfNotNull(editor.focus?.selector) +
        editor.draft.marks.map { it.target.selector }).distinct()
    LaunchedEffect(editor, selectors) {
        while (selectors.isNotEmpty()) {
            editor.browser.resolve(selectors)
            delay(250)
        }
    }
    val input = when (mode) {
        HtmlMarkupMode.View -> Modifier
        HtmlMarkupMode.Markers -> Modifier.pointerInput(editor, density.density, pageScale) {
            detectTapGestures { editor.browser.pick(it / (density.density * pageScale)) }
        }
        HtmlMarkupMode.Text -> Modifier.pointerInput(editor, pageScale) {
            detectTapGestures { textAt = it / pageScale }
        }
        HtmlMarkupMode.Brush, HtmlMarkupMode.Shapes -> Modifier.pointerInput(editor, mode, pageScale) {
            val points = mutableListOf<Offset>()
            fun annotation() =
                if (mode == HtmlMarkupMode.Brush) editor.settings.brush(points.toList())
                else editor.settings.shape(points.first(), points.last())

            detectDragGestures(
                onDragStart = { points.clear(); points += it / pageScale; pending = annotation() },
                onDragEnd = {
                    if (points.isNotEmpty()) editor.draft.add(annotation())
                    pending = null
                },
                onDragCancel = { pending = null },
                onDrag = { change, _ ->
                    change.consume()
                    points += change.position / pageScale
                    pending = annotation()
                },
            )
        }
    }
    Canvas(Modifier.matchParentSize().then(input)) {
        scale(pageScale, pageScale, Offset.Zero) {
            editor.draft.strokes.forEach { drawAnnotation(it) }
            pending?.let { drawAnnotation(it) }
        }
        if (mode == HtmlMarkupMode.Markers) {
            editor.focus?.let { focus -> editor.bounds[focus.selector]?.bounds }?.let { rect ->
                val pixelsPerCssPixel = density.density * pageScale
                drawRect(accent, rect.topLeft * pixelsPerCssPixel,
                    rect.size * pixelsPerCssPixel, style = Stroke(Layout.FrameStroke.toPx()))
            }
            editor.draft.marks.forEach { note ->
                val target = editor.bounds[note.target.selector] ?: return@forEach
                val label = measurer.measure(AnnotatedString(note.number.toString()), labelStyle)
                drawMarkupBadge(target, label, accent, pageScale)
            }
        }
    }
    if (mode == HtmlMarkupMode.Markers) HtmlMarkupPanel(editor)
    textAt?.let { at ->
        val font = editor.settings.font.fontFamily()
        HtmlMarkupCard("Текст") {
            val settings = editor.settings
            val style = labelStyle.copy(
                color = settings.textColor.color, fontFamily = font, fontSize = settings.textSize.sp,
            )
            HtmlMarkupInput(
                "Подпись", onCancel = { textAt = null },
                onSave = { value ->
                    editor.draft.add(ImageEditAnnotation.Label(at, measurer.measure(AnnotatedString(value), style)))
                    textAt = null
                },
            )
        }
    }
    val status = editor.status
    if (status != null) {
        Box(
            Modifier.align(Alignment.TopCenter).padding(Layout.Space)
                .background(Colors.ViewerSurface, RoundedCornerShape(Layout.SmallRadius))
                .border(Layout.Stroke, Colors.Line, RoundedCornerShape(Layout.SmallRadius)).padding(Layout.Space),
        ) { AuroraText(status, small = true) }
    }
}

@Composable
private fun BoxScope.HtmlMarkupPanel(editor: HtmlMarkupEditor) {
    val target = editor.editing
    when {
        target != null -> keyForHtmlMarkup(target.selector) {
            HtmlMarkupCard("Новый маркер") {
                AuroraText(target.label, small = true, color = Colors.Muted)
                HtmlMarkupInput("Комментарий", onCancel = editor::dismissPick, onSave = {
                    editor.draft.saveMark(target, it)
                    editor.dismissPick()
                })
            }
        }
        editor.choices.isNotEmpty() -> HtmlMarkupCard("Элементы в точке") {
            AuroraText("От верхнего к нижнему", small = true, color = Colors.Muted)
            Column(Modifier.heightIn(max = Html.MarkListHeight).verticalScroll(rememberScrollState())) {
                editor.choices.forEach { choice ->
                    AuroraControl(
                        { editor.choose(choice) },
                        Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) editor.focus = choice }
                            .pointerInput(choice) {
                                awaitPointerEventScope {
                                    while (true) if (awaitPointerEvent().type == PointerEventType.Enter) editor.focus = choice
                                }
                            },
                        round = false,
                        background = if (editor.focus?.selector == choice.selector) Editor.ToolMenuSelection else Colors.ViewerSurface,
                    ) { AuroraText(choice.label, small = true) }
                }
            }
            AuroraControl(editor::dismissPick, round = false) { AuroraText("Отмена", small = true) }
        }
        editor.draft.marks.isNotEmpty() -> HtmlMarkupCard("Черновик версии") {
            Column(Modifier.heightIn(max = Html.MarkListHeight).verticalScroll(rememberScrollState())) {
                editor.draft.marks.forEach { note ->
                    Row(Modifier.fillMaxWidth().padding(vertical = Layout.SmallGap),
                        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                        Column(Modifier.weight(1f)) {
                            AuroraText("${note.number}. ${note.target.label}", small = true)
                            AuroraText(note.comment, small = true, color = Colors.Muted)
                        }
                        AuroraControl({ editor.draft.removeMark(note.number) }, round = false) {
                            AuroraText("Удалить", small = true)
                        }
                    }
                }
            }
        }
        else -> HtmlMarkupCard("Выберите элемент") {
            AuroraText("Нажмите на нужное место в макете.", small = true, color = Colors.Muted)
        }
    }
}

@Composable
private fun keyForHtmlMarkup(selector: String, content: @Composable () -> Unit) =
    androidx.compose.runtime.key(selector) { content() }

@Composable
private fun BoxScope.HtmlMarkupCard(title: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(Html.PanelRadius)
    Column(
        Modifier.align(Alignment.TopEnd).padding(Layout.ContentInset).widthIn(max = Html.PanelWidth)
            .background(Colors.ViewerSurface, shape).border(Layout.Stroke, Colors.Line, shape)
            .padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        AuroraText(title)
        content()
    }
}

@Composable
private fun HtmlMarkupInput(label: String, onCancel: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf("") }
    AuroraText(label, small = true)
    BasicTextField(
        value, { value = it.take(2_000) },
        Modifier.fillMaxWidth().heightIn(min = Html.CommentHeight)
            .border(Layout.Stroke, Colors.Line, RoundedCornerShape(Layout.SmallRadius))
            .padding(Layout.Space),
        textStyle = HbTypography.Label.copy(color = Colors.Ink),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        AuroraControl(onCancel, round = false) { AuroraText("Отмена", small = true) }
        AuroraControl({ onSave(value.trim()) }, enabled = value.isNotBlank(), round = false, background = Colors.Primary) {
            AuroraText("Сохранить", small = true, color = Colors.DesktopOnPrimaryAction)
        }
    }
}

private fun DrawScope.drawMarkupBadge(
    target: HtmlMarkupTarget,
    label: androidx.compose.ui.text.TextLayoutResult,
    accent: Color,
    pageScale: Float,
) {
    val diameter = maxOf(Html.MarkDiameter.toPx(),
        maxOf(label.size.width, label.size.height) + Layout.ControlGap.toPx())
    val radius = diameter / 2f
    val center = Offset(
        (target.right * density * pageScale + radius / 2f).coerceIn(radius, (size.width - radius).coerceAtLeast(radius)),
        (target.top * density * pageScale + radius).coerceIn(radius, (size.height - radius).coerceAtLeast(radius)),
    )
    drawCircle(accent, radius, center)
    drawText(label, color = Colors.DesktopOnPrimaryAction,
        topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f))
}

@Composable
internal fun rememberHtmlMarkupSave(
    file: File,
    sessionId: String?,
    editor: HtmlMarkupEditor,
    onAction: (AiStudioAction) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val importSource = attachmentImageEditSource()
    LaunchedEffect(editor.status) {
        if (editor.status != null) {
            delay(3_000)
            editor.status = null
        }
    }
    return save@{
        if (sessionId == null || editor.saving) return@save
        if (editor.draft.strokes.isEmpty() && editor.draft.marks.isEmpty()) return@save
        editor.saving = true
        scope.launch {
            try {
                val notes = editor.draft.marks.map { note ->
                    AiStudioAction.SaveHtmlMarkup.Marker(note.number, note.target.selector, note.comment)
                }
                val strokes = editor.draft.strokes
                val png = if (strokes.isEmpty()) null else {
                    val original = checkNotNull(editor.browser.capture?.invoke())
                    check(original.width > 1 && original.height > 1)
                    val size = checkNotNull(editor.viewport)
                    val pageScale = editor.pageScale
                    val (bytes, thumbnail) = withContext(Dispatchers.Default) {
                        val rendered = renderHtmlMarkup(original, strokes, size, pageScale)
                        val preview = renderHtmlMarkup(original, strokes, size.withLongSide(192), pageScale)
                        rendered.encodeAttachmentPng() to Base64.encode(preview.encodeAttachmentPng())
                    }
                    AiStudioAction.SaveHtmlMarkup.Png(importSource(bytes), thumbnail)
                }
                val done = CompletableDeferred<Boolean>(coroutineContext[kotlinx.coroutines.Job])
                onAction(AiStudioAction.SaveHtmlMarkup(sessionId, file.openId, notes, png, done))
                editor.status = when {
                    !done.await() -> "Не удалось сохранить разметку"
                    png != null -> "Изображение сохранено"
                    else -> "Маркеры сохранены"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                editor.status = "Не удалось сохранить разметку"
            } finally {
                editor.saving = false
            }
        }
    }
}
