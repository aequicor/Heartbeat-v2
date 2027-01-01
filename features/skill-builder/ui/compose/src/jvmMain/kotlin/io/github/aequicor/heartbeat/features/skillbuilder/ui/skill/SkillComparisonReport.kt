package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Rubric
import kotlinx.coroutines.delay
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceColors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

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
    comparison: Boolean = false,
    screenshot: @Composable () -> Unit = {},
) {
    val authoringInk = SkillTokens.current
    key(result.id) {
        val colors = ru.aequicor.uikit.workspace.AuthoringLayout.current
        val report = remember(result.reportMarkdown, colors) { parseMarkdown(result.reportMarkdown, colors) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
            result.displayFailure?.let {
                SkillFailurePanel(it)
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
            if (result.response.trimStart().startsWith(Reassessment)) {
                SkillText("Оценщик проверил сохранённый код. Исполнитель повторно не запускался.",
                    color = authoringInk.FieldMuted, size = ReportTextSize)
            }
            if (result.screenshotAvailable == true) DisableSelection { screenshot() }
            ReportMarkdown(result, report) { SkillAssessment(result, criteria, rubric) }
            if (!comparison) {
                SkillReportSummary(result)
                ExecutorResponse(result)
                SkillReportLogs(result)
            } else if (result.regressions.isNotEmpty()) {
                SkillText("Регрессии", bold = true)
                result.regressions.forEach { SkillText("• $it", size = ReportTextSize) }
            }
        }
    }
}

@Composable
private fun ExecutorResponse(result: ExecutionResult) {
    val authoringInk = SkillTokens.current
    var expanded by remember(result.id) { mutableStateOf(false) }
    val response = result.executorResponse
    if (response.isBlank()) {
        SkillText("Ответ исполнителя не сохранён.", color = authoringInk.FieldMuted, size = ReportTextSize)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            DisableSelection { RuleDisclosure("Ответ исполнителя", expanded) { expanded = !expanded } }
            if (expanded) SkillMarkdown(response)
        }
    }
}

@Composable
private fun SkillReportSummary(result: ExecutionResult) {
    val authoringInk = SkillTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillText("Проверки", Modifier.semantics { heading() }, bold = true)
            if (result.verification == ExecutionResult.Verification.Verified) {
                SkillText("Сборка и проверка интерфейса завершены", size = ReportTextSize)
            }
            OutcomeDetails(result)
            val restoration = if (result.workspaceRestored) "Окружение восстановлено"
            else "Восстановление не подтверждено"
            SkillText(restoration, size = ReportTextSize, color = authoringInk.QueueStatusInk)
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
    val workspaceInk = WorkspaceColors.current
    val authoringInk = SkillTokens.current
    val surface = when {
        added -> workspaceInk.DiffAddedSurface
        removed -> workspaceInk.DiffDeletedSurface
        else -> authoringInk.CodeSurface
    }
    val ink = when {
        added -> workspaceInk.DiffAddedInk
        removed -> workspaceInk.DiffDeletedInk
        else -> authoringInk.MatrixInk
    }
    AuroraText(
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
                SkillText("Файлы этого повтора не сохранены.")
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
    val authoringInk = SkillTokens.current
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
            size = ReportTextSize, color = authoringInk.FieldMuted)
    }
    result.checks.forEach { SkillText("• $it", size = ReportTextSize) }
}
