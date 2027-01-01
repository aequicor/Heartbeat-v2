package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuMotion
import io.github.aequicor.heartbeat.designsystem.components.HbMenuSeparator
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.path
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val OpenFolder = "Открыть папку…"

@Composable
internal fun rememberSkillFolderPicker(onAction: (SkillAction.Folder) -> Unit): () -> Unit {
    val dispatch by rememberUpdatedState(onAction)
    val picker = rememberDirectoryPickerLauncher(onError = { dispatch(SkillAction.Folder.Failed) }) { directory ->
        if (directory != null) dispatch(SkillAction.Folder.Open(directory.path))
    }
    return { picker.launch() }
}

@Composable
internal fun OpenFolderButton(enabled: Boolean, onOpen: () -> Unit) {
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().height(Tokens.SidebarActionHeight).clip(SkillUi.shape)
            .background(if (hovered) authoringInk.HeaderHover else authoringInk.Canvas)
            .border(Layout.Stroke, if (focused) authoringInk.Ink else authoringInk.HeaderEdge, SkillUi.shape)
            .clickable(source, null, enabled, role = Role.Button, onClick = onOpen)
            .padding(horizontal = Layout.Space),
        horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderGap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (enabled) authoringInk.Ink else authoringInk.HeaderDisabled
        HbIcon(HbIconGlyph.FolderOpen, tint = color, size = Tokens.HeaderIcon)
        SkillText(OpenFolder, size = 13, color = color)
    }
}

@Composable
internal fun ProjectSelector(
    state: SkillState,
    input: Experiment,
    onOpen: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    val authoringInk = Tokens.current
    var expanded by remember(input.id) { mutableStateOf(false) }
    val project = state.projects.firstOrNull { it.id == input.project }
    val items = state.projects.map { entry ->
        HbMenuAction(entry.name, {
            expanded = false
            if (entry.id != input.project) {
                val existing = state.experiments.firstOrNull { it.project == entry.id }
                onAction(existing?.let { SkillAction.Select(it.id) } ?: SkillAction.Create(entry.id))
            }
        }, selected = entry.id == input.project)
    }
    val open = HbMenuAction(OpenFolder, { expanded = false; onOpen() }, glyph = HbIconGlyph.FolderOpen)
    HbMenu(
        expanded, { expanded = false }, listOf(open, HbMenuSeparator) + items,
        popupWidth = Layout.ProjectPickerWidth, motion = HbMenuMotion(replaceTrigger = false),
    ) { modifier ->
        Row(
            modifier.widthIn(max = Tokens.HeaderProject).height(Tokens.HeaderControlHeight)
                .headerButton(state.busy == null) { expanded = !expanded }
                .padding(start = Layout.FrameStroke, end = Tokens.ActionHorizontalInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            HbIcon(HbIconGlyph.FolderOpen, tint = authoringInk.FieldMuted, size = Tokens.HeaderIcon)
            AuroraText(
                project?.name ?: "Выбрать проект", Modifier.weight(1f, fill = false),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = HbTypography.Label.copy(
                    color = authoringInk.FieldMuted, fontWeight = FontWeight.Medium, fontSize = Tokens.BodySize,
                ),
            )
            HbIcon(HbIconGlyph.ChevronDown, tint = authoringInk.FieldMuted, size = Tokens.HeaderIcon)
        }
    }
}

@Composable
internal fun FolderNameDialog(pending: SkillState.FolderName?, onAction: (SkillAction) -> Unit) {
    val authoringInk = Tokens.current
    if (pending == null) return
    val name = remember(pending) { mutableStateOf(pending.suggested) }
    val cancel = { onAction(SkillAction.Folder.Cancel) }
    SkillDialog("Название проекта", cancel) {
        SkillText(pending.error)
        SkillText(pending.directory, size = 13, color = authoringInk.FieldMuted)
        SkillField(name.value, "Название проекта", { name.value = it })
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("Отмена", cancel)
            SkillButton("Открыть проект", {
                onAction(SkillAction.Folder.Open(pending.directory, name.value.trim()))
            }, primary = true, enabled = name.value.isNotBlank() && name.value.trim() != pending.suggested)
        }
    }
}
