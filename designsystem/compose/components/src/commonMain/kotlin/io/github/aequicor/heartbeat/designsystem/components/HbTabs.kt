package io.github.aequicor.heartbeat.designsystem.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import io.github.aequicor.heartbeat.designsystem.foundation.HbEffects
import io.github.aequicor.heartbeat.designsystem.theme.HbShapes
import io.github.aequicor.heartbeat.designsystem.theme.HbSizes
import io.github.aequicor.heartbeat.designsystem.theme.HbSpacing
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.WorkspaceSize

/**
 * Tab strip that switches peer content in the same context (HB-DS-019).
 *
 * Selection is exposed by the `selectable` semantics and marked by an underline drawn across the
 * measured tab, so it is not encoded by color alone and a horizontally scrolling strip keeps the
 * indicator aligned. The strip is one keyboard group: the left and right arrows move the selection
 * and the focus together, mirrored in a right-to-left layout, and a long strip scrolls instead of
 * shrinking its labels. The arrow steps from the actually focused tab, not from the selected one.
 */
@Composable
fun <T> HbTabs(
    tabs: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tabLabel: (T) -> String = { it.toString() },
    enabled: Boolean = true,
    selectedContentColor: Color = HbTheme.colors.text.primary,
    unselectedContentColor: Color = HbTheme.colors.text.secondary,
    indicatorColor: Color = HbTheme.colors.accent.foreground,
) {
    val focusRequesters = remember(tabs.size) { List(tabs.size) { FocusRequester() } }
    var focusedIndex by remember(tabs.size) { mutableStateOf(-1) }
    val layoutDirection = LocalLayoutDirection.current

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (!enabled || tabs.isEmpty() || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val step = when (event.key) {
                    Key.DirectionRight -> if (layoutDirection == LayoutDirection.Rtl) -1 else 1
                    Key.DirectionLeft -> if (layoutDirection == LayoutDirection.Rtl) 1 else -1
                    else -> return@onPreviewKeyEvent false
                }
                val anchor = focusedIndex.takeIf { it in tabs.indices } ?: tabs.indexOf(selected)
                // Kotlin `Int.mod` is inline stdlib arithmetic. `Math.floorMod` exists only from
                // Android API 24, while the module supports API 23.
                val target = (anchor + step).mod(tabs.size)
                focusRequesters[target].requestFocus()
                onSelect(tabs[target])
                true
            },
        horizontalArrangement = Arrangement.spacedBy(HbSpacing.S),
    ) {
        tabs.forEachIndexed { index, tab ->
            HbTab(
                label = tabLabel(tab),
                selected = tab == selected,
                enabled = enabled,
                onClick = { onSelect(tab) },
                onFocus = { focusedIndex = index },
                contentColor = when {
                    !enabled -> selectedContentColor.copy(alpha = HbEffects.DisabledContent)
                    tab == selected -> selectedContentColor
                    else -> unselectedContentColor
                },
                indicatorColor = indicatorColor,
                modifier = Modifier.focusRequester(focusRequesters[index]),
            )
        }
    }
}

@Composable
private fun HbTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    contentColor: Color,
    indicatorColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = HbTheme.colors
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .hbFocusRing(focused = focused, shape = HbShapes.Small, color = colors.focus)
            .clip(HbShapes.Small)
            .heightIn(min = HbSizes.minimumTarget)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = HbSpacing.S, vertical = HbSpacing.Xs)
            .drawBehind {
                if (selected) {
                    val stroke = TAB_INDICATOR.toPx()
                    val y = size.height - stroke / 2f
                    drawLine(
                        color = indicatorColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                    )
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AuroraText(
            text = label,
            style = HbTypography.Label,
            color = { contentColor },
        )
    }
}

private val TAB_INDICATOR = WorkspaceSize.Indicator
