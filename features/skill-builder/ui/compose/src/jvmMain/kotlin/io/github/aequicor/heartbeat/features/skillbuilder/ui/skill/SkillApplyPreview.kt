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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis

@Composable
internal fun SkillApplyPreview(
    snapshot: ExecutionSnapshot,
    hypothesis: Hypothesis,
    result: ExecutionResult,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = SkillTokens.ApplyMaxWidth).fillMaxWidth().heightIn(max = SkillTokens.ApplyMaxHeight)
                .background(SkillTokens.Canvas, RoundedCornerShape(Layout.Space))
                .border(Layout.Stroke, SkillTokens.MatrixOutline, RoundedCornerShape(Layout.Space)).padding(Layout
                    .DocumentListIndent),
            verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
        ) {
            SkillText("Применить гипотезу «${hypothesis.name}»?", bold = true, size = 18)
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
            ) {
                SkillApplyChanges(snapshot, hypothesis, result)
                SkillText(
                    if (hypothesis.files.isEmpty()) "Мастер сохранит промпт в эксперименте." else
                        "Мастер сохранит показанные настройки в проекте. Правки агента из прогона останутся в отчёте.",
                    size = 13,
                )
                if (result.regressions.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().background(SkillTokens.NoticeSurface, RoundedCornerShape(Layout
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
internal fun SkillApplyChanges(snapshot: ExecutionSnapshot, hypothesis: Hypothesis, result: ExecutionResult) {
    DiffPreview(Arrangement.spacedBy(Layout.ContentInset)) {
        val before = result.artifacts?.configurationBefore.orEmpty()
        val changes = HypothesisChanges(hypothesis, snapshot.inputs.prompt, before)
        changes.files.forEach { (path, content) ->
            PromptChanges(before[path], content, path, path in before)
        }
        if (changes.prompt) {
            PromptChanges(snapshot.inputs.prompt, hypothesis.prompt)
        }
    }
}
