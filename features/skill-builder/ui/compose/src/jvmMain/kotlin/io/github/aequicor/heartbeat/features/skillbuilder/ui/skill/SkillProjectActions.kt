package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuSeparator
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Folder
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Project
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val ProjectNameLimit = 120

@Composable
internal fun ProjectActions(
    state: SkillState,
    project: Project,
    archived: Boolean,
    onAction: (SkillAction) -> Unit,
) {
    val authoringInk = Tokens.current
    var expanded by remember(project.id) { mutableStateOf(false) }
    var pending by remember(project.id) { mutableStateOf<Folder?>(null) }
    val enabled = state.busy == null && state.configuring == null
    val actions = buildList {
        if (archived) {
            add(HbMenuAction("Восстановить", { onAction(Folder.Restore(project.id)) }))
        } else {
            if (project.id != ":unbound:") {
                add(HbMenuAction("Настройки проекта", {
                    onAction(SkillAction.OpenProjectSettings)
                }, glyph = HbIconGlyph.Settings))
                add(HbMenuSeparator)
            }
            add(HbMenuAction("Переименовать", {
                pending = Folder.Rename(project.id, project.name)
            }, glyph = HbIconGlyph.Pencil))
            add(HbMenuAction("В архив", { onAction(Folder.Archive(project.id)) }))
        }
        add(HbMenuSeparator)
        add(HbMenuAction("Удалить", { pending = Folder.Delete(project.id) }, destructive = true))
    }
    HbMenu(expanded && enabled, { expanded = false }, actions, title = project.name) { modifier ->
        val label = "Действия проекта «${project.name}»"
        HbTooltip(label) {
            Box(
                modifier.size(Tokens.IconTarget).semantics { contentDescription = label }
                    .sidebarAction(authoringInk.SidebarCanvas, authoringInk.HeaderHover,
                        enabled) { expanded = !expanded },
                contentAlignment = Alignment.Center,
            ) {
                HbIcon(HbIconGlyph.More, tint = authoringInk.HeaderMuted, size = Tokens.HeaderIcon)
            }
        }
    }
    val cancel = { pending = null }
    when (val action = pending) {
        is Folder.Rename -> RenameProject(state, project, cancel) { name ->
            pending = null
            onAction(Folder.Rename(action.id, name))
        }
        is Folder.Delete -> DeleteProject(project, cancel) {
            pending = null
            onAction(action)
        }
        else -> Unit
    }
}

@Composable
private fun RenameProject(
    state: SkillState,
    project: Project,
    onClose: () -> Unit,
    onSave: (String) -> Unit,
) {
    val authoringInk = Tokens.current
    var name by remember(project.id) { mutableStateOf(project.name) }
    val focus = remember { FocusRequester() }
    val trimmed = name.trim()
    val error = nameError(trimmed, project.id, state)
    val valid = error == null && trimmed != project.name
    SkillDialog("Переименовать проект", onClose) {
        SideEffect(focus) { focus.requestFocus() }
        SkillText(project.path, size = 13, color = authoringInk.FieldMuted)
        SkillField(name, "Название проекта", { name = it }, Modifier.focusRequester(focus).onPreviewKeyEvent {
            val enter = it.key == Key.Enter || it.key == Key.NumPadEnter
            if (enter && it.type == KeyEventType.KeyDown && valid) onSave(trimmed)
            enter
        })
        if (error != null) SkillText(error, size = 13)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.End)) {
            SkillButton("Отмена", onClose)
            SkillButton("Сохранить", { onSave(trimmed) }, primary = true, enabled = valid)
        }
    }
}

private fun nameError(name: String, id: String, state: SkillState): String? {
    val projects = state.projects + state.archivedProjects
    val invalid = name.any { it == '/' || it == '\\' || it.isISOControl() }
    return when {
        name.isEmpty() -> "Введите название проекта."
        name.length > ProjectNameLimit -> "Не более $ProjectNameLimit символов."
        invalid || name == "." || name == ".." -> "Укажите название без пути и управляющих символов."
        projects.any { it.id != id && it.name.equals(name, ignoreCase = true) } -> "Это название уже занято."
        else -> null
    }
}

@Composable
private fun DeleteProject(project: Project, onClose: () -> Unit, onDelete: () -> Unit) {
    val authoringInk = Tokens.current
    val focus = remember { FocusRequester() }
    SkillDialog("Удалить проект «${project.name}»?", onClose) {
        SideEffect(focus) { focus.requestFocus() }
        SkillText(project.path, size = 13, color = authoringInk.FieldMuted)
        SkillText("Мастер удалит проект, его эксперименты и результаты. Папка на диске, файлы и чаты сохранятся.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.End)) {
            SkillButton("Отмена", onClose, Modifier.focusRequester(focus))
            SkillButton("Удалить проект", onDelete, primary = true)
        }
    }
}
