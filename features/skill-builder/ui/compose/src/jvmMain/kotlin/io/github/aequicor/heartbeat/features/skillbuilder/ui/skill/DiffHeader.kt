package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.DiffFile.Mode
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.motion.ControlMotion
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val CollapsedAngle = -90f
private const val LabelSize = 12

@Composable
internal fun DiffHeader(file: DiffFile, state: DiffViewState) {
    DisableSelection { FileHeader(file, state) }
}

@Composable
private fun FileHeader(file: DiffFile, state: DiffViewState) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(top = Layout.Space)
            .background(authoringInk.RequestTriggerSurface, workspaceShapes.rounded(Tokens.ComposerButtonRadius))
            .padding(horizontal = Layout.Space, vertical = Layout.SmallGap),
    ) {
        val compact = maxWidth < Tokens.QueueFooterBreakpoint * LocalDensity.current.fontScale
        if (compact) {
            Column(Modifier.fillMaxWidth()) {
                FileToggle(file.title, state, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (file.known) DiffCounts(file)
                    Spacer(Modifier.weight(1f))
                    DiffModes(file.known, state)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Layout.ContentInset),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FileToggle(file.title, state, Modifier.weight(1f))
                if (file.known) DiffCounts(file)
                DiffModes(file.known, state)
            }
        }
    }
}

@Composable
private fun FileToggle(title: String, state: DiffViewState, modifier: Modifier = Modifier) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val angle by ControlMotion.chevron(if (state.expanded) 0f else CollapsedAngle)
    val action = if (state.expanded) "Свернуть" else "Развернуть"
    HbTooltip(title, modifier) {
        Row(
            Modifier.fillMaxWidth().skillFocus().clip(SkillUi.shape)
                .background(if (hover) authoringInk.SelectionSurface else Color.Transparent)
                .then(if (focus) Modifier.border(Layout.FrameStroke, authoringInk.FieldMuted,
                    SkillUi.shape) else Modifier)
                .semantics {
                    contentDescription = "$action $title"
                    stateDescription = if (state.expanded) "Развёрнуто" else "Свёрнуто"
                }
                .clickable(source, null, role = Role.Button, onClick = state::toggleFile)
                .heightIn(min = Tokens.ActionHeight).padding(horizontal = Layout.SmallGap),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(angle), authoringInk.HeaderMuted, Layout.SmallGlyph)
            FilePath(title, Modifier.weight(1f))
        }
    }
}

/** Desktop renders StartEllipsis as end truncation, so reserve the basename before measuring the directory. */
@Composable
private fun FilePath(title: String, modifier: Modifier = Modifier) {
    val authoringInk = Tokens.current
    val directory = title.substringBeforeLast('/', "")
    val style = HbTypography.Label.copy(fontSize = Tokens.HeaderTitleSize, lineHeight = Tokens.CodeLineHeight)
    Row(modifier) {
        if (directory.isNotEmpty()) {
            AuroraText(
                directory, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = style.copy(color = authoringInk.HeaderMuted, fontWeight = FontWeight.Normal),
            )
        }
        AuroraText(
            title.removePrefix(directory), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = style.copy(color = authoringInk.HeaderInk, fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun DiffCounts(file: DiffFile) {
    val workspaceInk = Colors.current
    Row(Modifier.padding(horizontal = Layout.SmallGap), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillText("+${file.added}", bold = true, color = workspaceInk.DiffAddedInk, size = LabelSize)
        SkillText("−${file.removed}", bold = true, color = workspaceInk.DiffDeletedInk, size = LabelSize)
    }
}

@Composable
private fun DiffModes(known: Boolean, state: DiffViewState) {
    val authoringInk = Tokens.current
    Row(
        Modifier.selectableGroup().background(authoringInk.SelectionSurface, SkillUi.shape).padding(Layout.FrameStroke),
    ) {
        Mode.entries.forEach { mode ->
            DiffOption(mode, state.mode == mode, known || mode == Mode.After) { state.select(mode) }
        }
    }
}

@Composable
private fun DiffOption(mode: Mode, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val shape = workspaceShapes.rounded(Tokens.ComposerButtonRadius)
    val fill = when {
        selected -> authoringInk.Canvas
        hover && enabled -> authoringInk.CodeSurface
        else -> Color.Transparent
    }
    Box(
        Modifier.skillFocus().clip(shape).background(fill)
            .then(if (focus) Modifier.border(Layout.FrameStroke, authoringInk.FieldMuted, shape) else Modifier)
            .selectable(selected, source, null, enabled = enabled, role = Role.Tab, onClick = onSelect)
            .widthIn(min = Tokens.ComposerPreviewWidth).heightIn(min = Tokens.RequestControlSize)
            .padding(horizontal = Layout.Space),
        contentAlignment = Alignment.Center,
    ) {
        SkillText(mode.label, size = LabelSize, bold = selected,
            color = if (enabled) authoringInk.MatrixInk else authoringInk.HeaderDisabled)
    }
}
