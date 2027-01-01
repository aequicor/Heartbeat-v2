package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.path
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun ProjectSettingsDialog(state: SkillState, onAction: (SkillAction) -> Unit) {
    val authoringInk = Tokens.current
    val project = state.current?.let { input -> state.projects.firstOrNull { it.id == input.project } }
    if (!state.projectSettingsOpen || project == null) return
    var pendingScope by remember { mutableStateOf(SnapshotScope.Public) }
    val scope = rememberUpdatedState(pendingScope)
    var pickerError by remember { mutableStateOf<String?>(null) }
    val picker = rememberDirectoryPickerLauncher(onError = {
        pickerError = "Не удалось открыть выбор папки."
    }) { directory ->
        if (directory != null) {
            pickerError = null
            onAction(SkillAction.AddProjectExclusion(directory.path, scope.value))
        }
    }
    var publicPattern by remember(project.id) { mutableStateOf("") }
    var privatePattern by remember(project.id) { mutableStateOf("") }
    val pending = publicPattern.isNotBlank() || privatePattern.isNotBlank()
    val saving = state.projectSettingsSaving
    val public = state.projectSettings.exclusions.filter { it.scope == SnapshotScope.Public }
    val private = state.projectSettings.exclusions.filter { it.scope == SnapshotScope.Private }
    SkillDialog("Настройки проекта", { if (!saving) onAction(SkillAction.CloseProjectSettings) }) {
        SkillText(project.path, size = 13, color = authoringInk.FieldMuted)
        SkillText(
            "Исключённые папки не попадают в снимок восстановления и не откатываются после проверки. " +
                "Выберите папку или введите шаблон. */out исключает out на один уровень ниже корня, " +
                "**/out — на любой глубине, включая корень. В имени * заменяет любую часть, ? — один символ.",
            size = 13, color = authoringInk.QueueStatusInk,
        )
        ExclusionSection(
            title = "Публичные (pub)",
            description = "Хранятся в .heartbeat/pub/skill-builder.json и предназначены для Git. " +
                "Допустимы только переносимые пути без личных данных и ключей.",
            exclusions = public,
            pattern = publicPattern,
            onPatternChange = { publicPattern = it },
            onAdd = { onAction(SkillAction.AddProjectExclusion(publicPattern, SnapshotScope.Public)) },
            enabled = !saving,
            onPickDirectory = { pendingScope = SnapshotScope.Public; picker.launch() },
            onRemove = { onAction(SkillAction.RemoveProjectExclusion(it)) },
        )
        ExclusionSection(
            title = "Локальные (private)",
            description = "Хранятся в .heartbeat/private/skill-builder.json. Каталог игнорируется Git " +
                "и подходит для путей, которые зависят от компьютера.",
            exclusions = private,
            pattern = privatePattern,
            onPatternChange = { privatePattern = it },
            onAdd = { onAction(SkillAction.AddProjectExclusion(privatePattern, SnapshotScope.Private)) },
            enabled = !saving,
            onPickDirectory = { pendingScope = SnapshotScope.Private; picker.launch() },
            onRemove = { onAction(SkillAction.RemoveProjectExclusion(it)) },
        )
        ProjectSettingsActions(state.projectSettingsError ?: pickerError, pending, saving, onAction)
    }
}

@Composable
private fun ProjectSettingsActions(
    error: String?,
    pending: Boolean,
    saving: Boolean,
    onAction: (SkillAction) -> Unit,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    if (error != null) SkillText(error, color = workspaceInk.Warning, size = 13)
    else if (pending) {
        SkillText("Добавьте шаблон в список или очистите поле.", size = 13, color = authoringInk.FieldMuted)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillButton("Отмена", { onAction(SkillAction.CloseProjectSettings) }, enabled = !saving)
        SkillButton(
            if (saving) "Сохранение…" else "Сохранить",
            { onAction(SkillAction.SaveProjectSettings) },
            primary = true,
            enabled = !saving && !pending,
        )
    }
}

@Composable
private fun ExclusionSection(
    title: String,
    description: String,
    exclusions: List<SnapshotExclusion>,
    pattern: String,
    onPatternChange: (String) -> Unit,
    onAdd: () -> Unit,
    enabled: Boolean,
    onPickDirectory: () -> Unit,
    onRemove: (String) -> Unit,
) {
    val authoringInk = Tokens.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SkillText(title, Modifier.weight(1f), bold = true)
            SkillButton("Добавить папку…", onPickDirectory, enabled = enabled)
        }
        SkillText(description, size = 13, color = authoringInk.QueueStatusInk)
        val normalized = pattern.trim().replace('\\', '/').trimEnd('/')
        val listed = exclusions.any { it.path == normalized }
        val updatePattern by rememberUpdatedState(onPatternChange)
        SideEffect(exclusions) {
            if (listed) updatePattern("")
        }
        val add = { if (listed) onPatternChange("") else onAdd() }
        val canAdd = enabled && pattern.isNotBlank()
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillField(
                pattern, "Шаблон папки, например **/cache", onPatternChange,
                modifier = Modifier.weight(1f).onPreviewKeyEvent {
                    if (canAdd && it.type == KeyEventType.KeyDown && it.key == Key.Enter) {
                        add()
                        true
                    } else false
                },
                enabled = enabled,
                tools = null,
            )
            SkillButton("Добавить", add, enabled = canAdd)
        }
        exclusions.forEach { exclusion ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = Tokens.ActionHeight).padding(start = Layout.Space),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkillText(exclusion.path, Modifier.weight(1f), size = 13)
                if (enabled) {
                    SkillIcon(HbIconGlyph.Close, "Удалить ${exclusion.path}") { onRemove(exclusion.path) }
                }
            }
        }
    }
}
