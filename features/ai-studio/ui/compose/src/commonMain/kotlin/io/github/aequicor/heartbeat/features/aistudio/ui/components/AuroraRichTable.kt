@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.ReplyAlignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraRichTable(table: PreparedTable, touch: Boolean, fullWidth: Boolean) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val opener = remember { FocusRequester() }
    val inlineHorizontal = rememberScrollState()
    val inlineVertical = rememberLazyListState()
    val viewerHorizontal = rememberScrollState()
    val viewerVertical = rememberLazyListState()
    var expanded by remember { mutableStateOf(false) }
    var returnFocus by remember { mutableStateOf(false) }
    SideEffect(expanded) {
        if (!expanded && returnFocus) {
            opener.requestFocus()
            returnFocus = false
        }
    }
    val shape = if (fullWidth) RectangleShape else workspaceShapes.rounded(AuroraLayout.SmallRadius)
    val outline = currentAuroraRichInk().embeddedBlockOutline ?: workspaceInk.MessageOutline
    Column(Modifier.fillMaxWidth().clip(shape).auroraEmbeddedBlockBorder(outline, shape, fullWidth)) {
        AuroraTableActions(table, touch, expanded = false, onToggle = { expanded = true }, toggleFocus = opener)
        AuroraTableContent(table, touch, inlineHorizontal, inlineVertical)
    }
    if (expanded) {
        val close = {
            returnFocus = true
            expanded = false
        }
        AuroraPanelDialog(close) {
            val closer = remember { FocusRequester() }
            SideEffect(closer) { closer.requestFocus() }
            SelectionContainer {
                Column(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                    if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                        close()
                        true
                    } else {
                        false
                    }
                }) {
                    AuroraTableActions(table, touch, expanded = true, onToggle = close, toggleFocus = closer)
                    Box(Modifier.padding(if (touch) AuroraLayout.ContentInset else AuroraLayout.PaneGap)) {
                        AuroraTableContent(table, touch, viewerHorizontal, viewerVertical, expanded = true)
                    }
                }
            }
        }
    }
}

@Composable
@Suppress("InjectDispatcher") // Build the clipboard text off the UI thread before writing it.
private fun AuroraTableActions(
    table: PreparedTable,
    touch: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    toggleFocus: FocusRequester,
) {
    val workspaceInk = AuroraColors.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var confirmation by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(confirmation) {
        if (confirmation == 0) return@LaunchedEffect
        copied = true
        delay(HbMotions.Default.copyFeedbackMs.toLong())
        copied = false
    }
    DisableSelection {
        Row(
            Modifier.fillMaxWidth().background(workspaceInk.WorkHover)
                .padding(horizontal = AuroraLayout.ContentInset, vertical = AuroraLayout.SmallGap)
                .heightIn(min = if (touch || expanded) AuroraLayout.TouchTarget else AuroraLayout.DesktopTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
        ) {
            KitText("Таблица", Modifier.weight(1f), auroraTimestampStyle())
            AuroraTableButton(
                label = if (copied) "Таблица скопирована" else "Копировать таблицу",
                touch = touch,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                onClick = {
                    scope.launch {
                        val text = withContext(Dispatchers.Default) { table.clipboardText() }
                        if (runCatching { clipboard.setText(AnnotatedString(text)) }.isSuccess) confirmation++
                    }
                },
            ) {
                HbIcon(if (copied) HbIconGlyph.Check else HbIconGlyph.Copy, size = AuroraLayout.Glyph)
            }
            AuroraTableButton(
                label = if (expanded) "Закрыть просмотр" else "Открыть на всё окно",
                touch = touch,
                modifier = Modifier.focusRequester(toggleFocus),
                onClick = onToggle,
            ) {
                if (expanded) HbIcon(HbIconGlyph.Close, size = AuroraLayout.Glyph) else AuroraExpandTableIcon()
            }
        }
    }
}

@Composable
private fun AuroraTableButton(
    label: String,
    touch: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    AuroraControl(
        onClick = onClick, modifier = modifier, touch = touch, label = label,
        background = Color.Transparent, horizontalPadding = Dp.Hairline, round = false,
    ) {
        val target = if (touch) AuroraLayout.TouchTarget else AuroraLayout.DesktopTarget
        Box(Modifier.size(target), contentAlignment = Alignment.Center) { icon() }
    }
}

@Composable
private fun AuroraExpandTableIcon() {
    val workspaceInk = AuroraColors.current
    Canvas(Modifier.size(AuroraLayout.Glyph)) {
        for (direction in listOf(-1, 1)) {
            val sign = direction.toFloat()
            val corner = center + Offset(size.width * .34f * sign, -size.height * .34f * sign)
            val centerOffset = AuroraLayout.FrameStroke.toPx() * sign
            drawLine(
                workspaceInk.MessageMuted, center + Offset(centerOffset, -centerOffset), corner,
                AuroraLayout.WorkEventStroke.toPx(), StrokeCap.Round,
            )
            drawLine(workspaceInk.MessageMuted, corner, corner - Offset(AuroraLayout.SmallGap.toPx() * sign, 0f),
                AuroraLayout.WorkEventStroke.toPx(), StrokeCap.Round)
            drawLine(workspaceInk.MessageMuted, corner, corner + Offset(0f, AuroraLayout.SmallGap.toPx() * sign),
                AuroraLayout.WorkEventStroke.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
@Suppress("NoNullableLambdaWithDefaultNull") // Null retains the bubble's links and native text selection.
internal fun AuroraTableContent(
    table: PreparedTable,
    touch: Boolean,
    horizontal: ScrollState,
    vertical: LazyListState,
    expanded: Boolean = false,
    onEditCell: ((Int, Int) -> Unit)? = null,
) {
    val rowStyle = auroraMessageStyle()
    val headerStyle = rowStyle.copy(fontWeight = FontWeight.SemiBold)
    val density = LocalDensity.current
    val naturalWidths = auroraTableColumnWidths(table, rowStyle, headerStyle)
    var headerHeight by remember { mutableIntStateOf(0) }
    val overflow = vertical.canScrollForward || vertical.canScrollBackward
    val reserve = if (overflow) AuroraLayout.NavigationTrack else Dp.Hairline
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widths = with(density) {
            // Distribute whole pixels so rounding individual columns cannot make a fitting table scroll.
            val extra = if (constraints.hasBoundedWidth) {
                (constraints.maxWidth - reserve.roundToPx() - naturalWidths.sum()).coerceAtLeast(0)
            } else {
                0
            }
            val columnCount = naturalWidths.size.coerceAtLeast(1)
            val extraPerColumn = extra / columnCount
            val remainder = extra % columnCount
            naturalWidths.mapIndexed { index, width ->
                (width + extraPerColumn + if (index < remainder) 1 else 0).toDp()
            }
        }
        Column {
            Box(if (expanded) Modifier.weight(1f, fill = false) else Modifier) {
                Column(Modifier.fillMaxWidth().padding(end = reserve).horizontalScroll(horizontal)) {
                    Box(Modifier.onSizeChanged { headerHeight = it.height }) {
                        AuroraTableRow(
                            table.header, table.alignments, widths, headerStyle, headingRow = true,
                            onEditCell = onEditCell,
                        )
                    }
                    val body = if (expanded) {
                        Modifier.weight(1f, fill = false)
                    } else {
                        Modifier.heightIn(max = AuroraLayout.CodeViewportHeight)
                    }
                    LazyColumn(body, state = vertical) {
                        itemsIndexed(table.rows) { index, row ->
                            AuroraTableRow(
                                row, table.alignments, widths, rowStyle, headingRow = false, revealRow = index,
                                onEditCell = onEditCell,
                            )
                        }
                    }
                }
                if (reserve != Dp.Hairline) {
                    Box(
                        Modifier.matchParentSize().padding(top = with(density) { headerHeight.toDp() }),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        AuroraHistoryScrollbar(
                            vertical, "Вертикальная прокрутка таблицы", reverse = false, touch = touch,
                        )
                    }
                }
            }
            AuroraLocalHorizontalScrollbar(horizontal, touch, Modifier.padding(end = reserve))
        }
    }
}

@Composable
private fun auroraTableColumnWidths(table: PreparedTable, rowStyle: TextStyle, headerStyle: TextStyle): List<Int> {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(table, rowStyle, headerStyle, density, measurer) {
        val padding = with(density) { AuroraLayout.ContentInset.roundToPx() } * 2
        val minWidth = with(density) { AuroraLayout.TableColumnMin.roundToPx() }
        val maxWidth = with(density) { AuroraLayout.TableColumnMax.roundToPx() }
        val textConstraints = Constraints(maxWidth = maxWidth - padding)
        table.header.mapIndexed { index, heading ->
            var width = maxOf(
                minWidth,
                measurer.measure(heading, headerStyle, softWrap = false, constraints = textConstraints).size.width +
                    padding,
            )
            for (row in table.rows) {
                if (width == maxWidth) break
                val cell = row.getOrNull(index) ?: continue
                val textWidth = measurer.measure(cell, rowStyle, softWrap = false, constraints = textConstraints)
                    .size.width
                width = maxOf(width, textWidth + padding)
            }
            width
        }
    }
}

@Composable
@Suppress("NoNullableLambdaWithDefaultNull")
private fun AuroraTableRow(
    cells: List<AnnotatedString>,
    alignments: List<ReplyAlignment>,
    widths: List<Dp>,
    style: TextStyle,
    headingRow: Boolean,
    revealRow: Int = -1,
    onEditCell: ((Int, Int) -> Unit)? = null,
) {
    val workspaceInk = AuroraColors.current
    val background = if (headingRow) Modifier.background(workspaceInk.WorkHistory) else Modifier
    Row(background.drawBehind {
        val y = size.height - AuroraLayout.Stroke.toPx() / 2
        drawLine(workspaceInk.MessageOutline, Offset(0f, y), Offset(size.width, y), AuroraLayout.Stroke.toPx())
    }) {
        widths.forEachIndexed { index, width ->
            val align = when (alignments.getOrNull(index)) {
                ReplyAlignment.Right -> TextAlign.Right
                ReplyAlignment.Center -> TextAlign.Center
                else -> TextAlign.Left
            }
            val edit = if (onEditCell == null) Modifier else Modifier.composerBlockClick {
                onEditCell(revealRow + 1, index)
            }
            val text = cells.getOrNull(index) ?: AnnotatedString("")
            AuroraReplyText(
                if (onEditCell == null) text else AnnotatedString(text.text, text.spanStyles),
                Modifier.width(width).then(edit)
                    .padding(horizontal = AuroraLayout.ContentInset, vertical = AuroraLayout.Space)
                    .then(if (headingRow) Modifier.semantics { heading() } else Modifier),
                style.copy(textAlign = align),
                revealKey = "table/$revealRow/$index",
            )
        }
    }
}
