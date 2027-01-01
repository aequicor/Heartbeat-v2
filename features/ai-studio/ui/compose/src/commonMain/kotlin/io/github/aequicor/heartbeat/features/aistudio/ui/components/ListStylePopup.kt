package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.aequicor.heartbeat.designsystem.components.HbDivider
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuEntry
import io.github.aequicor.heartbeat.designsystem.components.HbMenuItem
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun ListStylePopup(
    actions: List<HbMenuEntry>,
    anchor: IntOffset,
    modifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val position = remember(anchor) { PromptReferencePopupPosition(Rect(anchor.toOffset(), Size.Zero), 0) }
    Popup(position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val focus = LocalFocusManager.current
        val first = remember { FocusRequester() }
        val shape = workspaceShapes.rounded(Layout.SmallRadius)
        Column(
            modifier.width(Layout.ProjectNameFieldWidth)
                .shadow(Layout.Space, shape).clip(shape)
                .background(HbTheme.colors.surface.raised)
                .border(Layout.Stroke, HbTheme.colors.border.control, shape)
                .verticalScroll(rememberScrollState()).padding(Layout.SmallGap)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> focus.moveFocus(FocusDirection.Next)
                        Key.DirectionUp -> focus.moveFocus(FocusDirection.Previous)
                        Key.Escape -> {
                            onDismiss()
                            true
                        }
                        else -> false
                    }
                },
        ) {
            actions.forEachIndexed { index, action ->
                if (action is HbMenuAction) {
                    StyleAction(action, onDismiss, if (index == 0) Modifier.focusRequester(first) else Modifier)
                } else HbDivider(Modifier.padding(horizontal = Layout.Space, vertical = Layout.SmallGap))
            }
        }
        SideEffect(first) { first.requestFocus() }
    }
}

@Composable
private fun StyleAction(action: HbMenuAction, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    HbMenuItem(
        action.label,
        onClick = {
            action.onClick()
            onDismiss()
        },
        modifier = modifier.hoverable(interaction)
            .background(if (hovered) HbTheme.colors.surface.subtle else Color.Transparent),
        selected = action.selected,
        enabled = action.enabled,
        hint = action.shortcut,
    )
}
