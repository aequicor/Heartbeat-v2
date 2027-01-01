package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.ImageEditorIconButton
import io.github.aequicor.heartbeat.features.aistudio.ui.components.imageeditor.imageEditorPlatformZoom
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.Res
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_viewer_zoom_in
import io.github.aequicor.heartbeat.features.aistudio.ui.resources.attachment_viewer_zoom_out
import kotlin.math.ceil
import kotlin.math.roundToInt
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.HtmlViewerLayout as Html
import ru.aequicor.uikit.workspace.ImageEditorLayout
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

internal enum class HtmlViewportMode(val label: String, val preset: IntSize? = null) {
    Desktop("Desktop"),
    Free("Свободный"),
    Phone("Phone", IntSize(390, 844)),
    Tablet("Tablet", IntSize(768, 1024)),
}

internal val LocalHtmlRasterScale = compositionLocalOf { 1f }
internal val LocalHtmlPageZoom = compositionLocalOf { 1f }
internal expect val supportsNativeHtmlZoom: Boolean

internal fun htmlInlinePlaceholderHeight(touch: Boolean) = if (touch) {
    AuroraLayout.HtmlInlineTouchHeight - AuroraLayout.HtmlTouchToolbarHeight
} else {
    AuroraLayout.HtmlInlineDesktopHeight - AuroraLayout.HtmlDesktopToolbarHeight
}

internal fun htmlViewportSize(
    mode: HtmlViewportMode,
    deviceSize: IntSize?,
    available: IntSize,
    zoom: Float = HtmlZoomDefault.toFloat(),
): IntSize = if (mode == HtmlViewportMode.Desktop) {
    val scale = zoom / HtmlZoomDefault
    IntSize(ceil(available.width / scale).toInt(), ceil(available.height / scale).toInt())
} else {
    deviceSize ?: mode.preset ?: available
}

@Composable
internal fun HtmlViewportMenu(
    mode: HtmlViewportMode,
    enabled: Boolean,
    touch: Boolean,
    onSelect: (HtmlViewportMode) -> Unit,
) {
    val workspaceInk = Colors.current
    var expanded by remember { mutableStateOf(false) }
    HbMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        actions = HtmlViewportMode.entries.map { item ->
            HbMenuAction(
                label = item.preset?.let { "${item.label} · ${it.width} × ${it.height}" } ?: item.label,
                enabled = enabled,
                selected = item == mode,
                onClick = {
                    expanded = false
                    onSelect(item)
                },
                leadingIcon = { tint -> HtmlViewportIcon(item, tint) },
            )
        },
        alignEnd = true,
    ) { anchor ->
        val label = "Размер области рендеринга: ${mode.label}"
        AuroraControl(
            { expanded = !expanded }, anchor, label = label, touch = touch,
            enabled = enabled, round = false, background = workspaceInk.Canvas,
        ) { HtmlViewportIcon(mode, workspaceInk.Ink) }
    }
}

@Composable
private fun HtmlViewportIcon(mode: HtmlViewportMode, tint: Color) {
    Canvas(Modifier.size(AuroraLayout.LargeGlyph)) {
        val (width, height) = when (mode) {
            HtmlViewportMode.Free -> .78f to .78f
            HtmlViewportMode.Phone -> .46f to .9f
            HtmlViewportMode.Tablet -> .65f to .9f
            HtmlViewportMode.Desktop -> .9f to .61f
        }
        val frame = Size(size.width * width, size.height * height)
        val left = (size.width - frame.width) / 2
        val top = if (mode == HtmlViewportMode.Desktop) size.height * .08f else (size.height - frame.height) / 2
        val stroke = Stroke(Html.DeviceStroke.toPx())
        drawRoundRect(tint, Offset(left, top), frame, CornerRadius(Html.DeviceRadius.toPx()), style = stroke)
        when (mode) {
            HtmlViewportMode.Free ->
                drawLine(tint, Offset(size.width * .36f, size.height * .64f),
                    Offset(size.width * .64f, size.height * .36f), stroke.width)
            HtmlViewportMode.Desktop -> {
                drawLine(tint, Offset(center.x, top + frame.height), Offset(center.x, size.height * .89f), stroke.width)
                drawLine(tint, Offset(size.width * .31f, size.height * .89f),
                    Offset(size.width * .69f, size.height * .89f), stroke.width)
            }
            else -> Unit
        }
    }
}

@Composable
internal fun HtmlViewerZoom(percent: Int, enabled: Boolean, touch: Boolean, onChange: (Int) -> Unit) {
    val workspaceInk = Colors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        ImageEditorIconButton(
            "Уменьшить масштаб", Res.drawable.attachment_viewer_zoom_out,
            { onChange((percent - HtmlZoomStep).coerceAtLeast(HtmlZoomMin)) },
            enabled = enabled && percent > HtmlZoomMin,
        )
        HbTooltip("Сбросить масштаб") {
            AuroraControl(
                { onChange(HtmlZoomDefault) }, label = "Масштаб $percent%. Сбросить",
                touch = touch, enabled = enabled && percent != HtmlZoomDefault,
                round = false, background = workspaceInk.ViewerSurface,
            ) { AuroraText("$percent%", small = true) }
        }
        ImageEditorIconButton(
            "Увеличить масштаб", Res.drawable.attachment_viewer_zoom_in,
            { onChange((percent + HtmlZoomStep).coerceAtMost(HtmlZoomMax)) },
            enabled = enabled && percent < HtmlZoomMax,
        )
    }
}

@Composable
internal fun HtmlViewportDimensions(
    size: IntSize,
    enabled: Boolean,
    touch: Boolean,
    onApply: (IntSize) -> Unit,
) {
    val workspaceInk = Colors.current
    var width by remember(size) { mutableStateOf(size.width.toString()) }
    var height by remember(size) { mutableStateOf(size.height.toString()) }
    val focus = LocalFocusManager.current
    fun dimensions(): IntSize? {
        val newWidth = width.toIntOrNull() ?: return null
        val newHeight = height.toIntOrNull() ?: return null
        return IntSize(newWidth, newHeight).takeIf { newWidth in FreeViewportRange && newHeight in FreeViewportRange }
    }
    val valid = dimensions() != null
    val apply = {
        if (enabled) {
            dimensions()?.let {
                onApply(it)
                focus.clearFocus()
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap), verticalAlignment = Alignment.CenterVertically) {
        HtmlViewportField("Ширина", width, { width = it }, enabled, apply)
        AuroraText("×", small = true)
        HtmlViewportField("Высота", height, { height = it }, enabled, apply)
        AuroraControl(apply, touch = touch, enabled = enabled && valid, round = false,
            background = workspaceInk.Canvas) {
            AuroraText("Применить", small = true)
        }
    }
}

@Composable
private fun HtmlViewportField(
    label: String,
    text: String,
    onChange: (String) -> Unit,
    enabled: Boolean,
    onApply: () -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val shape = workspaceShapes.rounded(AuroraLayout.SmallRadius)
    AuroraEditor(
        value = text,
        onValueChange = { if (it.length <= 4 && it.all { char -> char in '0'..'9' }) onChange(it) },
        modifier = Modifier.width(Html.ZoomWidth).height(Html.ZoomHeight)
            .background(workspaceInk.Canvas, shape).border(AuroraLayout.Stroke, workspaceInk.MessageDivider, shape)
            .padding(horizontal = AuroraLayout.Space, vertical = AuroraLayout.SmallGap)
            .semantics { contentDescription = label },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onApply() }),
        textStyle = HbTypography.Label.copy(color = workspaceInk.Ink),
    )
}

@Composable
internal fun FittedHtmlViewport(
    viewport: IntSize,
    modifier: Modifier = Modifier,
    desktop: Boolean = false,
    zoom: Float = HtmlZoomDefault.toFloat(),
    touch: Boolean = false,
    nativePageZoom: Boolean = false,
    onZoom: (Float, Offset) -> Unit = { _, _ -> },
    content: @Composable () -> Unit,
) {
    val workspaceInk = Colors.current
    val screenImageEditorRoles = ImageEditorLayout.current
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    var zoomScroll by remember(viewport.takeUnless { desktop }) { mutableStateOf<Offset?>(null) }
    var gestureZoom by remember(zoom) { mutableFloatStateOf(zoom) }
    BoxWithConstraints(
        modifier.clipToBounds().background(if (desktop) workspaceInk.Canvas else screenImageEditorRoles.Canvas)
            .padding(if (desktop) Dp.Hairline else AuroraLayout.ContentInset),
    ) {
        val density = LocalDensity.current
        val available = with(density) { IntSize(maxWidth.roundToPx(), maxHeight.roundToPx()) }
        val logicalSize = if (nativePageZoom) available else with(density) {
            IntSize(viewport.width.dp.roundToPx().coerceAtLeast(1), viewport.height.dp.roundToPx().coerceAtLeast(1))
        }
        val fit = if (desktop) 1f else minOf(
            1f, available.width.coerceAtLeast(1).toFloat() / logicalSize.width,
            available.height.coerceAtLeast(1).toFloat() / logicalSize.height,
        )
        val scale = if (nativePageZoom) 1f else fit * zoom / HtmlZoomDefault
        val frame = Size(logicalSize.width * scale, logicalSize.height * scale)
        val overflow = !desktop && zoom > HtmlZoomDefault

        fun zoomAt(factor: Float, point: Offset) {
            val previousZoom = if (nativePageZoom) gestureZoom else zoom
            val nextZoom = (previousZoom * factor).coerceIn(HtmlZoomMin.toFloat(), HtmlZoomMax.toFloat())
            if (nextZoom == previousZoom) return
            if (desktop) {
                gestureZoom = nextZoom
                val delta = point / density.density * (HtmlZoomDefault / previousZoom - HtmlZoomDefault / nextZoom)
                onZoom(nextZoom, delta)
            } else {
                val ratio = nextZoom / zoom
                zoomScroll = Offset(
                    zoomScrollOffset(point.x, available.width, frame.width, horizontal.value, ratio),
                    zoomScrollOffset(point.y, available.height, frame.height, vertical.value, ratio),
                )
                onZoom(nextZoom, Offset.Zero)
            }
        }

        LaunchedEffect(zoom, zoomScroll) {
            val position = zoomScroll ?: return@LaunchedEffect
            withFrameNanos { }
            if (overflow) {
                horizontal.scrollTo(position.x.roundToInt())
                vertical.scrollTo(position.y.roundToInt())
            }
            zoomScroll = null
        }

        val gestures = Modifier
            .imageEditorPlatformZoom { factor, point -> zoomAt(factor, point) }
            .controlWheelZoom { factor, relative ->
                zoomAt(factor, relative + Offset(available.width / 2f, available.height / 2f))
            }
            .pointerInput(vertical, horizontal, overflow) {
                if (!overflow) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.keyboardModifiers.isCtrlPressed) continue
                        val pointer = event.changes.firstOrNull { !it.isConsumed } ?: continue
                        val delta = when (event.type) {
                            PointerEventType.PanMove -> pointer.panOffset
                            PointerEventType.Scroll -> pointer.scrollDelta * Html.WheelStep.toPx()
                            else -> continue
                        }
                        val x = if (horizontal.maxValue in 1 until Int.MAX_VALUE) {
                            horizontal.dispatchRawDelta(delta.x)
                        } else 0f
                        val y = if (vertical.maxValue in 1 until Int.MAX_VALUE) {
                            vertical.dispatchRawDelta(delta.y)
                        } else 0f
                        if (x != 0f || y != 0f) pointer.consume()
                    }
                }
            }
        Box(Modifier.fillMaxSize().then(gestures)) {
            val viewportModifier = Modifier.fillMaxSize().then(
                if (overflow) Modifier.verticalScroll(vertical).horizontalScroll(horizontal) else Modifier,
            )
            // Reuse similar raster densities on platforms that scale the preview surface.
            val rasterScale = if (desktop) ceil(scale * 8f) / 8f else scale.coerceAtLeast(1f)
            CompositionLocalProvider(
                LocalHtmlRasterScale provides rasterScale,
                LocalHtmlPageZoom provides if (nativePageZoom) zoom / HtmlZoomDefault else 1f,
            ) {
                Layout(content = content, modifier = viewportModifier.clipToBounds()) { children, constraints ->
                    val placeable = children.single().measure(Constraints.fixed(logicalSize.width, logicalSize.height))
                    val layoutWidth = constraints.constrainWidth(ceil(frame.width).toInt())
                    val layoutHeight = constraints.constrainHeight(ceil(frame.height).toInt())
                    layout(layoutWidth, layoutHeight) {
                        val left = if (desktop) 0 else ((layoutWidth - frame.width) / 2).roundToInt().coerceAtLeast(0)
                        val top = if (desktop) 0 else ((layoutHeight - frame.height) / 2).roundToInt().coerceAtLeast(0)
                        placeable.placeWithLayer(left, top) {
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                }
            }
            if (overflow && (vertical.canScrollForward || vertical.canScrollBackward)) {
                MarkdownViewerScrollbar(vertical, Modifier.align(Alignment.CenterEnd))
            }
            if (overflow && (horizontal.canScrollForward || horizontal.canScrollBackward)) {
                AuroraLocalHorizontalScrollbar(horizontal, touch, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

private fun zoomScrollOffset(point: Float, available: Int, frame: Float, scroll: Int, ratio: Float): Float {
    val oldInset = ((available - frame) / 2).coerceAtLeast(0f)
    val newInset = ((available - frame * ratio) / 2).coerceAtLeast(0f)
    return ((point + scroll - oldInset) * ratio + newInset - point).coerceAtLeast(0f)
}

internal const val HtmlZoomDefault = 100
internal const val HtmlZoomMin = 25
internal const val HtmlZoomMax = 300
private const val HtmlZoomStep = 25
private val FreeViewportRange = 160..1920
