package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import kotlinx.coroutines.delay

private const val Reassessment = "Повторная оценка сохранённой реализации."
private const val ReportTextSize = 13
private const val CopyFeedbackMillis = 1_800L

internal val ExecutionResult.executorResponse: String
    get() = response.trimStart().removePrefix(Reassessment).trimStart()

@Composable
internal fun SkillExecutionReport(
    result: ExecutionResult,
    criteria: List<String>,
    rubric: Rubric? = null,
    screenshot: @Composable () -> Unit = {},
) {
    key(result.id) {
        val report = remember(result.reportMarkdown) { parseMarkdown(result.reportMarkdown) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
            result.displayFailure?.let { SkillFailurePanel(it) }
            if (result.response.trimStart().startsWith(Reassessment)) {
                SkillText("Оценщик проверил сохранённый код. Исполнитель повторно не запускался.",
                    color = SkillTokens.FieldMuted, size = ReportTextSize)
            }
            SkillAssessment(result, criteria, rubric)
            EvaluatorReport(result, report)
            SkillReportSummary(result)
            // Earlier releases stored a standalone frame. New reports embed the evaluator's own choices.
            if (result.screenshotAvailable == true) {
                DisableSelection { screenshot() }
            }
            ExecutorResponse(result)
            SkillReportLogs(result)
        }
    }
}

@Composable
private fun EvaluatorReport(result: ExecutionResult, report: List<MarkdownBlock>) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillText("Отчёт оценщика", Modifier.semantics { heading() }, bold = true)
        if (report.isNotEmpty()) {
            ReportMarkdown(result, report)
        } else {
            SkillText("Отдельный отчёт для этого повтора не сохранён.",
                color = SkillTokens.FieldMuted, size = ReportTextSize)
        }
    }
}

@Composable
private fun ExecutorResponse(result: ExecutionResult) {
    var expanded by remember(result.id) { mutableStateOf(false) }
    val response = result.executorResponse
    if (response.isBlank()) {
        SkillText("Ответ исполнителя не сохранён.", color = SkillTokens.FieldMuted, size = ReportTextSize)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            DisableSelection { RuleDisclosure("Ответ исполнителя", expanded) { expanded = !expanded } }
            if (expanded) SkillMarkdown(response)
        }
    }
}

@Composable
private fun SkillReportSummary(result: ExecutionResult) {
    Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillText("Проверки", Modifier.semantics { heading() }, bold = true)
            result.displayFailure?.let {
                val label = when (it.kind) {
                    ExecutionResult.Failure.Kind.Cancelled -> "Проверка остановлена"
                    ExecutionResult.Failure.Kind.Interrupted -> "Причина не сохранена"
                    ExecutionResult.Failure.Kind.Error -> "Проверка не завершена"
                }
                val detail = if (it.kind == ExecutionResult.Failure.Kind.Interrupted) {
                    label
                } else {
                    "$label · ${it.stage.label}"
                }
                SkillText(detail, size = ReportTextSize)
            }
            if (result.verification == ExecutionResult.Verification.Verified) {
                SkillText("Сборка и проверка интерфейса завершены", size = ReportTextSize)
            }
            OutcomeDetails(result)
            val restoration = if (result.restored) "Окружение восстановлено"
            else "Восстановление не подтверждено"
            SkillText(restoration, size = ReportTextSize, color = SkillTokens.QueueStatusInk)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            val label = if (result.regressions.isEmpty()) "Регрессии не указаны"
            else "Регрессии · ${result.regressions.size}"
            SkillText(label, Modifier.semantics { heading() }, bold = true)
            result.regressions.forEach { SkillText("• $it", size = ReportTextSize) }
        }
    }
}

@Composable
@Suppress("DEPRECATION") // The wizard uses the common clipboard API on Desktop.
internal fun SkillReportLogs(result: ExecutionResult) {
    var logs by remember(result.id) { mutableStateOf(false) }
    var copied by remember(result.id) { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current
    val text = run {
        val lines = result.log.toMutableList()
        result.displayFailure?.logLine?.takeIf { it !in lines }?.let(lines::add)
        lines.joinToString("\n").ifBlank { "Журнал не сохранён." }
    }
    LaunchedEffect(copied) {
        if (copied > 0) {
            delay(CopyFeedbackMillis)
            copied = 0
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
        DisableSelection {
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                SkillButton(if (logs) "Скрыть журнал" else "Показать журнал", { logs = !logs })
                if (logs) {
                    SkillButton(if (copied > 0) "Скопировано" else "Скопировать журнал", {
                        copied = if (runCatching { clipboard.setText(AnnotatedString(text)) }.isSuccess) {
                            copied + 1
                        } else {
                            0
                        }
                    })
                }
            }
        }
        if (logs) SkillCode(text)
    }
}

@Composable
internal fun SkillCode(value: String, added: Boolean = false, removed: Boolean = false) {
    val surface = when {
        added -> HbAuroraColors.DiffAddedSurface
        removed -> HbAuroraColors.DiffDeletedSurface
        else -> SkillTokens.CodeSurface
    }
    val ink = when {
        added -> HbAuroraColors.DiffAddedInk
        removed -> HbAuroraColors.DiffDeletedInk
        else -> SkillTokens.MatrixInk
    }
    BasicText(
        value.ifEmpty { " " },
        Modifier.fillMaxWidth().background(surface)
            .padding(horizontal = Layout.ChromeInset, vertical = SkillTokens.DiffInset),
        style = HbTypography.Code.copy(
            color = ink, fontSize = SkillTokens.CodeSize, lineHeight = SkillTokens.CodeLineHeight,
        ),
    )
}

/** The surrounding comparison owns scrolling, including expanded context lines. */
internal fun LazyListScope.implementationDiff(result: ExecutionResult, changes: ImplementationDiff) {
    val artifacts = result.artifacts
    diffMetadata {
        Column(
            Modifier.fillMaxWidth().padding(vertical = Layout.DesktopWorkContentInset),
            verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        ) {
            SkillComparisonDivider()
            SkillText("Diff реализации", bold = true)
            if (artifacts == null) {
                SkillText("Файлы этого повтора не сохранены. Доступны ответ агента и журнал.")
            } else {
                if (artifacts.changedFiles.isNotEmpty()) {
                    SkillText("Изменённые файлы · ${artifacts.changedFiles.size}", bold = true)
                    changes.unlisted.forEach { SkillText(it, size = 13) }
                }
                if (artifacts.omittedFiles) SkillText("Часть файлов не сохранена.", size = ReportTextSize)
                if (changes.empty && artifacts.missing.isEmpty() && !artifacts.omittedFiles) {
                    SkillText("Нет сохранённых изменений.")
                }
                artifacts.missing.forEach { SkillText(it, size = 13) }
            }
        }
    }
    changes.appendTo(this)
    val hash = artifacts?.sha256
    if (hash != null) {
        diffMetadata { SkillText("SHA-256: $hash", Modifier.padding(top = Layout.ContentInset), size = 12) }
    }
}

@Composable
private fun OutcomeDetails(result: ExecutionResult) {
    result.outcomes.forEach { outcome ->
        var expanded by remember(outcome) { mutableStateOf(false) }
        val suffix = if (outcome.control) "" else " · попытка ${outcome.attempt}"
        DisableSelection {
            RuleDisclosure(outcome.summary + suffix, expanded) { expanded = !expanded }
        }
        if (expanded) SkillText(outcome.detail, size = ReportTextSize)
    }
    if (result.checks.isEmpty() && result.outcomes.isEmpty() && result.displayFailure == null) {
        SkillText("Оценщик не указал отдельные проверки.",
            size = ReportTextSize, color = SkillTokens.FieldMuted)
    }
    result.checks.forEach { SkillText("• $it", size = ReportTextSize) }
}
