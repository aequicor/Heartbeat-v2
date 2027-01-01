package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun SkillApplyPreview(
    hypothesis: Hypothesis,
    result: ExecutionResult?,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    before: Map<String, String?> = result?.artifacts?.configurationBefore.orEmpty(),
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = SkillTokens.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = SkillTokens.ApplyMaxWidth).fillMaxWidth().heightIn(max = SkillTokens.ApplyMaxHeight)
                .background(authoringInk.Canvas, workspaceShapes.rounded(Layout.Space))
                .border(Layout.Stroke, authoringInk.MatrixOutline, workspaceShapes.rounded(Layout.Space)).padding(Layout
                    .DocumentListIndent),
            verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
        ) {
            SkillText("Применить гипотезу «${hypothesis.name}» · v${hypothesis.version}?", bold = true, size = 18)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
            ) {
                FileChanges(hypothesis, before)
                SkillText(
                    "Мастер сохранит показанные настройки в проекте. Правки агента из прогона останутся в отчёте.",
                    size = 13,
                )
                if (result != null && result.regressions.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().background(authoringInk.NoticeSurface, workspaceShapes.rounded(Layout
                            .ControlGap)).padding(Layout.PaneGap),
                        verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
                    ) {
                        SkillText(
                            "Повтор ${result.number} · " +
                                (result.quality?.let { "${it.skillNumber()}%" } ?: "нет оценки") +
                                " · регрессии: ${result.regressions.size}", bold = true,
                        )
                        result.regressions.forEach { SkillText(it, size = 13) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space, Alignment.End)) {
                SkillButton("Отмена", onDismiss)
                val action = if (hypothesis.files.containsValue(null)) "Применить с удалением" else "Применить"
                SkillButton(action, onConfirm, primary = true, enabled = enabled)
            }
        }
    }
}

@Composable
internal fun SkillApplyChanges(hypothesis: Hypothesis, result: ExecutionResult) {
    FileChanges(hypothesis, result.artifacts?.configurationBefore.orEmpty())
}

@Composable
private fun FileChanges(hypothesis: Hypothesis, before: Map<String, String?>) {
    DiffPreview(Arrangement.spacedBy(Layout.ContentInset)) {
        val changes = HypothesisChanges(hypothesis, before)
        changes.files.forEach { (path, content) ->
            PromptChanges(before[path], content, path, path in before)
        }
    }
}
