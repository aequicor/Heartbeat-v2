package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as AuroraLayout
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import kotlin.math.roundToInt

internal enum class HtmlViewportMode(val label: String, val preset: IntSize? = null) {
    Preview("Как в превью"),
    Free("Свободный"),
    Phone("Phone", IntSize(390, 844)),
    Tablet("Tablet", IntSize(768, 1024)),
    Desktop("Desktop", IntSize(1440, 900)),
}

internal val LocalHtmlInlineSizes = compositionLocalOf { mutableStateMapOf<String, IntSize>() }

internal fun htmlInlinePlaceholderHeight(touch: Boolean) = if (touch) {
    AuroraLayout.HtmlInlineTouchHeight - AuroraLayout.HtmlTouchToolbarHeight
} else {
    AuroraLayout.HtmlInlineDesktopHeight - AuroraLayout.HtmlDesktopToolbarHeight
}

internal fun htmlViewportSize(
    mode: HtmlViewportMode,
    chatPreview: IntSize?,
    free: IntSize?,
    available: IntSize,
    touch: Boolean,
): IntSize = when (mode) {
    HtmlViewportMode.Preview -> chatPreview ?: run {
        val inset = if (touch) AuroraLayout.ContentInset else AuroraLayout.MessageAttachmentInset
        val width = (AuroraLayout.AgentBubble - inset * 2).value.toInt()
        IntSize(minOf(width, available.width), htmlInlinePlaceholderHeight(touch).value.toInt())
    }
    HtmlViewportMode.Free -> free ?: available
    else -> checkNotNull(mode.preset)
}

@Composable
internal fun HtmlViewportMenu(
    mode: HtmlViewportMode,
    enabled: Boolean,
    touch: Boolean,
    onSelect: (HtmlViewportMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    HbMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        actions = HtmlViewportMode.entries.map { item ->
            HbMenuAction(
                label = item.preset?.let { "${item.label} · ${it.width} × ${it.height}" } ?: item.label,
                selected = item == mode,
                onClick = {
                    expanded = false
                    if (enabled) onSelect(item)
                },
            )
        },
        alignEnd = true,
    ) { anchor ->
        AuroraControl(
            { expanded = !expanded }, anchor, label = "Размер области рендеринга: ${mode.label}",
            touch = touch, enabled = enabled, round = false, background = Colors.Canvas,
        ) { AuroraText(mode.label, small = true) }
    }
}

@Composable
internal fun HtmlViewportDimensions(
    size: IntSize,
    enabled: Boolean,
    touch: Boolean,
    onApply: (IntSize) -> Unit,
) {
    var width by remember(size) { mutableStateOf(size.width.toString()) }
    var height by remember(size) { mutableStateOf(size.height.toString()) }
    val focus = LocalFocusManager.current
    val newWidth = width.toIntOrNull()
    val newHeight = height.toIntOrNull()
    val valid = newWidth != null && newHeight != null && newWidth in FreeViewportRange && newHeight in FreeViewportRange
    val apply = {
        if (enabled && valid && newWidth != null && newHeight != null) {
            onApply(IntSize(newWidth, newHeight))
            focus.clearFocus()
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(AuroraLayout.SmallGap), verticalAlignment = Alignment.CenterVertically) {
        HtmlViewportField("Ширина", width, { width = it }, enabled, apply)
        AuroraText("×", small = true)
        HtmlViewportField("Высота", height, { height = it }, enabled, apply)
        AuroraControl(apply, touch = touch, enabled = enabled && valid, round = false, background = Colors.Canvas) {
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
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = text,
        onValueChange = { if (it.length <= 4 && it.all { char -> char in '0'..'9' }) onChange(it) },
        modifier = Modifier.width(58.dp).height(30.dp)
            .background(Colors.Canvas, shape).border(AuroraLayout.Stroke, Colors.MessageDivider, shape)
            .padding(horizontal = AuroraLayout.Space, vertical = AuroraLayout.SmallGap)
            .semantics { contentDescription = label },
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onApply() }),
        textStyle = HbTypography.Label.copy(color = Colors.Ink),
    )
}

@Composable
internal fun FittedHtmlViewport(
    viewport: IntSize,
    modifier: Modifier = Modifier,
    scrollTall: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    Box(modifier) {
        val viewportModifier = Modifier.fillMaxSize().then(
            if (scrollTall) Modifier.verticalScroll(scroll) else Modifier,
        )
        Layout(content = content, modifier = viewportModifier) { children, constraints ->
            val width = viewport.width.dp.roundToPx().coerceAtLeast(1)
            val height = viewport.height.dp.roundToPx().coerceAtLeast(1)
            val placeable = children.single().measure(Constraints.fixed(width, height))
            val heightScale = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() / height else 1f
            val scale = minOf(1f, constraints.maxWidth.toFloat() / width, heightScale)
            val layoutHeight = constraints.constrainHeight((height * scale).roundToInt())
            layout(constraints.maxWidth, layoutHeight) {
                val left = ((constraints.maxWidth - width * scale) / 2).roundToInt()
                val top = ((layoutHeight - height * scale) / 2).roundToInt()
                placeable.placeWithLayer(left, top) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
        if (scrollTall && (scroll.canScrollForward || scroll.canScrollBackward)) {
            MarkdownViewerScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
        }
    }
}

private val FreeViewportRange = 160..1920
