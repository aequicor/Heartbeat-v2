@file:Suppress("MagicNumber")

package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotions
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import kotlinx.coroutines.delay

/**
 * Supplementary label or shortcut hint (HB-DS-029).
 *
 * The hint appears after the hover delay, stays while the trigger or the tooltip itself is hovered
 * or while the trigger keeps keyboard navigation focus. Window deactivation hides the hint and
 * clears stale hover. Escape dismisses it without moving the focus. It never
 * times out while being read and never contains an action that exists nowhere else: a tooltip is
 * not a place for required operations.
 *
 * The pointer can leave the trigger before it reaches the hint, so the surface closes after a short
 * grace period instead of on the first missing hover; that keeps the documented "moving the pointer
 * onto the tooltip does not close it" behavior. The popup is placed by the collision-aware provider:
 * it stays inside a short or narrow window instead of being clipped by the screen edge.
 * Set [enabled] to false to hide the hint while keeping the trigger in the composition.
 */
@Composable
fun HbTooltip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val triggerHovered = remember { mutableStateOf(false) }
    val tooltipHovered = remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val keyboardNavigation = HbFocusIndication.keyboardNavigation
    val available = enabled && windowFocused

    SideEffect(available) {
        if (!available) {
            tooltipHovered.value = false
            visible = false
            dismissed = false
        }
    }

    SideEffect(windowFocused) {
        if (!windowFocused) {
            triggerHovered.value = false
            focused = false
        }
    }

    val pointerOnPair = triggerHovered.value || tooltipHovered.value
    val keyboardFocused = focused && keyboardNavigation
    val active = available && (pointerOnPair || keyboardFocused) && !dismissed

    TooltipVisibility(active, visible) { visible = it }

    SideEffect(pointerOnPair, keyboardFocused) {
        if (!pointerOnPair && !keyboardFocused) dismissed = false
    }

    Box(
        modifier = modifier
            .then(TooltipHover(triggerHovered))
            .onFocusChanged { focused = it.hasFocus }
            .tooltipKeys(
                visible = available && visible,
                onDismiss = {
                    visible = false
                    dismissed = true
                },
            )
            .semantics {
                if (active) stateDescription = text
            },
    ) {
        content()
        if (available && visible) {
            TooltipPopup(text, TooltipHover(tooltipHovered))
        }
    }
}

@Composable
private fun TooltipVisibility(active: Boolean, visible: Boolean, onVisible: (Boolean) -> Unit) {
    val setVisible by rememberUpdatedState(onVisible)
    if (active || visible) LaunchedEffect(active) {
        if (active) {
            if (!visible) delay(HbMotions.Default.tooltipHoverDelayMs.toLong())
            setVisible(true)
        } else if (visible) {
            delay(TooltipHideDelayMs)
            setVisible(false)
        }
    }
}

/** Observe the pointer directly so unopened hints need no interaction collector. */
private data class TooltipHover(val hovered: MutableState<Boolean>) : ModifierNodeElement<TooltipHoverNode>() {
    override fun create() = TooltipHoverNode(hovered)

    override fun update(node: TooltipHoverNode) {
        if (hovered !== node.hovered) {
            node.hovered.value = false
            node.hovered = hovered
        }
    }
}

private class TooltipHoverNode(var hovered: MutableState<Boolean>) : Modifier.Node(), PointerInputModifierNode {
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Main) return
        when (pointerEvent.type) {
            PointerEventType.Enter -> hovered.value = true
            PointerEventType.Exit -> hovered.value = false
        }
    }

    override fun onCancelPointerInput() { hovered.value = false }
    override fun onDetach() { hovered.value = false }
}

private fun Modifier.tooltipKeys(visible: Boolean, onDismiss: () -> Unit): Modifier =
    onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && visible) {
            onDismiss()
            true
        } else {
            false
        }
    }

@Composable
private fun TooltipPopup(text: String, hover: TooltipHover) {
    val gap = with(LocalDensity.current) { TooltipGap.roundToPx() }

    Popup(
        popupPositionProvider = HbAnchoredPopupPositionProvider(gap = gap, preferAbove = true),
        onDismissRequest = {},
        properties = PopupProperties(focusable = false),
    ) {
        Box(Modifier.widthIn(max = TOOLTIP_MAX_WIDTH).then(hover)) {
            LocalHbTooltipLabel.current(text)
        }
    }
}

/** The surrounding surface can style its hints while HbTooltip owns positioning and interaction. */
@Suppress("CompositionLocalAllowlist")
val LocalHbTooltipLabel = staticCompositionLocalOf<@Composable (String) -> Unit> { { DefaultTooltipLabel(it) } }

@Composable
private fun DefaultTooltipLabel(text: String) {
    val colors = HbTheme.colors
    val shape = HbShapes.Small
    BasicText(
        text = text,
        modifier = Modifier.clip(shape).background(colors.surface.raised)
            .border(TOOLTIP_BORDER, colors.border.subtle, shape)
            .padding(horizontal = HbSpacing.S, vertical = HbSpacing.Xs),
        style = HbTypography.Caption,
        color = { colors.text.primary },
    )
}

private val TOOLTIP_MAX_WIDTH = 280.dp

private val TooltipGap = 6.dp

private val TOOLTIP_BORDER = 1.dp

private const val TooltipHideDelayMs = 180L
