package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun ComposerBlockView(
    block: ComposerBlock,
    preview: ComposerBlockPreview,
    touch: Boolean,
    focused: Boolean,
    selected: Boolean,
    top: () -> Float?,
    onMeasure: (Int) -> Unit,
    onEdit: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = Colors.current
    val position = modifier.fillMaxWidth().graphicsLayer {
        val y = top()
        alpha = if (y == null) 0f else 1f
        translationY = y ?: 0f
    }.wrapContentHeight(Alignment.Top, unbounded = true)
    if (preview.error != null) {
        KitText(
            preview.error, position, auroraTimestampStyle().copy(color = workspaceInk.Error),
            overflow = TextOverflow.Ellipsis, maxLines = 1,
        )
        return
    }
    val shape = workspaceShapes.rounded(Layout.SmallRadius)
    val focusBorder = if (focused || selected) {
        Modifier.border(Layout.FrameStroke, workspaceInk.Primary, shape)
    } else Modifier.border(Layout.Stroke, workspaceInk.MessageOutline, shape)
    Box(
        position.blockPrefix(block.prefix).onSizeChanged { onMeasure(it.height) }
            .clip(shape).then(focusBorder).background(workspaceInk.WorkHover)
            .semantics {
                contentDescription = block.label
                this.selected = selected
                onClick("Открыть исходник") { onEdit(null); true }
            },
    ) {
        Column {
            KitText(
                block.label,
                Modifier.fillMaxWidth().composerBlockClick { onEdit(null) }
                    .padding(horizontal = Layout.ContentInset, vertical = Layout.Space),
                auroraTimestampStyle(),
            )
            preview.table?.let { table ->
                AuroraTableContent(table, touch, rememberScrollState(), rememberLazyListState()) { row, column ->
                    onEdit(block.cellOffset(row, column))
                }
            }
            preview.diagram?.let { diagram ->
                Image(
                    diagram.bitmap, block.label,
                    Modifier.fillMaxWidth().heightIn(max = Layout.DiagramViewportHeight)
                        .composerBlockClick { onEdit(null) }.padding(Layout.ContentInset),
                )
            }
        }
        if (selected) Box(Modifier.matchParentSize().background(workspaceInk.Primary.copy(alpha = SelectedBlockAlpha)))
    }
}

// The first line's list/quote prefix is part of the atomic source selection.
// Reproduce the container margin beside the collapsed card.
@Composable
private fun Modifier.blockPrefix(prefix: String): Modifier {
    val workspaceInk = Colors.current
    if (prefix.isEmpty()) return this
    val quoteDepth = prefix.count { it == '>' }
    val quoteWidth = Layout.ContentInset * quoteDepth
    val rest = if (quoteDepth == 0) prefix else prefix.substringAfterLast('>').removePrefix(" ")
    val number = ComposerListItem.at(rest, 0)?.number
    val leftInset = if (number == null) quoteWidth else quoteWidth + AuroraListLayout.NumberInset
    val margin = if (rest.isEmpty()) leftInset else leftInset + Layout.DocumentListIndent
    val marker = when (val raw = rest.trim()) {
        "-", "*", "+" -> "•"
        else -> raw
    }
    val text = if (marker.isEmpty()) null else rememberTextMeasurer().measure(marker, auroraMessageStyle())
    return drawBehind {
        repeat(quoteDepth) {
            val left = Layout.ContentInset.toPx() * it
            drawRect(workspaceInk.MessageDivider, Offset(left, 0f), Size(Layout.FrameStroke.toPx(), size.height))
        }
        if (text != null) drawText(text, topLeft = Offset(leftInset.toPx(), Layout.Space.toPx()))
    }.padding(start = margin)
}

private const val SelectedBlockAlpha = .18f

// Leave pointer down and drag to the native text field. Only an actual click opens the source.
@Composable
internal fun Modifier.composerBlockClick(onEdit: () -> Unit): Modifier {
    val edit by rememberUpdatedState(onEdit)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var moved = false
            var change = down
            while (change.pressed) {
                val event = awaitPointerEvent(PointerEventPass.Final)
                change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            }
            val short = change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
            if (!change.pressed && !moved && short) {
                edit()
            }
        }
    }
}
