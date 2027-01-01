package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

/** These pictures are local annotations. They never change the evaluator's Markdown or score. */
@Composable
internal fun ReportIllustrations(
    report: SkillState.ReportImages,
    media: MarkdownMedia,
    editable: Boolean,
    onAction: (SkillAction) -> Unit,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val pictures = report.illustrations
    if (!editable && pictures.isEmpty()) return
    val resolver = remember(pictures, media) { media.forReport(pictures) }
    var removing by remember(report.execution) { mutableStateOf<String?>(null) }
    var pickerFailed by remember(report.execution) { mutableStateOf(false) }
    DisableSelection {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            val caption = if (pictures.isEmpty()) "Снимки к отчёту" else "Снимки, добавленные после оценки"
            SkillText(caption, Modifier.weight(1f), size = 13, color = authoringInk.HeaderMuted)
            if (editable) {
                SkillButton(if (report.saving) "Сохранение…" else "Добавить снимок", {
                    pickerFailed = false
                    val file = choosePicture { pickerFailed = true } ?: return@SkillButton
                    onAction(SkillAction.SaveReportIllustration(report.execution, file.name, file.absolutePath))
                }, enabled = !report.saving)
            }
        }
        val error = if (pickerFailed) "Не удалось открыть выбор файла." else report.error
        if (error != null) SkillText(error, color = workspaceInk.Error, size = 13)
        for (name in pictures.keys.sorted()) {
            key(report.execution, name) {
                ReportFigure(name, resolver, editable && !report.saving) { removing = name }
            }
        }
        removing?.let { name ->
            SkillDialog("Убрать снимок «$name» из отчёта?", { removing = null }) {
                SkillText("Исходный файл останется на диске.", size = 13)
                SkillButton("Убрать снимок", {
                    removing = null
                    onAction(SkillAction.SaveReportIllustration(report.execution, name, null))
                }, primary = true)
                SkillButton("Отмена", { removing = null })
            }
        }
    }
}

@Composable
private fun ReportFigure(name: String, media: MarkdownMedia, editable: Boolean, onRemove: () -> Unit) {
    val label = name.substringBeforeLast('.').ifBlank { name }
    Column(Modifier.fillMaxWidth().padding(bottom = Layout.ControlGap)) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = Layout.SmallGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText(label, Modifier.weight(1f), size = 13, bold = true)
            if (editable) SkillIcon(HbIconGlyph.Close, "Убрать снимок «$label»", onRemove)
        }
        MarkdownPicture(MarkdownBlock.Picture(label, name), media)
    }
}

private fun choosePicture(onFailure: () -> Unit): File? = try {
    val dialog = FileDialog(null as Frame?, "Добавить снимок к отчёту", FileDialog.LOAD)
    try {
        dialog.isMultipleMode = false
        dialog.isVisible = true
        dialog.files.singleOrNull()
    } finally {
        dialog.dispose()
    }
} catch (_: IllegalStateException) {
    onFailure()
    null
} catch (_: SecurityException) {
    onFailure()
    null
}
