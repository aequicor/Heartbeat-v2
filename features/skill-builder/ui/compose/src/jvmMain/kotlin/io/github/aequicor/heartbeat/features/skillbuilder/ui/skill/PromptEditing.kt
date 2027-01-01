package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntRect
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.PromptStage
import kotlin.math.roundToInt
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.primitives.AuroraEditor
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens

internal fun TextFieldValue.insertToken(token: String, range: TextRange): TextFieldValue {
    val next = text.replaceRange(range.min, range.max, token)
    return TextFieldValue(next, TextRange(range.min + token.length))
}

@Composable
internal fun PromptEditing(
    input: Experiment,
    stage: PromptStage,
    label: String,
    field: TextFieldValue,
    focus: FocusRequester,
    onChange: (TextFieldValue) -> Unit,
    onVariable: (TextRange, IntRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val chips = remember(field.text, stage, authoringInk.VariableInk) {
        PromptChips(stage, field.text, authoringInk.VariableInk)
    }
    var layout by remember(chips) { mutableStateOf<TextLayoutResult?>(null) }
    val style = HbTypography.Body.copy(
        color = authoringInk.InputsInk, fontSize = Tokens.BodySize, lineHeight = Tokens.PromptTextLine,
    )
    AuroraEditor(
        field, onChange,
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(Tokens.PromptPreviewInset)
            .focusRequester(focus).skillFocus()
            .semantics { contentDescription = label }
            .onPreviewKeyEvent { event ->
                val hit = chips.deleteRange(event.key, field.selection)
                if (event.type == KeyEventType.KeyDown && hit != null) {
                    onChange(field.insertToken("", hit))
                    true
                } else false
            },
        visualTransformation = chips,
        textStyle = style,
        onTextLayout = { layout = it },
        decorationBox = { text ->
            ChipSurface(input, stage, chips, layout, onVariable) {
                if (field.text.isEmpty()) AuroraText("Введите промпт…", style = style.copy(color =
                    authoringInk.FieldMuted))
                text()
            }
        },
    )
}

private fun PromptChips.deleteRange(key: Key, selection: TextRange): TextRange? {
    if (!selection.collapsed) return null
    return when (key) {
        Key.Backspace -> chips.firstOrNull { it.source.end == selection.start }?.source
        Key.Delete -> chips.firstOrNull { it.source.start == selection.start }?.source
        else -> null
    }
}

@Composable
private fun ChipSurface(
    input: Experiment,
    stage: PromptStage,
    chips: PromptChips,
    layout: TextLayoutResult?,
    onVariable: (TextRange, IntRect) -> Unit,
    content: @Composable () -> Unit,
) {
    val height = with(LocalDensity.current) { Tokens.PromptTokenLine.toPx() * fontScale }
    val areas = remember(chips, layout, height) { chips.areas(layout, height) }
    var position by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var hovered by remember(areas) { mutableStateOf<PromptChips.Area?>(null) }
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    val latest by rememberUpdatedState(onVariable)
    // Measure the text decoration itself, after both the editor and its parent have scrolled.
    Box(
        Modifier.onGloballyPositioned {
            position = it
            val next = it.positionInWindow()
            if (origin != next) hovered = null
            origin = next
        }.chipSurface(areas, hovered) { hovered = it }
            .chipPress(areas) { hit ->
                val anchor = position?.anchorFor(hit.bounds)
                if (anchor != null) latest(hit.chip.source, anchor)
            },
    ) {
        content()
    }
    val hit = hovered ?: return
    val anchor = position?.anchorFor(hit.bounds) ?: return
    VariableHover(anchor, input, stage, hit.chip.name)
}

private fun LayoutCoordinates.anchorFor(area: Rect): IntRect? {
    if (!isAttached) return null
    val frame = Rect(localToWindow(area.topLeft), localToWindow(area.bottomRight)).intersect(boundsInWindow())
    return if (frame.isEmpty) null else IntRect(
        frame.left.roundToInt(), frame.top.roundToInt(), frame.right.roundToInt(), frame.bottom.roundToInt(),
    )
}

@Composable
private fun Modifier.chipSurface(
    areas: List<PromptChips.Area>,
    hover: PromptChips.Area?,
    onHover: (PromptChips.Area?) -> Unit,
): Modifier {
    if (areas.isEmpty()) return this
    val colors = Tokens.current
    val cursor = if (hover == null) Modifier
    else Modifier.pointerHoverIcon(PointerIcon.Hand, overrideDescendants = true)
    return drawBehind {
        val radius = CornerRadius(Tokens.PromptTokenRadius.toPx())
        val edge = Stroke(Tokens.PromptTokenEdge.toPx())
        for (area in areas) {
            val bounds = area.bounds
            val background = if (area == hover) colors.VariableEdge else colors.VariableFill
            drawRoundRect(background, bounds.topLeft, bounds.size, radius)
            drawRoundRect(colors.VariableEdge, bounds.topLeft, bounds.size, radius, style = edge)
        }
    }.pointerInput(areas) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when (event.type) {
                    PointerEventType.Move, PointerEventType.Enter -> {
                        val point = event.changes.first().position
                        onHover(areas.firstOrNull { point in it.bounds })
                    }
                    PointerEventType.Exit, PointerEventType.Press, PointerEventType.Scroll -> onHover(null)
                }
            }
        }
    }.then(cursor)
}

private fun Modifier.chipPress(areas: List<PromptChips.Area>, onClick: (PromptChips.Area) -> Unit): Modifier {
    if (areas.isEmpty()) return this
    return pointerInput(areas) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val hit = areas.firstOrNull { down.position in it.bounds }
            if (hit != null) {
                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                if (up != null && up.position in hit.bounds) {
                    up.consume()
                    onClick(hit)
                }
            }
        }
    }
}
