package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerAction as Action
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.MarkdownViewerState.Mode
import io.github.aequicor.heartbeat.navigation.compose.ComposeWindowOverlay
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.MarkdownLayout as Doc
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraMarkdownViewer(
    state: MarkdownViewerState,
    previews: AuroraDiagramPreviews,
    touch: Boolean,
    onAction: (Action) -> Unit,
) {
    val holder = rememberSaveableStateHolder()
    val level = state.current
    val documentLevel = state.levels.last { it.file.isMarkdown }
    val paneLayouts = state.levels.filter { it.file.isMarkdown }.associate { item ->
        item.id to key(item.id) { remember { MarkdownPaneLayout() } }
    }
    val previous = remember { mutableStateOf(state.levels) }
    var restored by remember { mutableStateOf<Pair<String, String>?>(null) }
    val removed = previous.value.drop(state.levels.size)
    val restoreOpener = removed.firstOrNull()?.openedBy ?: restored?.takeIf { it.first == level.id }?.second
    SideEffect {
        if (removed.isNotEmpty()) {
            restored = removed.first().openedBy?.let { level.id to it }
            removed.forEach { holder.removeState(it.id) }
        }
        previous.value = state.levels
    }
    ComposeWindowOverlay {
        if (documentLevel.id == level.id) {
            AttachmentOverlayBackHandler { onAction(Action.CloseTop(level.id)) }
        }
        Box(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent() }
        }) {
            holder.SaveableStateProvider(documentLevel.id) {
                CompositionLocalProvider(LocalDiagramPreviews provides previews) {
                    MarkdownDocumentWindow(
                        documentLevel, documentLevel.document, paneLayouts.getValue(documentLevel.id), touch,
                        restoreOpener.takeIf { documentLevel.id == level.id },
                        onRestored = { restored = null }, onAction = onAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkdownDocumentWindow(
    level: MarkdownViewerState.Level,
    document: MarkdownViewerState.Document?,
    paneLayout: MarkdownPaneLayout,
    touch: Boolean,
    restoreOpener: String?,
    onRestored: () -> Unit,
    onAction: (Action) -> Unit,
) {
    val workspaceInk = Colors.current
    val focus = remember { FocusRequester() }
    val close = { onAction(Action.CloseTop(level.id)) }
    LaunchedEffect(level.id) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().focusRequester(focus).onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown || it.key != Key.Escape) false
            else { close(); true }
        }.focusable().background(workspaceInk.ViewerSurface),
    ) {
        MarkdownViewerToolbar(level, onAction)
        if (document == null) {
            KitText("Не удалось прочитать исходник Markdown", Modifier.padding(Doc.PageInset),
                style = HbTypography.Label.copy(color = workspaceInk.Error))
        } else {
            val splitFocus = remember { FocusRequester() }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val windowWidth = maxWidth
                val columnWidth = paneLayout.columnWidth.dp
                    .coerceAtMost((windowWidth - Doc.MarginMin).coerceAtLeast(Doc.ColumnMin))
                val fraction = paneLayout.sourceFraction
                val sourceWidth = windowWidth * fraction
                val view: @Composable (Dp) -> Unit = { paneWidth ->
                    MarkdownViewerPreview(document, level.id, paneLayout.previewScroll, paneWidth, touch,
                        restoreOpener, onRestored, onAction)
                }
                val source: @Composable (Dp, Boolean) -> Unit = { paneWidth, showScrollbar ->
                    MarkdownSourcePane(
                        document.text, paneLayout.sourceScroll, paneWidth, showScrollbar, restoreOpener == null,
                        splitFocus.takeIf { document.mode == Mode.Split },
                    ) {
                        onAction(Action.Edit(level.id, it))
                    }
                }
                when (document.mode) {
                    Mode.Preview -> view(columnWidth)
                    Mode.Source -> source(columnWidth, true)
                    Mode.Split -> {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.width(sourceWidth).fillMaxHeight()) { source(sourceWidth, false) }
                            Box(Modifier.weight(1f).fillMaxHeight()) { view(windowWidth - sourceWidth) }
                        }
                        MarkdownSplitHandle(
                            fraction, windowWidth, { paneLayout.sourceFraction = it.coerceIn(.25f, .75f) },
                            modifier = Modifier
                                .padding(start = (sourceWidth - Doc.SplitOffset).coerceAtLeast(Dp.Hairline))
                                .width(Doc.SplitTarget).fillMaxHeight().focusRequester(splitFocus),
                        )
                    }
                }
                if (document.mode != Mode.Split && windowWidth > Doc.ResizeBreakpoint) {
                    val inset = ((windowWidth - columnWidth) / 2).coerceAtLeast(Dp.Hairline)
                    val widthChange: (Dp) -> Unit = { paneLayout.columnWidth = it.value.coerceIn(340f, windowWidth.value) }
                    AuroraResizeHandle(columnWidth, -1, widthChange,
                        { paneLayout.columnWidth = 780f }, PaddingValues(Dp.Hairline),
                        Modifier.align(Alignment.CenterStart)
                            .padding(start = (inset - Doc.HandleOffset).coerceAtLeast(Dp.Hairline)))
                    AuroraResizeHandle(columnWidth, 1, widthChange,
                        { paneLayout.columnWidth = 780f }, PaddingValues(Dp.Hairline),
                        Modifier.align(Alignment.CenterEnd)
                            .padding(end = (inset - Doc.HandleOffset).coerceAtLeast(Dp.Hairline)))
                }
            }
        }
    }
    document?.copy?.let { MarkdownCopyDialog(level.id, it, document.writing, onAction) }
}

@Composable
private fun MarkdownSplitHandle(
    fraction: Float,
    windowWidth: Dp,
    onResize: (Float) -> Unit,
    modifier: Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val density = LocalDensity.current
    val currentFraction by rememberUpdatedState(fraction)
    val resize by rememberUpdatedState(onResize)
    val widthPixels = with(density) { windowWidth.toPx().coerceAtLeast(1f) }
    val step = Layout.ReadingWidthStep / windowWidth
    var focused by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    Box(
        modifier.auroraHorizontalResizeCursor()
            .semantics {
                contentDescription = "Ширина исходника и предпросмотра"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0.25f..0.75f)
                setProgress { resize(it); true }
            }
            .draggable(
                rememberDraggableState { delta ->
                    dragFraction = (dragFraction + delta / widthPixels).coerceIn(.25f, .75f)
                    resize(dragFraction)
                },
                orientation = Orientation.Horizontal,
                onDragStarted = { dragFraction = currentFraction },
            )
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> resize(currentFraction - step)
                    Key.DirectionRight -> resize(currentFraction + step)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.width(Layout.ResizeMarkWidth).height(Layout.ResizeMarkHeight).background(
                if (focused) HbTheme.colors.focus else workspaceInk.ViewerCloseInk.copy(alpha = .65f),
                workspaceShapes.rounded(Doc.HandleRadius),
            ),
        )
    }
}

@Composable
private fun MarkdownSourcePane(
    text: String,
    scroll: ScrollState,
    columnWidth: Dp,
    showScrollbar: Boolean,
    autoFocus: Boolean,
    splitFocus: FocusRequester?,
    onEdit: (String) -> Unit,
) {
    val workspaceInk = Colors.current
    val focusManager = LocalFocusManager.current
    Box(Modifier.fillMaxSize().background(workspaceInk.ViewerLineNumbers)) {
        Box(Modifier.fillMaxWidth().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
            val style = HbTypography.Code.copy(fontSize = Doc.SourceSize,
                lineHeight = Doc.SourceLine, color = workspaceInk.DesktopInk)
            var measuredLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
            val starts = remember(text) { buildList {
                add(0)
                text.forEachIndexed { index, char -> if (char == '\n') add(index + 1) }
            } }
            val sourceFocus = remember { FocusRequester() }
            val measureNumber = rememberTextMeasurer()
            val numberStyle = style.copy(color = workspaceInk.DesktopWorkMuted.copy(alpha = .65f),
                fontSize = Doc.NumberSize)
            LaunchedEffect(sourceFocus) {
                if (autoFocus) sourceFocus.requestFocus()
            }
            Box(Modifier.width(columnWidth).padding(start = Doc.SourceInset,
                top = Doc.SourceTop, end = Layout.ControlGap, bottom = Doc.PageInset)) {
                AuroraEditor(
                    value = text,
                    onValueChange = onEdit,
                    modifier = Modifier.fillMaxWidth().padding(start = Doc.GutterWidth).focusRequester(sourceFocus)
                        .focusProperties { if (splitFocus != null) next = splitFocus }
                        .onPreviewKeyEvent { event ->
                            if (splitFocus == null || event.key != Key.Tab || event.type != KeyEventType.KeyDown) {
                                false
                            } else {
                                focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                                true
                            }
                        },
                    textStyle = style,
                    visualTransformation = remember(workspaceInk.Primary) {
                        markdownSourceColors(workspaceInk.Primary)
                    },
                    cursorBrush = SolidColor(workspaceInk.DesktopInk),
                    onTextLayout = { measuredLayout = it },
                )
                Canvas(Modifier.matchParentSize()) {
                    val positions = measuredLayout?.takeIf { it.layoutInput.text.text == text } ?: return@Canvas
                    val scrollTop = (scroll.value - Doc.SourceTop.toPx()).coerceAtLeast(0f)
                    val visibleStart = positions.getLineForVerticalPosition(scrollTop)
                    val visibleEnd = positions.getLineForVerticalPosition(scrollTop + scroll.viewportSize)
                    for (line in visibleStart..visibleEnd) {
                        val index = starts.binarySearch(positions.getLineStart(line))
                        if (index < 0) continue
                        val number = measureNumber.measure((index + 1).toString(), style = numberStyle)
                        val x = (Doc.NumberEnd.toPx() - number.size.width).coerceAtLeast(0f)
                        drawText(number, topLeft = Offset(x, positions.getLineTop(line)))
                    }
                }
            }
        }
        if (showScrollbar) MarkdownViewerScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

private val MarkdownBlockMarker = Regex("^ {0,3}(?:#{1,6}(?=[ \\t]|$)|```|~~~)")

private fun markdownSourceColors(color: Color) = VisualTransformation { text ->
    val styled = buildAnnotatedString {
        append(text)
        var start = 0
        text.text.splitToSequence('\n').forEach { line ->
            if (MarkdownBlockMarker.containsMatchIn(line)) {
                addStyle(SpanStyle(color = color), start, start + line.length)
            }
            start += line.length + 1
        }
    }
    TransformedText(styled, OffsetMapping.Identity)
}

@Composable
internal fun MarkdownViewerScrollbar(scroll: ScrollState, modifier: Modifier = Modifier) {
    val workspaceInk = Colors.current
    val scope = rememberCoroutineScope()
    val color = workspaceInk.ViewerCloseInk.copy(alpha = .42f)
    var target by remember { mutableFloatStateOf(0f) }
    Canvas(modifier.width(Doc.ScrollTarget).fillMaxHeight().padding(vertical = Layout.Stroke).draggable(
        state = rememberDraggableState { delta ->
            val viewport = scroll.viewportSize.toFloat().coerceAtLeast(1f)
            target = (target + delta * (viewport + scroll.maxValue.toFloat()) / viewport)
                .coerceIn(0f, scroll.maxValue.toFloat())
            scope.launch { scroll.scrollTo(target.roundToInt()) }
        },
        orientation = Orientation.Vertical,
        onDragStarted = { target = scroll.value.toFloat() },
    )) {
        val viewport = scroll.viewportSize
        val maxScroll = scroll.maxValue
        if (maxScroll <= 0 || maxScroll == Int.MAX_VALUE || viewport <= 0) return@Canvas
        val height = size.height * viewport / (viewport + maxScroll.toFloat())
        val top = (size.height - height) * scroll.value / maxScroll
        val width = Doc.ScrollWidth.toPx()
        drawRoundRect(color, Offset((size.width - width) / 2f, top),
            Size(width, height), CornerRadius(Doc.HandleRadius.toPx()))
    }
}
