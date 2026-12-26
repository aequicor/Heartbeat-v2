package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens

private const val ThumbDuration = 160

/**
 * Single choice on a muted track. The active segment is a white thumb that slides between positions, so the
 * choice stays visible without relying on the label weight alone. One segment is always active.
 *
 * The group is one keyboard group: the left and right arrows move the selection and the focus together.
 */
@Composable
internal fun <T> SkillSegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    optionLabel: (T) -> String,
    modifier: Modifier = Modifier,
) {
    val focus = remember(options.size) { List(options.size) { FocusRequester() } }
    var focusedIndex by remember(options.size) { mutableIntStateOf(-1) }
    if (options.isEmpty()) return
    val gap = Tokens.RequestSmallGap
    val thumb = RoundedCornerShape(Tokens.RequestTabRadius)
    BoxWithConstraints(
        modifier.fillMaxWidth().background(Tokens.PromptTabFill, SkillUi.shape).selectableGroup().focusGroup()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val step = when (event.key) {
                    Key.DirectionRight -> 1
                    Key.DirectionLeft -> -1
                    else -> return@onPreviewKeyEvent false
                }
                // The arrow steps from the actually focused segment, not from the selected one.
                val anchor = focusedIndex.takeIf { it in options.indices } ?: options.indexOf(selected)
                val target = (anchor + step).coerceIn(0, options.lastIndex)
                focus[target].requestFocus()
                onSelect(options[target])
                true
            }
            .padding(gap),
    ) {
        val count = options.size
        val thumbWidth = (maxWidth - gap * (count - 1)) / count
        val index = options.indexOf(selected).coerceIn(0, options.lastIndex)
        val thumbOffset by animateDpAsState(
            targetValue = (thumbWidth + gap) * index,
            animationSpec = tween(durationMillis = ThumbDuration, easing = FastOutSlowInEasing),
            label = "Selected segment",
        )
        Box(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                Modifier.offset(x = thumbOffset).width(thumbWidth).fillMaxHeight()
                    .shadow(Layout.FrameStroke, thumb).clip(thumb).background(Tokens.Canvas),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                options.forEachIndexed { position, option ->
                    Segment(
                        label = optionLabel(option),
                        selected = option == selected,
                        onClick = { onSelect(option) },
                        modifier = Modifier.weight(1f).focusRequester(focus[position]).onFocusChanged {
                            if (it.isFocused) focusedIndex = position
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(Tokens.RequestTabRadius)
    val surface = if (selected || !hovered) Color.Transparent else Tokens.SelectionSurface
    Box(
        modifier.skillFocus().clip(shape).background(surface)
            .then(if (focused) Modifier.border(Layout.Stroke, Tokens.InputsFocus, shape) else Modifier)
            // The label is the accessible name; a content description would repeat it and clash with the header tabs.
            .selectable(selected, source, null, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = Tokens.ActionHeight).padding(horizontal = Layout.SmallGap),
        contentAlignment = Alignment.Center,
    ) {
        SkillText(label, bold = selected, size = 13, color = if (selected) Tokens.Ink else Tokens.HeaderMuted)
    }
}
