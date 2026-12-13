package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as Tokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import kotlinx.coroutines.delay

private const val BodySize = 13
private const val CaptionSize = 12
private const val CopyFeedbackMillis = 1_800L
private const val StageSize = 11
private val FailureShape = RoundedCornerShape(Tokens.ControlRadius)

internal enum class SkillStatusTone { Neutral, Info, Success, Warning, Error }

internal data class SkillStatus(
    val tone: SkillStatusTone,
    val title: String,
    val detail: String? = null,
    val retry: SkillAction? = null,
    val details: Boolean = false,
)

internal fun SkillState.status(): SkillStatus {
    val snapshot = run
    val interrupted = snapshot?.results.orEmpty().count { it.displayFailure != null }
    val explained = snapshot?.results.orEmpty().count { it.failure != null }
    val total = snapshot?.inputs?.total ?: 0
    val completed = snapshot?.completed ?: 0
    val problem = failure
    return when {
        busy != null -> SkillStatus(
            SkillStatusTone.Info,
            "Идёт работа",
            listOfNotNull(busy, phase?.label).joinToString(" · "),
        )
        problem != null -> SkillStatus(
            SkillStatusTone.Error,
            "Ошибка · ${problem.stage.label}",
            problem.message,
            retry,
            details = true,
        )
        blocked -> SkillStatus(
            SkillStatusTone.Warning,
            "Нужна проверка окружения",
            "Запуск и применение приостановлены до подтверждения восстановления.",
        )
        interrupted > 0 -> SkillStatus(
            SkillStatusTone.Warning,
            "Незавершённые повторы · $interrupted",
            "Завершено $completed из $total",
            details = explained > 0,
        )
        snapshot != null && total > 0 -> SkillStatus(
            SkillStatusTone.Success,
            "Серия завершена · $completed из $total",
        )
        else -> SkillStatus(SkillStatusTone.Neutral, "Готово")
    }
}

internal fun SkillState.failureLog(): List<String> {
    val problem = failure
    if (problem != null) return log.ifEmpty { listOf(problem.logLine) }
    val saved = run?.results?.lastOrNull { it.displayFailure != null }
    val display = saved?.displayFailure
    return saved?.log.orEmpty().ifEmpty { display?.let { listOf(it.logLine) } ?: log }
}

internal fun SkillState.failureForDetails(): ExecutionResult.Failure? =
    failure ?: run?.results?.lastOrNull { it.displayFailure != null }?.displayFailure

@Composable
@Suppress("CyclomaticComplexMethod") // The bar selects one of the run states and its available actions.
internal fun SkillStatusBar(
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onLog: () -> Unit,
    onDetails: () -> Unit,
) {
    val status = state.status()
    val ink = when (status.tone) {
        SkillStatusTone.Error -> Colors.Error
        SkillStatusTone.Warning -> Colors.Warning
        SkillStatusTone.Success -> Tokens.Ink
        SkillStatusTone.Info -> Tokens.Ink
        SkillStatusTone.Neutral -> Tokens.HeaderMuted
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Tokens.ActionHeight).background(Tokens.ControlSurface)
            .padding(horizontal = Layout.ContentInset, vertical = Layout.SmallGap)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        Box(Modifier.size(Tokens.StatusDot).clip(CircleShape).background(ink))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText(status.title, bold = true, size = CaptionSize, color = ink)
            status.detail?.let {
                SkillText(it, size = CaptionSize, color = Tokens.HeaderMuted)
            }
        }
        if (status.details) {
            SkillButton("Подробнее", onDetails)
        }
        if (status.retry != null && state.busy == null) {
            SkillButton("Повторить", { onAction(status.retry) }, primary = true)
        }
        if (state.busy != null) {
            SkillButton("Журнал", onLog)
        } else if (status.details && state.run != null) {
            SkillButton("К сравнению", { onAction(SkillAction.Navigate(Step.Comparison)) })
        } else if (state.run?.results?.any { it.displayFailure != null } == true) {
            SkillButton("К сравнению", { onAction(SkillAction.Navigate(Step.Comparison)) })
        } else if (state.blocked) {
            SkillButton("Проверить", { onAction(SkillAction.Check) })
        }
    }
}

@Composable
@Suppress("NoNullableLambdaWithDefaultNull", "CyclomaticComplexMethod") // Optional actions and disclosures.
internal fun SkillFailurePanel(
    failure: ExecutionResult.Failure,
    modifier: Modifier = Modifier,
    retry: SkillAction? = null,
    retryLabel: String = "Повторить",
    onAction: ((SkillAction) -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
) {
    val cancelled = failure.kind == ExecutionResult.Failure.Kind.Cancelled
    val interrupted = failure.kind == ExecutionResult.Failure.Kind.Interrupted
    val ink = if (cancelled || interrupted) Colors.Warning else Colors.Error
    val shape = FailureShape
    var technical by remember(failure) { mutableStateOf(false) }
    Column(
        modifier.fillMaxWidth().clip(shape).background(Tokens.NoticeSurface)
            .border(Layout.Stroke, Tokens.Outline, shape).padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        ) {
            HbIcon(
                if (cancelled || interrupted) HbIconGlyph.Stop else HbIconGlyph.ShieldAlert,
                tint = ink,
                size = Layout.PaneGap,
            )
            SkillText(
                failureTitle(failure),
                Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                bold = true,
                size = BodySize,
                color = ink,
            )
            if (failure.at.isNotBlank()) SkillText(failure.at, size = StageSize, color = Tokens.FieldMuted)
        }
        SkillText(failure.message, size = BodySize)
        failure.hint?.let {
            SkillText("Что делать: $it", size = CaptionSize, color = Tokens.HeaderMuted)
        }
        if (failure.technical.isNotBlank()) {
            DisableSelectionRule("Технические детали", technical) { technical = !technical }
            if (technical) SkillCode(failure.technical)
        }
        if ((retry != null && onAction != null) || onDetails != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                if (retry != null && onAction != null) SkillButton(retryLabel, { onAction(retry) }, primary = true)
                if (onDetails != null) SkillButton("Журнал и разбор", onDetails)
            }
        }
    }
}

@Composable
private fun DisableSelectionRule(label: String, expanded: Boolean, onToggle: () -> Unit) {
    androidx.compose.foundation.text.selection.DisableSelection {
        RuleDisclosure(label, expanded, onToggle)
    }
}

@Composable
@Suppress("DEPRECATION") // The wizard uses the common clipboard API on Desktop.
internal fun SkillFailureDialog(
    failure: ExecutionResult.Failure,
    log: List<String>,
    retry: SkillAction?,
    onAction: (SkillAction) -> Unit,
    onClose: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableIntStateOf(0) }
    var copyFailed by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied > 0) {
            delay(CopyFeedbackMillis)
            copied = 0
        }
    }
    val text = report(failure, log)
    SkillDialog(failureTitle(failure), onClose) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        ) {
            SkillFailurePanel(failure, retry = retry, onAction = onAction)
            SkillText("Журнал", bold = true, size = BodySize)
            SelectionContainer {
                SkillCode(log.joinToString("\n").ifBlank { "Журнал не сохранён." })
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = Layout.ContentInset),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (copyFailed) SkillText("Не удалось скопировать", size = CaptionSize, color = Colors.Error)
            else if (copied > 0) SkillText("Скопировано", size = CaptionSize, color = Tokens.HeaderMuted)
            Box(Modifier.weight(1f))
            SkillButton(if (copied > 0) "Скопировано" else "Скопировать журнал", {
                val failed = runCatching { clipboard.setText(AnnotatedString(text)) }.isFailure
                copyFailed = failed
                copied = if (failed) 0 else copied + 1
            })
        }
    }
}

private fun report(failure: ExecutionResult.Failure, log: List<String>): String = buildString {
    appendLine(failure.logLine)
    failure.hint?.let { appendLine("Что делать: $it") }
    if (failure.technical.isNotBlank()) {
        appendLine()
        appendLine(failure.technical)
    }
    if (log.isNotEmpty()) {
        appendLine()
        appendLine("Журнал:")
        log.forEach(::appendLine)
    }
}

private fun failureTitle(failure: ExecutionResult.Failure): String {
    val label = when (failure.kind) {
        ExecutionResult.Failure.Kind.Cancelled -> "Остановлено"
        ExecutionResult.Failure.Kind.Interrupted -> "Прервано"
        ExecutionResult.Failure.Kind.Error -> "Ошибка"
    }
    return if (failure.kind == ExecutionResult.Failure.Kind.Interrupted &&
        failure.stage == ExecutionResult.Failure.Stage.Unknown
    ) {
        label
    } else {
        "$label · ${failure.stage.label}"
    }
}
