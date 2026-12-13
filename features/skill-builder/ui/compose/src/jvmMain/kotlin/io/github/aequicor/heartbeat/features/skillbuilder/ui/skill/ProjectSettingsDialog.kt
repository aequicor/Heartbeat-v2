package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotExclusion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ProjectSettings.SnapshotScope
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.path

@Composable
internal fun ProjectSettingsDialog(state: SkillState, onAction: (SkillAction) -> Unit) {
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
    val saving = state.projectSettingsSaving
    val public = state.projectSettings.exclusions.filter { it.scope == SnapshotScope.Public }
    val private = state.projectSettings.exclusions.filter { it.scope == SnapshotScope.Private }
    SkillDialog("Настройки проекта", { if (!saving) onAction(SkillAction.CloseProjectSettings) }) {
        SkillText(project.path, size = 13, color = Tokens.FieldMuted)
        SkillText(
            "Исключённые папки не попадают в снимок восстановления и не откатываются после проверки. " +
                "Добавляйте их только через выбор каталога: пути проверяются автоматически. " +
                "Файлы настроек не нужно редактировать вручную. Изменения применяются после нажатия «Сохранить».",
            size = 13, color = Tokens.QueueStatusInk,
        )
        ExclusionSection(
            title = "Публичные (pub)",
            description = "Хранятся в .heartbeat/pub/skill-builder.json и предназначены для Git. " +
                "Допустимы только переносимые пути без личных данных и ключей.",
            exclusions = public,
            enabled = !saving,
            onPickDirectory = { pendingScope = SnapshotScope.Public; picker.launch() },
            onRemove = { onAction(SkillAction.RemoveProjectExclusion(it)) },
        )
        ExclusionSection(
            title = "Локальные (private)",
            description = "Хранятся в .heartbeat/private/skill-builder.json. Каталог игнорируется Git " +
                "и подходит для путей, которые зависят от компьютера.",
            exclusions = private,
            enabled = !saving,
            onPickDirectory = { pendingScope = SnapshotScope.Private; picker.launch() },
            onRemove = { onAction(SkillAction.RemoveProjectExclusion(it)) },
        )
        val error = state.projectSettingsError ?: pickerError
        if (error != null) SkillText(error, color = Colors.Warning, size = 13)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillButton("Отмена", { onAction(SkillAction.CloseProjectSettings) }, enabled = !saving)
            SkillButton(
                if (saving) "Сохранение…" else "Сохранить",
                { onAction(SkillAction.SaveProjectSettings) },
                primary = true,
                enabled = !saving,
            )
        }
    }
}

@Composable
private fun ExclusionSection(
    title: String,
    description: String,
    exclusions: List<SnapshotExclusion>,
    enabled: Boolean,
    onPickDirectory: () -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SkillText(title, Modifier.weight(1f), bold = true)
            SkillButton("Добавить папку…", onPickDirectory, enabled = enabled)
        }
        SkillText(description, size = 13, color = Tokens.QueueStatusInk)
        if (exclusions.isEmpty()) {
            SkillText("Пока ничего не исключено.", size = 13, color = Tokens.FieldMuted)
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
