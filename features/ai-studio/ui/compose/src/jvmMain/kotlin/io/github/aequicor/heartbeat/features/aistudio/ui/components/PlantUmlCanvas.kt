package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.draggable2D
import androidx.compose.foundation.gestures.rememberDraggable2DState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorViewport
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.imageEditorPlatformZoom
import kotlin.math.roundToInt
import org.jetbrains.skia.Data
import org.jetbrains.skia.svg.SVGDOM
import ru.aequicor.uikit.workspace.DiagramLayout as Diagram
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private val DiagramInset = Diagram.CanvasInset
private val WheelPanStep = Diagram.WheelStep

@Composable
internal fun PlantUmlCanvas(
    rendered: RenderedDiagram?,
    diagnostic: String?,
    camera: () -> ImageEditorViewport,
    onPan: (Offset) -> Unit,
    onZoomAt: (Float, Offset) -> Unit,
    modifier: Modifier,
    marks: List<Rect> = emptyList(),
    edge: PlantUmlGeometry.Edge? = null,
    focusRequest: Int = 0,
    onFitChanged: (Float) -> Unit = {},
    onReveal: (ImageEditorViewport) -> Unit = {},
    updating: Boolean = false,
) {
    val workspaceInk = Colors.current
    Box(modifier.background(workspaceInk.ViewerToolbar).clipToBounds()) {
        if (rendered == null) {
            AuroraText(
                diagnostic ?: "Подготавливаю диаграмму…",
                Modifier.align(Alignment.Center),
                color = workspaceInk.DesktopWorkMuted,
            )
        } else {
            PlantUmlDrawing(rendered, camera, onPan, onZoomAt, marks, edge, focusRequest, onFitChanged, onReveal)
            val status = when {
                diagnostic != null -> "Предыдущая версия схемы"
                updating -> "Обновляю предпросмотр…"
                else -> null
            }
            if (status != null) PlantUmlMessage(status, false, Modifier.align(Alignment.TopStart))
        }
    }
}

@Composable
private fun PlantUmlDrawing(
    rendered: RenderedDiagram,
    camera: () -> ImageEditorViewport,
    onPan: (Offset) -> Unit,
    zoomAt: (Float, Offset) -> Unit,
    marks: List<Rect>,
    edge: PlantUmlGeometry.Edge?,
    focusRequest: Int,
    onFitChanged: (Float) -> Unit,
    onReveal: (ImageEditorViewport) -> Unit,
) {
    val screenDiagramRoles = Diagram.current
    val pan by rememberUpdatedState(onPan)
    val zoom by rememberUpdatedState(zoomAt)
    val drag = rememberDraggable2DState { pan(it) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val graphic = remember(rendered) {
        rendered.svg?.let { bytes ->
            runCatching {
                Data.makeFromBytes(bytes).use { data ->
                    SVGDOM(data).also { it.setContainerSize(rendered.logicalSize.width, rendered.logicalSize.height) }
                }
            }.getOrNull()
        }
    }
    DisposableEffect(graphic) { onDispose { graphic?.close() } }

    val density = LocalDensity.current.density
    val margin = with(LocalDensity.current) { DiagramInset.toPx() * 2 }
    val fitArea = Size(
        minOf(rendered.logicalSize.width * density, (viewportSize.width - margin).coerceAtLeast(1f)),
        minOf(rendered.logicalSize.height * density, (viewportSize.height - margin).coerceAtLeast(1f)),
    )
    val fitScale = minOf(fitArea.width / rendered.logicalSize.width, fitArea.height / rendered.logicalSize.height)
    val edgePath = remember(edge) { edge?.let { runCatching { PathParser().parsePathString(it.path).toPath() }.getOrNull() } }
    val fitChanged by rememberUpdatedState(onFitChanged)
    val reveal by rememberUpdatedState(onReveal)
    LaunchedEffect(viewportSize, fitScale, density) {
        if (viewportSize != IntSize.Zero) fitChanged(fitScale / density)
    }
    LaunchedEffect(focusRequest, marks, edge, viewportSize != IntSize.Zero) {
        if (focusRequest == 0 || viewportSize == IntSize.Zero) return@LaunchedEffect
        val target = (marks + listOfNotNull(edge?.bounds)).reduceOrNull { a, b ->
            Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
        } ?: return@LaunchedEffect
        val zoom = (minOf(density, (viewportSize.width - margin).coerceAtLeast(1f) / target.width.coerceAtLeast(1f),
            (viewportSize.height - margin).coerceAtLeast(1f) / target.height.coerceAtLeast(1f)) / fitScale).coerceIn(0.1f, 8f)
        val center = Offset(rendered.logicalSize.width / 2, rendered.logicalSize.height / 2)
        reveal(ImageEditorViewport(zoom, (center - target.center) * (fitScale * zoom)))
    }

    Canvas(
        Modifier.fillMaxSize().onSizeChanged { viewportSize = it }.semantics { contentDescription = "Схема PlantUML" }
            .pointerHoverIcon(PointerIcon.Hand)
            .draggable2D(drag)
            .controlWheelZoom { factor, fromCenter -> zoom(factor, fromCenter) }
            .attachmentTrackpad(pan = { pan(it) }, zoom = { factor, fromCenter -> zoom(factor, fromCenter) })
            .imageEditorPlatformZoom { factor, position ->
                zoom(factor, position - Offset(viewportSize.width / 2f, viewportSize.height / 2f))
            },
    ) {
        val viewport = IntSize(size.width.roundToInt(), size.height.roundToInt())
        if (viewport.width == 0 || viewport.height == 0) return@Canvas
        val bounds = diagramDrawingBounds(rendered.logicalSize, viewport, fitArea, camera())
        if (graphic == null) {
            drawImage(
                rendered.bitmap,
                dstOffset = IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()),
                dstSize = IntSize(bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1)),
                filterQuality = FilterQuality.Medium,
            )
        } else {
            val canvas = drawContext.canvas.nativeCanvas
            val saved = canvas.save()
            try {
                canvas.translate(bounds.left, bounds.top)
                canvas.scale(bounds.width / rendered.logicalSize.width, bounds.height / rendered.logicalSize.height)
                graphic.render(canvas)
            } finally {
                canvas.restoreToCount(saved)
            }
        }
        val scale = bounds.width / rendered.logicalSize.width
        val accent = screenDiagramRoles.Highlight
        for (mark in marks) {
            drawRect(accent, topLeft = bounds.topLeft + mark.topLeft * scale,
                size = Size(mark.width * scale, mark.height * scale), style = Stroke(Layout.FrameStroke.toPx()))
        }
        if (edgePath != null) {
            withTransform({
                translate(bounds.left, bounds.top)
                scale(scale, scale, pivot = Offset.Zero)
            }) {
                drawPath(edgePath, accent, style = Stroke(width = Diagram.EdgeStroke.toPx() / scale,
                    pathEffect = if (edge?.dashed == true) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null))
            }
        }
    }
}

internal fun diagramDrawingBounds(
    diagram: Size,
    viewport: IntSize,
    fitArea: Size,
    camera: ImageEditorViewport,
): Rect {
    val scale = minOf(fitArea.width / diagram.width, fitArea.height / diagram.height) * camera.zoom
    val scaled = Size(diagram.width * scale, diagram.height * scale)
    val center = Offset(viewport.width / 2f, viewport.height / 2f) + camera.pan
    return Rect(center - Offset(scaled.width, scaled.height) / 2f, scaled)
}

private fun Modifier.attachmentTrackpad(
    pan: (Offset) -> Unit,
    zoom: (Float, Offset) -> Unit,
): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { !it.isConsumed } ?: continue
            when (event.type) {
                PointerEventType.PanMove -> {
                    if (change.panOffset == Offset.Zero) continue
                    pan(-change.panOffset)
                }
                PointerEventType.ScaleChange -> {
                    if (!change.scaleFactor.isFinite() || change.scaleFactor <= 0f || change.scaleFactor == 1f) continue
                    zoom(change.scaleFactor, change.position - Offset(size.width / 2f, size.height / 2f))
                }
                PointerEventType.Scroll -> {
                    if (event.keyboardModifiers.isCtrlPressed || change.scrollDelta == Offset.Zero) continue
                    pan(-change.scrollDelta * WheelPanStep.toPx())
                }
                else -> continue
            }
            event.changes.forEach { it.consume() }
        }
    }
}
