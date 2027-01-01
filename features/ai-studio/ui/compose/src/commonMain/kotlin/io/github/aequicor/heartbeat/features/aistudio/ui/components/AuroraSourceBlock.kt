@file:Suppress("MagicNumber", "DEPRECATION")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.draggable2D
import androidx.compose.foundation.gestures.rememberDraggable2DState
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyBlock
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyCodeKind
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyDiagramKind
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private class BlockView(source: Boolean = false, wrapped: Boolean = false, full: Boolean = false, scale: Float = 1f) {
    var sourceMode by mutableStateOf(source)
    var wrap by mutableStateOf(wrapped)
    var expanded by mutableStateOf(full)
    var zoom by mutableFloatStateOf(scale)
    var pan by mutableStateOf(Offset.Zero)
    var panGeneration by mutableIntStateOf(0)
    var retry by mutableIntStateOf(0)
    var copied by mutableIntStateOf(0)
    var restoreFocus by mutableStateOf(false)
    val opener = FocusRequester()
    val returningToOpener get() = !expanded && restoreFocus

    fun close() {
        restoreFocus = true
        expanded = false
    }

    fun scaleBy(factor: Float) {
        zoom = (zoom * factor).coerceIn(.25f, 4f)
    }

    fun scaleAt(factor: Float, anchor: Offset) {
        val previous = zoom
        scaleBy(factor)
        pan = anchor + (pan - anchor) * (zoom / previous)
    }

    fun center() {
        zoom = 1f
        pan = Offset.Zero
        panGeneration++
    }

    companion object {
        val Saver = listSaver<BlockView, Any>(
            save = { listOf(it.sourceMode, it.wrap, it.expanded, it.zoom) },
            restore = { BlockView(it[0] as Boolean, it[1] as Boolean, it[2] as Boolean, it[3] as Float) },
        )
    }
}

private class BlockSource(val code: ReplyBlock.Code?, val diagram: ReplyBlock.Diagram?, codeHeading: String?) {
    val text = code?.source ?: requireNotNull(diagram).source
    val hasContent = if (diagram == null) text.isNotEmpty() else text.isNotBlank()
    val format = when (diagram?.kind) {
        ReplyDiagramKind.Mermaid -> "Mermaid"
        ReplyDiagramKind.PlantUml -> "PlantUML"
        null -> codeHeading ?: code?.language ?: "Код"
    }
}

private class Preview(
    val bitmap: ImageBitmap? = null,
    val failed: Boolean = false,
    val size: Size? = null,
    val error: String? = null,
) {
    fun unavailable(source: BlockSource, streaming: Boolean) = failed || (!streaming && source.diagram?.closed == false)
}

private val NoPreview = Preview()

internal fun ReplyDiagramKind.previewFormat(): String = when (this) {
    ReplyDiagramKind.Mermaid -> "Mermaid"
    ReplyDiagramKind.PlantUml -> "PlantUML"
}

@Composable
private fun diagramPreview(source: BlockSource, view: BlockView, previewOnly: Boolean, cache: AuroraDiagramPreviews): Preview {
    val diagram = source.diagram ?: return NoPreview
    val complete = diagram.takeIf { it.closed && source.hasContent }?.source
    if (previewOnly) return cachedPreview(cache, source, complete)
    val density = LocalDensity.current.density
    // Render at >= 2x the device density so the raster stays crisp on high-DPI screens; the bitmap is
    // shown at its logical size (base / 2), so a fixed 2x softens the image whenever density > 1.
    val pixelScale = if (view.expanded) ceil(view.zoom * density).coerceIn(2f, 8f)
    else ceil(2f * density).coerceIn(2f, 8f)
    var result by remember(complete, source.format) { mutableStateOf(Preview()) }
    LaunchedEffect(complete, source.format, view.retry, pixelScale) {
        if (complete == null) return@LaunchedEffect
        if (result.failed) result = Preview()
        try {
            val base = cache.preview(source.format, complete)
            if (result.bitmap == null) result = Preview(base.bitmap, size = base.logicalSize)
            if (pixelScale > 2f) {
                // Coalesce rapid zoom steps before starting the browser's raster job.
                delay(DiagramQualityDelayMs)
                val hi = cache.preview(source.format, complete, pixelScale)
                result = Preview(hi.bitmap, size = hi.logicalSize)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (result.bitmap == null) result = Preview(failed = true, error = failure.message)
        }
    }
    return result
}

/** Overlay windows only display previews the main window rendered; they never start a browser job. */
@Composable
private fun cachedPreview(cache: AuroraDiagramPreviews, source: BlockSource, complete: String?): Preview {
    var result by remember(complete, source.format) { mutableStateOf(Preview()) }
    val requested by cache.viewerPixelScale.collectAsState()
    val scale = if (requested > 0f) requested else DefaultViewerDiagramScale
    LaunchedEffect(complete, source.format, scale) {
        if (complete == null) return@LaunchedEffect
        var waited = 0L
        while (waited < DiagramOverlayWaitMs) {
            val rendered = cache.peek(source.format, complete, scale)
            if (rendered != null) {
                result = Preview(rendered.bitmap, size = rendered.logicalSize)
                return@LaunchedEffect
            }
            // While the main window re-renders at a new scale the previous raster stays on screen,
            // so a zoom step never blanks the viewport. Only a first frame with nothing to show fails.
            if (result.bitmap == null) cache.lastFailure?.let { reason ->
                result = Preview(failed = true, error = reason)
                return@LaunchedEffect
            }
            delay(DiagramOverlayPollMs)
            waited += DiagramOverlayPollMs
        }
        if (result.bitmap == null)
            result = Preview(failed = true, error = "рендер главного окна не завершился за ${DiagramOverlayWaitMs / 1000} с")
    }
    return result
}

private const val DiagramOverlayWaitMs = 120_000L
private const val DiagramOverlayPollMs = 150L

@Composable
@Suppress("InjectDispatcher") // The visible source block owns this background preparation.
private fun preparedSource(source: BlockSource, show: Boolean): AuroraPreparedCode? {
    val colors = Colors.current
    var prepared by remember(colors) { mutableStateOf<AuroraPreparedCode?>(null) }
    LaunchedEffect(if (show) source.text else null, show, colors) {
        if (show) {
            val previous = prepared
            prepared = withContext(Dispatchers.Default) {
                prepareAuroraCode(source.text, source.code?.lines, previous, colors)
            }
        }
    }
    return prepared
}

private const val DiagramQualityDelayMs = 150L

/** Raster scale for the previewer's first frame, before its viewport has been measured. */
internal const val DefaultViewerDiagramScale = 2f

@Composable
internal fun AuroraSourceBlock(
    block: ReplyBlock, touch: Boolean, streaming: Boolean, preparedCode: AuroraPreparedCode? = null,
    previewOnly: Boolean = false, showToolbar: Boolean = true, fillViewport: Boolean = false,
    modifier: Modifier = Modifier,
    expandButtonModifier: Modifier = Modifier,
    toolbarActions: @Composable () -> Unit = {},
    codeHeading: String? = null,
    fullWidth: Boolean = false,
    onExpand: (() -> Unit)? = null,
) {
    val workspaceInk = Colors.current
    val source = BlockSource(block as? ReplyBlock.Code, block as? ReplyBlock.Diagram, codeHeading)
    val view = rememberSaveable(saver = BlockView.Saver) { BlockView() }
    val cache = LocalDiagramPreviews.current ?: remember { AuroraDiagramPreviews() }
    val preview = diagramPreview(source, view, previewOnly, cache)
    val prepared = preparedCode ?: preparedSource(source, source.code != null || view.sourceMode)
    val sourceX = rememberScrollState()
    val sourceY = rememberLazyListState()
    val openedStreaming = rememberSaveable { streaming }
    val imageScroll = if (source.diagram != null) rememberScrollState() to rememberScrollState() else null
    var inlineHeight by remember { mutableIntStateOf(0) }
    val body: @Composable () -> Unit = {
        SourceBlockLayout(
            source, view, preview, touch, { inlineHeight = it }, showToolbar,
            if (view.expanded) Modifier else modifier, expandButtonModifier, toolbarActions, onExpand, fullWidth,
        ) {
            when {
                view.sourceMode || source.code != null -> prepared?.let {
                    AuroraCodeViewport(it, view.wrap, touch, view.expanded, sourceX, sourceY, openedStreaming)
                }
                !source.hasContent -> AuroraText("Нет данных для диаграммы", small = true)
                preview.unavailable(source, streaming) ->
                    AuroraText(
                        "Не удалось отобразить диаграмму" + (preview.error?.let { ": $it" } ?: ""),
                        small = true, color = workspaceInk.Error,
                    )
                preview.bitmap != null -> AuroraDiagramImage(
                    preview.bitmap, requireNotNull(preview.size), source.format, view,
                    requireNotNull(imageScroll).first, imageScroll.second, touch,
                )
                else -> AuroraText("Подготавливаю диаграмму…", small = true)
            }
        }
    }
    if (view.returningToOpener) SideEffect(view.opener) {
        view.opener.requestFocus()
        view.restoreFocus = false
    }
    when {
        fillViewport && source.diagram != null -> DiagramFillViewport(source, preview, view, cache, touch, modifier)
        view.expanded -> {
            Spacer(modifier.fillMaxWidth().height(with(LocalDensity.current) { inlineHeight.toDp() }))
            AuroraPanelDialog(view::close) { SelectionContainer { body() } }
        }
        else -> body()
    }
}

/** Full-area, zoomable diagram for the attachment previewer (no message chrome, no dialog). */
@Composable
private fun DiagramFillViewport(
    source: BlockSource, preview: Preview, view: BlockView, cache: AuroraDiagramPreviews, touch: Boolean,
    modifier: Modifier,
) {
    val workspaceInk = Colors.current
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(source.text) { view.center() }
    val transform = rememberTransformableState { factor, delta, _ ->
        view.scaleBy(factor)
        view.pan += delta
    }
    val gestures = if (touch) Modifier.transformable(transform) else Modifier
        .draggable2D(rememberDraggable2DState { view.pan += it })
        .pointerHoverIcon(PointerIcon.Hand)
    val logical = preview.size
    // Device pixels per logical unit that make the whole diagram fit: the ratio ContentScale.Fit uses,
    // but measured in px. Under the viewer's constraints no dp arithmetic can inflate it, so the first
    // frame always shows the entire diagram.
    val fit = if (logical != null && viewport.width > 0 && viewport.height > 0)
        minOf(viewport.width / logical.width, viewport.height / logical.height) else 0f
    val display = fit * view.zoom
    LaunchedEffect(display) {
        if (display <= 0f) return@LaunchedEffect
        val required = display.coerceIn(1f, 8f)
        val current = cache.viewerPixelScale.value
        // Hysteresis plus one debounce: re-rasterize only when the requested size really moved, so a
        // wheel gesture does not queue a browser job per tick (that is what made zoom jerk).
        if (current > 0f && required / current in 0.8f..1.25f) return@LaunchedEffect
        delay(DiagramQualityDelayMs)
        cache.requestViewerPixelScale(required)
    }
    Box(
        modifier.fillMaxSize().clipToBounds().background(workspaceInk.ViewerSurface)
            .controlWheelZoom(view::scaleAt).then(gestures).onSizeChanged { viewport = it },
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = preview.bitmap
        when {
            // The raster is asked for at this exact destination size, so the draw samples ~1:1. That is
            // the whole point: minifying a fixed high-scale raster is what dropped the thin connectors.
            bitmap != null && logical != null && display > 0f -> Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = source.format },
            ) {
                val width = (logical.width * display).roundToInt().coerceAtLeast(1)
                val height = (logical.height * display).roundToInt().coerceAtLeast(1)
                drawImage(
                    bitmap,
                    dstOffset = IntOffset(
                        ((size.width - width) / 2f + view.pan.x).roundToInt(),
                        ((size.height - height) / 2f + view.pan.y).roundToInt(),
                    ),
                    dstSize = IntSize(width, height),
                    filterQuality = FilterQuality.High,
                )
            }
            preview.unavailable(source, streaming = false) ->
                AuroraText(
                    "Не удалось отобразить диаграмму" + (preview.error?.let { ": $it" } ?: ""),
                    small = true, color = workspaceInk.Error,
                )
            else -> AuroraText("Подготавливаю диаграмму…", small = true)
        }
    }
}

@Composable
private fun SourceBlockLayout(
    source: BlockSource, view: BlockView, preview: Preview, touch: Boolean,
    onInlineHeight: (Int) -> Unit, showToolbar: Boolean, modifier: Modifier,
    expandButtonModifier: Modifier, toolbarActions: @Composable () -> Unit,
    onExpand: (() -> Unit)?, fullWidth: Boolean, content: @Composable () -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val modal = view.expanded
    val surface = if (modal) {
        Modifier.fillMaxSize().background(workspaceInk.ViewerSurface).semantics { paneTitle = source.format }
            .onKeyEvent {
                val escape = it.key == Key.Escape && it.type == KeyEventType.KeyDown
                if (escape) view.close()
                escape
            }
    } else {
        val shape = if (fullWidth) RectangleShape else workspaceShapes.rounded(AuroraLayout.SmallRadius)
        val outline = currentAuroraRichInk().embeddedBlockOutline
        val border = outline?.let { Modifier.auroraEmbeddedBlockBorder(it, shape, fullWidth) } ?: Modifier
        Modifier.fillMaxWidth().onSizeChanged { onInlineHeight(it.height) }
            .clip(shape).background(workspaceInk.WorkHover).then(border)
    }
    Column(modifier.then(surface)) {
        if (showToolbar) {
            DisableSelection {
                SourceToolbar(source, view, preview, touch, expandButtonModifier, toolbarActions, onExpand)
            }
            if (source.code != null && !modal) {
                Spacer(Modifier.fillMaxWidth().height(AuroraLayout.Stroke).background(workspaceInk.WorkDivider))
            }
        }
        val body = if (modal) Modifier.weight(1f) else Modifier
        val inset = if (modal && !touch) AuroraLayout.PaneGap else AuroraLayout.ContentInset
        Box(body.fillMaxWidth().padding(
            start = inset, end = inset,
            top = if (modal) inset else AuroraLayout.Space, bottom = inset,
        ), contentAlignment = if (modal) Alignment.Center else Alignment.TopStart) { content() }
    }
}

@Composable
private fun SourceToolbar(
    source: BlockSource, view: BlockView, preview: Preview, touch: Boolean,
    expandButtonModifier: Modifier, toolbarActions: @Composable () -> Unit, onExpand: (() -> Unit)?,
) {
    val workspaceInk = Colors.current
    val edge = if (view.expanded) remember { FocusRequester() } else view.opener
    if (view.expanded) SideEffect(edge) { edge.requestFocus() }
    val height = if (view.expanded || touch) AuroraLayout.FileViewerHeader else AuroraLayout.FilePaneHeader
    val inset = if (view.expanded) AuroraLayout.PaneGap else AuroraLayout.ContentInset
    Row(
        Modifier.fillMaxWidth().background(workspaceInk.WorkHover).heightIn(min = height)
            .padding(horizontal = inset, vertical = AuroraLayout.SmallGap),
        horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KitText(source.format, Modifier.weight(1f), style = auroraTimestampStyle().copy(color =
            workspaceInk.MessageMuted),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (view.expanded && !view.sourceMode && preview.bitmap != null) {
            DiagramControls(view, touch)
        }
        SourceControls(source, view, preview, touch)
        toolbarActions()
        SourceAction(
            if (view.expanded) AuroraSourceAction.Close else AuroraSourceAction.Expand, touch,
            onClick = {
                when {
                    view.expanded -> view.close()
                    onExpand != null -> onExpand()
                    else -> {
                        if (source.diagram != null && preview.bitmap == null) view.sourceMode = true
                        view.expanded = true
                    }
                }
            },
            modifier = expandButtonModifier.focusRequester(edge), enabled = view.expanded || source.hasContent,
        )
    }
}

@Composable
private fun DiagramControls(view: BlockView, touch: Boolean) {
    SourceAction(AuroraSourceAction.Smaller, touch, { view.scaleBy(1f / 1.25f) }, enabled = view.zoom > .25f)
    if (!touch) KitText("${(view.zoom * 100).roundToInt()}%", style = auroraTimestampStyle())
    SourceAction(AuroraSourceAction.Larger, touch, { view.scaleBy(1.25f) }, enabled = view.zoom < 4f)
    SourceAction(AuroraSourceAction.Center, touch, view::center)
}

@Composable
private fun SourceControls(source: BlockSource, view: BlockView, preview: Preview, touch: Boolean) {
    val clipboard = LocalClipboardManager.current
    val richClipboard = rememberRichClipboard()
    val enabled = source.hasContent
    if (view.copied > 0) LaunchedEffect(view.copied) {
        delay(HbMotions.Default.copyFeedbackMs.toLong())
        view.copied = 0
    }
    if (source.diagram != null) SourceAction(
        if (view.sourceMode) AuroraSourceAction.Preview else AuroraSourceAction.Source,
        touch, { view.sourceMode = !view.sourceMode }, enabled = enabled,
    )
    if (view.sourceMode || source.code != null) SourceAction(
        AuroraSourceAction.Wrap, touch, { view.wrap = !view.wrap }, enabled = enabled, selected = view.wrap,
    )
    SourceAction(if (view.copied > 0) AuroraSourceAction.Copied else AuroraSourceAction.Copy, touch, onClick = {
        val copied = if (source.code != null) {
            val text = source.text.replace("\r\n", "\n").removeSuffix("\n")
            val markdown = if ('\n' in text || text.isBlank()) text.asFencedMarkdownCode(source.code.language)
            else text.asInlineMarkdownCode()
            richClipboard.copy(source.text, markdown, markdownToClipboardHtml(markdown))
        } else {
            runCatching { clipboard.setText(AnnotatedString(source.text)) }.isSuccess
        }
        if (copied) view.copied++
    }, enabled = enabled)
    if (preview.failed) SourceAction(AuroraSourceAction.Retry, touch, { view.retry++ })
}

@Composable
internal fun AuroraCodeViewport(
    code: AuroraPreparedCode, wrap: Boolean, touch: Boolean, modal: Boolean,
    horizontal: ScrollState, vertical: LazyListState, streaming: Boolean,
    decoratedViewportWidth: Dp? = null, separatorBeforeLine: Int? = null,
) {
    val workspaceInk = Colors.current
    // Keep a growing or long source individually addressable by its logical line index.
    // A wrapped row needs one item per logical line, or a folded line drifts from its number.
    val compact = if (streaming || decoratedViewportWidth != null || wrap) null else code.compact
    val rows = compact ?: code.lines
    val textStyle = HbTypography.Code.copy(color = workspaceInk.MessageInk)
    val numberStyle = textStyle.copy(color = workspaceInk.MessageMuted, textAlign = TextAlign.End)
    val measurer = rememberTextMeasurer()
    val characterWidth = remember(textStyle, measurer) { measurer.measure("0", textStyle).size.width }
    val lineCount = code.lines.size
    val numberColumn = with(LocalDensity.current) {
        codeNumberColumn(lineCount, characterWidth)
    }
    val naturalWidth = with(LocalDensity.current) {
        (code.longestLine.toLong() * characterWidth).coerceAtMost(60_000L).toInt().toDp()
    } + numberColumn
    val gutterDivider = Modifier.drawBehind {
        val stroke = AuroraLayout.Stroke.toPx().roundToInt().coerceAtLeast(1).toFloat()
        val edge = (numberColumn.toPx() - AuroraLayout.SmallGap.toPx() / 2f - stroke / 2f).roundToInt().toFloat()
        drawRect(workspaceInk.WorkDivider, Offset(edge, 0f), Size(stroke, size.height))
    }
    val foldReserve = with(LocalDensity.current) { characterWidth.toDp() * 1.5f }
    Column(Modifier.fillMaxWidth()) {
        Box(if (modal) Modifier.weight(1f, fill = false) else Modifier) {
            val canScroll = vertical.canScrollForward || vertical.canScrollBackward
            val gutter = if (canScroll) AuroraLayout.ContentInset else Dp.Hairline
            val scroll = if (wrap) Modifier else Modifier.horizontalScroll(horizontal)
            val height = if (modal) Modifier.fillMaxHeight() else
                Modifier.heightIn(max = AuroraLayout.CodeViewportHeight)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().then(height)
                    .padding(end = gutter)
                    .then(scroll).then(if (wrap) Modifier else Modifier.widthIn(min = naturalWidth)), state = vertical,
            ) {
                items(rows.size) { index ->
                    val row = if (decoratedViewportWidth != null && separatorBeforeLine == null) {
                        val kind = code.highlights?.get(index)?.highlights?.firstOrNull()?.kind
                        val surface = when (kind) {
                            ReplyCodeKind.DiffAdd -> workspaceInk.DiffAddedSurface
                            ReplyCodeKind.DiffDelete -> workspaceInk.DiffDeletedSurface
                            else -> Color.Transparent
                        }
                        val width = if (wrap) Modifier.fillMaxWidth() else Modifier.widthIn(
                            min = maxOf(decoratedViewportWidth - gutter, naturalWidth + AuroraLayout.Space * 2),
                        )
                        width.background(surface).padding(horizontal = AuroraLayout.Space)
                    } else Modifier
                    if (index == separatorBeforeLine && decoratedViewportWidth != null) {
                        Spacer(Modifier.fillMaxWidth()
                            .widthIn(min = maxOf(decoratedViewportWidth - gutter, naturalWidth))
                            .height(AuroraLayout.Stroke).background(workspaceInk.WorkDivider))
                    }
                    val firstLine = if (compact == null) index else index * CodeRowsPerItem
                    val groupSize = if (compact == null) 1 else minOf(CodeRowsPerItem, lineCount - firstLine)
                    val rowText = rows[index]
                    val foldLayout = remember(rowText) { mutableStateOf<TextLayoutResult?>(null) }
                    Row(row.then(gutterDivider)) {
                        DisableSelection {
                            KitText(
                                codeLineNumbers(firstLine, groupSize),
                                Modifier.width(numberColumn).padding(end = AuroraLayout.SmallGap),
                                style = numberStyle,
                            )
                        }
                        val codeModifier = if (wrap) {
                            Modifier.padding(end = foldReserve)
                                .codeFoldMarkers(rowText, foldLayout, characterWidth.toFloat(),
                                    workspaceInk.MessageMuted)
                        } else Modifier
                        AuroraReplyText(
                            rowText, codeModifier, style = textStyle, softWrap = wrap, revealKey = "code/$index",
                            onTextLayout = { if (wrap) foldLayout.value = it },
                        )
                    }
                }
            }
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                AuroraHistoryScrollbar(
                    vertical, "Прокрутка кода", Modifier.fillMaxHeight(), reverse = false, touch = touch,
                    lineStepPx = with(LocalDensity.current) { textStyle.lineHeight.toPx() }.takeIf { compact != null },
                )
            }
        }
        if (!wrap) AuroraLocalHorizontalScrollbar(horizontal, touch)
    }
}

private fun codeLineNumbers(firstLine: Int, count: Int): String = buildString {
    for (offset in 0 until count) {
        if (offset > 0) append('\n')
        append(firstLine + offset + 1)
    }
}

private fun Modifier.codeFoldMarkers(
    source: AnnotatedString,
    layout: State<TextLayoutResult?>,
    unit: Float,
    color: Color,
): Modifier = drawBehind {
    val result = layout.value?.takeIf { it.layoutInput.text.text == source.text } ?: return@drawBehind
    for (line in 0 until result.lineCount - 1) {
        drawCodeFoldMarker(
            result.getBoundingBox(result.getLineEnd(line) - 1).right,
            result.getLineTop(line),
            result.getLineBottom(line),
            unit,
            color,
        )
    }
}

@Composable
private fun AuroraDiagramImage(
    bitmap: ImageBitmap, logicalSize: Size, label: String, view: BlockView,
    horizontal: ScrollState, vertical: ScrollState, touch: Boolean,
) {
    val scale = if (view.expanded) view.zoom else 1f
    val width = (logicalSize.width * scale).dp
    val height = (logicalSize.height * scale).dp
    if (view.expanded) {
        key(view.panGeneration) {
            AuroraDiagramViewport(
                bitmap, label, width, height, touch,
                pan = { view.pan }, onPan = { view.pan += it },
                onScale = view::scaleBy, onZoomAt = view::scaleAt,
            )
        }
        return
    }
    Column {
        Box(
            Modifier.fillMaxWidth().heightIn(max = AuroraLayout.DiagramViewportHeight)
                .horizontalScroll(horizontal).verticalScroll(vertical),
        ) {
            Image(bitmap, label, Modifier.size(width, height), contentScale = ContentScale.FillBounds)
        }
        AuroraLocalHorizontalScrollbar(horizontal, touch)
    }
}
