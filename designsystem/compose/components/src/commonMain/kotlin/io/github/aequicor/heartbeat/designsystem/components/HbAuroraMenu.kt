package io.github.aequicor.heartbeat.designsystem.components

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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.constrainWidth
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTheme
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.EngineSettingsLayout
import ru.aequicor.uikit.workspace.ImageEditorLayout as Editor
import ru.aequicor.uikit.workspace.WorkspaceColors as AuroraColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as AuroraLayout
import ru.aequicor.uikit.workspace.WorkspaceShapes
import ru.aequicor.uikit.workspace.WorkspaceSize

@Composable
internal fun HbAuroraMenuSurface(
    presentation: HbMenuPresentation,
    popupBackground: (@Composable (Shape) -> Modifier)?,
    content: @Composable (Dp) -> Unit,
    popupWidth: Dp? = null,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val screenImageEditorRoles = Editor.current
    val settings = presentation == HbMenuPresentation.AuroraSettings
    val fileActions = presentation == HbMenuPresentation.AuroraFileActions
    val attachment = presentation == HbMenuPresentation.AuroraAttachment || fileActions
    val radius = when (presentation) {
        HbMenuPresentation.AuroraImageEditor, HbMenuPresentation.AuroraImageCrop -> Editor.ToolMenuRadius
        else -> if (attachment) AttachmentMenuRadius else AuroraLayout.SmallRadius
    }
    val shape = workspaceShapes.rounded(radius)
    val (surface, outline) = when (presentation) {
        HbMenuPresentation.AuroraSettings -> HbTheme.colors.surface.raised to HbTheme.colors.border.control
        HbMenuPresentation.AuroraDesktopMessageActions ->
            workspaceInk.MessageActionSurface to workspaceInk.MessageActionOutline
        HbMenuPresentation.AuroraImageEditor, HbMenuPresentation.AuroraImageCrop ->
            workspaceInk.ViewerSurface to screenImageEditorRoles.ToolMenuOutline
        HbMenuPresentation.AuroraAttachment -> workspaceInk.ViewerSurface to workspaceInk.Line
        HbMenuPresentation.AuroraFileActions -> workspaceInk.ViewerSurface to Color.Transparent
        else -> workspaceInk.Pearl to workspaceInk.Line
    }
    val width = when {
        popupWidth != null -> Modifier.width(popupWidth)
        presentation == HbMenuPresentation.AuroraImageCrop -> Modifier.width(Editor.CropMenuWidth)
        settings -> Modifier.width(SettingsMenuWidth)
        fileActions -> Modifier.width(FileActionsWidth)
        attachment -> Modifier.width(AttachmentMenuWidth)
        else -> Modifier.compactMenuWidth()
    }
    BoxWithConstraints {
        val height = minOf(maxHeight, AuroraPopupMaxHeight)
        val surfaceModifier = if (popupBackground == null) {
            HbAuroraOutline(surface, outline, radius)
        } else {
            Modifier.clip(shape).then(popupBackground(shape)).border(AuroraLayout.Stroke, outline, shape)
        }
        val shadow = if (attachment) {
            Modifier.dropShadow(
                shape,
                Shadow(
                    radius = AttachmentMenuShadowRadius,
                    color = workspaceInk.PromptReferenceShadow,
                    offset = DpOffset(Dp.Hairline, AuroraLayout.Space),
                ),
            )
        } else Modifier.shadow(AuroraLayout.Space, shape, clip = false)
        Box(width.then(shadow).then(surfaceModifier)) { content(height) }
    }
}

@Composable
internal fun HbAuroraMenuItem(
    action: HbMenuAction,
    presentation: HbMenuPresentation,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val workspaceInk = AuroraColors.current
    val screenImageEditorRoles = Editor.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val editor = presentation == HbMenuPresentation.AuroraImageEditor || presentation == HbMenuPresentation.AuroraImageCrop
    val shape = workspaceShapes.rounded(if (editor) Dp.Hairline else AuroraLayout.SmallRadius)
    val settings = presentation == HbMenuPresentation.AuroraSettings
    val fileActions = presentation == HbMenuPresentation.AuroraFileActions
    val attachment = presentation == HbMenuPresentation.AuroraAttachment || fileActions
    val color = menuItemInk(presentation, action.destructive)
    val hover = when (presentation) {
        HbMenuPresentation.AuroraSettings -> HbTheme.colors.surface.subtle
        HbMenuPresentation.AuroraDesktopMessageActions -> workspaceInk.MessageActionHover
        else -> workspaceInk.WorkHover
    }
    val selected = action.selected
    val surface = when {
        presentation == HbMenuPresentation.AuroraImageCrop && selected == true ->
            screenImageEditorRoles.ToolMenuSelection
        hovered || active -> hover
        else -> Color.Transparent
    }
    val minHeight = when (presentation) {
        HbMenuPresentation.AuroraImageEditor -> Editor.ToolMenuRowHeight
        HbMenuPresentation.AuroraImageCrop -> Editor.CropMenuRowHeight
        HbMenuPresentation.AuroraTouchMessage -> AuroraLayout.TouchTarget
        HbMenuPresentation.AuroraSettings -> EngineSettingsLayout.actionHeight
        HbMenuPresentation.AuroraAttachment, HbMenuPresentation.AuroraFileActions -> AttachmentMenuRowHeight
        else -> AuroraLayout.DesktopTarget
    }
    Row(
        modifier
            .fillMaxWidth().heightIn(min = minHeight).clip(shape).background(surface)
            .hbFocusRing(focused, shape, color = workspaceInk.Primary)
            .hoverable(interaction)
            .clickable(
                interactionSource = interaction, indication = LocalIndication.current, enabled = action.enabled,
                role = Role.Button, onClick = onClick,
            )
            .then(if (selected == null) Modifier else Modifier.semantics { this.selected = selected })
            .padding(
                horizontal = if (fileActions) FileActionInset else if (settings) AuroraLayout.ContentInset else AuroraLayout.Space,
                vertical = if (attachment || editor) Dp.Hairline else AuroraLayout.ControlGap,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(when {
            fileActions -> FileActionsIconGap
            attachment -> AttachmentMenuIconGap
            else -> AuroraLayout.Space
        }),
    ) {
        MenuActionIcon(action, color, settings)
        AuroraText(
            action.label,
            modifier = Modifier.weight(1f),
            style = action.labelStyle?.invoke()?.copy(color = color) ?: if (fileActions) HbTypography.Label.copy(
                color = color, fontSize = WorkspaceSize.MenuType, lineHeight = WorkspaceSize.ActionLine, fontWeight = FontWeight.Normal,
            ) else if (attachment) HbTypography.Label.copy(
                color = color, fontSize = WorkspaceSize.MenuType, lineHeight = WorkspaceSize.MenuLine, fontWeight = FontWeight.Medium,
            ) else if (editor) HbTypography.Label.copy(
                color = color, fontSize = Editor.FormText, fontWeight = if (selected == true) FontWeight.Medium else FontWeight.Normal,
            ) else HbTypography.Label.copy(color = color),
        )
        when (selected) {
            true -> HbIcon(HbIconGlyph.Check, tint = workspaceInk.Primary, size = AuroraLayout.Glyph)
            false -> Spacer(Modifier.size(AuroraLayout.Glyph))
            null -> Unit
        }
    }
}

@Composable
@ReadOnlyComposable
private fun menuItemInk(presentation: HbMenuPresentation, destructive: Boolean): Color =
    when (presentation) {
        HbMenuPresentation.AuroraSettings ->
            if (destructive) HbTheme.colors.status.error.foreground else HbTheme.colors.text.primary
        HbMenuPresentation.AuroraDesktopMessageActions ->
            if (destructive) AuroraColors.current.MessageActionError else AuroraColors.current.Ink
        else -> if (destructive) AuroraColors.current.Error else AuroraColors.current.Ink
    }

@Composable
private fun MenuActionIcon(action: HbMenuAction, color: Color, settings: Boolean) {
    val glyph = action.glyph
    if (glyph != null) {
        HbIcon(glyph, tint = color, size = if (settings) AuroraLayout.LargeGlyph else AuroraLayout.Glyph)
    } else {
        action.leadingIcon(color)
    }
}

private fun Modifier.compactMenuWidth() = layout { measurable, constraints ->
    val intrinsic = measurable.maxIntrinsicWidth(Constraints.Infinity)
    val step = AuroraLayout.SmallGap.roundToPx().coerceAtLeast(1)
    val rounded = ((intrinsic + step - 1) / step) * step
    val width = constraints.constrainWidth(maxOf(rounded, AuroraPopupMinWidth.roundToPx()))
    val child = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(width, child.height) { child.placeRelative(0, 0) }
}

private val AuroraPopupMinWidth = WorkspaceSize.AuroraPopupMinWidth
private val AuroraPopupMaxHeight = WorkspaceSize.AuroraPopupMaxHeight

private val SettingsMenuWidth = WorkspaceSize.SettingsMenuWidth

private val AttachmentMenuWidth = WorkspaceSize.AttachmentMenuWidth
private val FileActionsWidth = WorkspaceSize.FileActionsWidth
private val FileActionInset = WorkspaceSize.FileActionInset
private val FileActionsIconGap = WorkspaceSize.FileActionsIconGap
private val AttachmentMenuRadius = WorkspaceSize.AttachmentMenuRadius
private val AttachmentMenuRowHeight = WorkspaceSize.AttachmentMenuRowHeight
private val AttachmentMenuIconGap = WorkspaceSize.AttachmentMenuIconGap
private val AttachmentMenuShadowRadius = WorkspaceSize.AttachmentMenuShadowRadius
