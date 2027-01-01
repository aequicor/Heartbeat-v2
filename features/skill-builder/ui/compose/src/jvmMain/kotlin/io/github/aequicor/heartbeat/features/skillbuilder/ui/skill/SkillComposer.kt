package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import java.awt.Cursor
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val ClipViewport = 24f
private val ClipStroke = Stroke(width = 1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val ClipPath = PathParser().parsePathString(
    "M20 11 11 20A6 6 0 0 1 3 12L13 2A4 4 0 0 1 19 8L9 18A2 2 0 0 1 6 15L15 6",
).toPath()

@Composable
internal fun AttachmentGlyph(tint: Color) {
    Canvas(Modifier.size(Layout.Glyph)) {
        scale(size.minDimension / ClipViewport, pivot = Offset.Zero) {
            drawPath(ClipPath, tint, style = ClipStroke)
        }
    }
}

@Composable
internal fun SkillComposer(
    title: String,
    hint: String,
    value: String,
    initialHeight: Dp,
    reading: Boolean,
    onValueChange: (String) -> Unit,
    onAttach: () -> Unit,
    onPreview: () -> Unit,
    content: @Composable () -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val density = LocalDensity.current
    var measuredHeight by remember(initialHeight) { mutableStateOf(initialHeight) }
    var manualHeight by remember(initialHeight) { mutableStateOf<Dp?>(null) }
    val minimum = manualHeight ?: initialHeight
    val maximum = manualHeight ?: Tokens.FieldMaxHeight
    val shape = workspaceShapes.rounded(Tokens.HeaderProfileRadius)
    Column(
        Modifier.fillMaxWidth().background(authoringInk.Canvas, shape)
            .border(Layout.Stroke, if (focused) authoringInk.InputsFocus else authoringInk.InputsBorder, shape)
            .padding(Layout.Stroke),
    ) {
        Box(
            Modifier.fillMaxWidth().onSizeChanged { measuredHeight = with(density) { it.height.toDp() } },
        ) {
            ComposerText(value, hint, source, onValueChange, Modifier.heightIn(minimum, maximum))
            ResizeHandle(title, measuredHeight, { manualHeight = it }, Modifier.align(Alignment.BottomEnd))
        }
        content()
        Row(
            Modifier.fillMaxWidth().padding(
                start = Tokens.HeaderGap, end = Tokens.HeaderGap,
                top = Tokens.RequestSmallGap, bottom = Layout.ControlGap,
            ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ComposerAction("Добавить вложение: $title", !reading, attach = true, onClick = onAttach)
            ComposerAction("Предпросмотр Markdown: $title", value.isNotBlank(), attach = false, onClick = onPreview)
        }
    }
}

@Composable
private fun ComposerText(
    value: String,
    hint: String,
    source: MutableInteractionSource,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val style = HbTypography.Body.copy(
        color = authoringInk.InputsInk,
        fontSize = Tokens.BodySize,
        lineHeight = Tokens.InputsTextLine,
        fontWeight = FontWeight.Normal,
    )
    AuroraEditor(
        value, onValueChange,
        modifier.fillMaxWidth()
            .padding(horizontal = Tokens.InputsTextInset)
            .padding(top = Tokens.ActionHorizontalInset, bottom = Layout.SmallGap)
            .skillFocus().semantics { contentDescription = hint },
        interactionSource = source,
        textStyle = style,
        decorationBox = { field ->
            Box {
                if (value.isEmpty()) AuroraText(hint, style = style.copy(color = authoringInk.InputsMuted))
                field()
            }
        },
    )
}

@Composable
private fun ComposerAction(label: String, enabled: Boolean, attach: Boolean, onClick: () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val shape = workspaceShapes.rounded(Tokens.ComposerRadius)
    val ink = when {
        !enabled -> authoringInk.OnDisabledAction
        hover || focus -> authoringInk.MatrixInk
        else -> authoringInk.InputsMuted
    }
    HbTooltip(label, enabled = enabled && !attach) {
        Row(
            Modifier.heightIn(min = Tokens.InputsToolHeight).skillFocus().clip(shape)
                .background(if (hover && enabled) authoringInk.ControlSurface else authoringInk.Canvas)
                .then(if (focus) Modifier.border(Layout.Stroke, authoringInk.InputsFocus, shape) else Modifier)
                .semantics { contentDescription = label }
                .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = Tokens.HeaderGap),
            horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (attach) {
                AttachmentGlyph(ink)
                AuroraText("Прикрепить", style = HbTypography.Label.copy(
                    fontSize = Tokens.DetailSize, fontWeight = FontWeight.Medium, color = ink,
                ))
            } else {
                HbIcon(HbIconGlyph.Eye, tint = ink, size = Layout.Glyph)
            }
        }
    }
}

@Composable
private fun ResizeHandle(title: String, height: Dp, onResize: (Dp) -> Unit, modifier: Modifier = Modifier) {
    val authoringInk = Tokens.current
    val cursor = remember { PointerIcon(Cursor.getPredefinedCursor(Cursor.S_RESIZE_CURSOR)) }
    val range = Tokens.InputsEditorMinHeight.value..Tokens.FieldMaxHeight.value
    val currentHeight by rememberUpdatedState(height)
    val resize by rememberUpdatedState(onResize)
    Box(
        modifier.size(Layout.DocumentListIndent)
            .pointerHoverIcon(cursor)
            .semantics {
                contentDescription = "Высота поля: $title"
                progressBarRangeInfo = ProgressBarRangeInfo(height.value.coerceIn(range), range)
                setProgress { next ->
                    onResize(next.coerceIn(range).dp)
                    true
                }
            }
            .pointerInput(Unit) {
                var target = currentHeight
                detectVerticalDragGestures(onDragStart = { target = currentHeight }) { change, dy ->
                    change.consume()
                    target = (target + dy.toDp()).coerceIn(Tokens.InputsEditorMinHeight, Tokens.FieldMaxHeight)
                    resize(target)
                }
            },
        contentAlignment = Alignment.BottomEnd,
    ) {
        Canvas(Modifier.padding(Layout.Stroke).size(Layout.Space)) {
            val corner = Offset(size.width, size.height)
            for (length in listOf(Layout.SmallGap.toPx(), Layout.Space.toPx())) {
                drawLine(authoringInk.InputsMuted, corner - Offset(length, 0f), corner - Offset(0f, length),
                    strokeWidth = Layout.Stroke.toPx())
            }
        }
    }
}
