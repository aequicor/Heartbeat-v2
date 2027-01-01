package io.github.aequicor.heartbeat.shell.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowCaption
import io.github.aequicor.heartbeat.designsystem.theme.HbWindowClientArea
import io.github.aequicor.heartbeat.navigation.api.AppRoute
import io.github.aequicor.heartbeat.navigation.decompose.WorkspaceRegistration
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.motion.ControlMotion
import ru.aequicor.uikit.primitives.auroraSelectable
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun WorkspaceRail(
    workspaces: List<WorkspaceRegistration>,
    activeFeature: String,
    showPanelShadow: Boolean,
    open: (AppRoute) -> Unit,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = WorkspaceColors.current
    val caption = HbWindowCaption.current
    val top = if (caption.leftInset > Dp.Hairline) Layout.NavigationRailCaptionOffset else Dp.Hairline
    val railShape = workspaceShapes.joined(
        topStart = Layout.ContentInset,
        bottomStart = Layout.ContentInset,
    )
    HbWindowClientArea { client ->
        Box((if (caption.leftInset > Dp.Hairline) Modifier else client).width(Layout.WorkspaceRailWidth).fillMaxHeight()) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight().background(workspaceInk.WorkspaceRail, railShape)
                    .padding(horizontal = Layout.SmallGap)
                    .padding(top = top + Layout.ChromeInset, bottom = Layout.ChromeInset)
                    .selectableGroup(),
            ) {
                workspaces.filterNot { it.inFooter }.forEach { item ->
                    WorkspaceButton(item, item.route.featureId == activeFeature, open)
                    Spacer(Modifier.height(Layout.WorkspaceItemGap))
                }
                if (workspaces.none { it.route.featureId == "skill-builder" }) {
                    UnavailableSkillWorkspace()
                }
                Spacer(Modifier.weight(1f))
                if (workspaces.any { it.inFooter }) {
                    Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(workspaceInk.WorkspaceDivider))
                    Spacer(Modifier.height(Layout.WorkspaceFooterGap))
                    workspaces.filter { it.inFooter }.forEach { item ->
                        WorkspaceButton(item, item.route.featureId == activeFeature, open)
                    }
                }
            }
            if (showPanelShadow) Box(
                Modifier.padding(
                    top = if (caption.leftInset > Layout.WorkspaceRailWidth) caption.height + Layout.NavigationPanelRadius
                    else Dp.Hairline,
                ).offset(x = Layout.WorkspaceRailWidth).width(Layout.NavigationPanelRadius * 2).fillMaxHeight()
                    .dropShadow(
                        workspaceShapes.joined(bottomStart = Layout.NavigationPanelRadius),
                        Shadow(
                            radius = Layout.Space,
                            color = workspaceInk.NavigationPanelShadow,
                        ),
                    ),
            )
        }
    }
}

@Composable
internal fun WorkspaceBottomBar(
    workspaces: List<WorkspaceRegistration>,
    activeFeature: String,
    open: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().selectableGroup().padding(Layout.SmallGap),
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        workspaces.filterNot { it.inFooter }.forEach { item ->
            WorkspaceButton(item, item.route.featureId == activeFeature, open, Modifier.weight(1f), bottom = true)
        }
        if (workspaces.none { it.route.featureId == "skill-builder" }) {
            UnavailableSkillWorkspace(Modifier.weight(1f))
        }
        workspaces.filter { it.inFooter }.forEach { item ->
            WorkspaceButton(item, item.route.featureId == activeFeature, open, Modifier.weight(1f), bottom = true)
        }
    }
}

@Composable
private fun WorkspaceButton(
    item: WorkspaceRegistration,
    selected: Boolean,
    open: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    bottom: Boolean = false,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = WorkspaceColors.current
    val interaction = remember(item.route) { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val ink = when {
        hovered -> workspaceInk.Primary
        selected -> workspaceInk.WorkspaceActive
        item.inFooter -> workspaceInk.WorkspaceFooterInk
        else -> workspaceInk.WorkspaceInactive
    }
    val shape = workspaceShapes.rounded(Layout.SmallRadius)
    val fill by ControlMotion.tint(if (bottom && selected) workspaceInk.NavigationSelected else Color.Transparent)
    val height = if (bottom) Layout.TouchTarget else Layout.WorkspaceItemHeight
    HbWindowClientArea { client ->
        Column(
            modifier.then(client).fillMaxWidth().heightIn(min = height).clip(shape)
                .background(fill)
                .auroraSelectable(selected, shape, interaction, role = Role.Tab) { open(item.route) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            HbIcon(item.icon, tint = ink, size = Layout.WorkspaceIcon)
            Spacer(Modifier.height(Layout.SmallGap))
            AuroraText(
                item.label,
                style = (if (item.inFooter) HbTypography.WorkspaceFooterLabel else HbTypography.WorkspaceLabel)
                    .copy(color = ink, textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun UnavailableSkillWorkspace(modifier: Modifier = Modifier) {
    val workspaceInk = WorkspaceColors.current
    Column(
        modifier.fillMaxWidth().semantics { disabled() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        HbIcon(HbIconGlyph.SkillsWorkspace, tint = workspaceInk.WorkspaceDisabled, size = Layout.WorkspaceIcon)
        AuroraText(
            "Мастер скилов",
            style = HbTypography.WorkspaceLabel.copy(
                color = workspaceInk.WorkspaceDisabled, textAlign = TextAlign.Center,
            ),
            maxLines = 2,
        )
    }
}
