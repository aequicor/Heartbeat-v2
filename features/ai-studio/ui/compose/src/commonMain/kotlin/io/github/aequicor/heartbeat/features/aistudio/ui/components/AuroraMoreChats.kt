package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.NavigationRow
import kotlinx.coroutines.flow.first
import ru.aequicor.uikit.components.AuroraText as KitText
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun AuroraMoreChats(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, collapse: Boolean = false) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val shape = workspaceShapes.rounded(AuroraLayout.ControlGap)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    Box(modifier.padding(start = AuroraLayout.NavigationIndent - AuroraLayout.Space, end = AuroraLayout.ContentInset)) {
        Row(
            Modifier.heightIn(min = AuroraLayout.NavigationRow).clip(shape)
                .then(if (hovered) Modifier.background(workspaceInk.NavigationHover) else Modifier)
                .then(
                    if (focused && HbFocusIndication.keyboardNavigation) {
                        Modifier.border(AuroraLayout.Stroke, workspaceInk.Primary, shape)
                    } else Modifier,
                )
                .hoverable(interaction)
                .clickable(interaction, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
                .padding(horizontal = AuroraLayout.Space, vertical = AuroraLayout.NavigationVerticalInset),
            horizontalArrangement = Arrangement.spacedBy(AuroraLayout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KitText(
                label,
                Modifier.weight(1f, fill = false),
                style = HbTypography.Label.copy(color = workspaceInk.NavigationMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.rotate(if (collapse) 180f else 0f)) { SidebarChevron(true, workspaceInk.NavigationMuted) }
        }
    }
}

@Composable
internal fun rememberSelectedSessionFocus(list: LazyListState, rows: List<NavigationRow>): FocusRequester {
    val selected = rows.firstOrNull(NavigationRow::selected)
    val requester = remember { FocusRequester() }
    LaunchedEffect(list, selected?.id) {
        if (selected == null) return@LaunchedEffect
        val id = selected.id
        if (list.layoutInfo.visibleItemsInfo.none { it.key == id }) list.scrollToItem(rows.indexOf(selected))
        snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == id } }.first { it }
        requester.requestFocus()
    }
    return requester
}
