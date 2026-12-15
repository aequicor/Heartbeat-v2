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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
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
    val total = snapshot?.planned ?: 0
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
        snapshot?.inputs?.hasThroughHypotheses == true && completed < total -> SkillStatus(
            SkillStatusTone.Warning,
            "Серия остановлена · $completed из $total",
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

private fun SkillState.stopInStatusBar(): Boolean = when (step) {
    Step.Queue, Step.Inputs -> false
    Step.Criteria -> runningStage != SkillState.Stage.Criteria
    Step.Hypotheses, Step.Comparison -> true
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
    onUnlock: () -> Unit,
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
        if (status.retry != null && state.busy == null && !state.blocked) {
            SkillButton("Повторить", { onAction(status.retry) }, primary = true)
        }
        if (state.busy != null) {
            SkillButton("Журнал", onLog)
            if (state.stopInStatusBar()) SkillButton("Остановить", { onAction(SkillAction.Stop) })
        } else if (state.blocked) {
            SkillButton("Разблокировать", onUnlock, primary = true)
        } else if (status.details && state.run != null) {
            SkillButton("К сравнению", { onAction(SkillAction.Navigate(Step.Comparison)) })
        } else if (state.run?.results?.any { it.displayFailure != null } == true) {
            SkillButton("К сравнению", { onAction(SkillAction.Navigate(Step.Comparison)) })
        }
    }
}

@Composable
@Suppress("NoNullableLambdaWithDefaultNull", "CyclomaticComplexMethod") // Optional actions and disclosures.
internal fun SkillFailurePanel(
    failure: ExecutionResult.Failure,
    modifier: Modifier = Modifier,
    retryLabel: String = "Повторить",
    onRetry: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
    onUnlock: (() -> Unit)? = null,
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
        if (onRetry != null || onDetails != null || onUnlock != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                if (onRetry != null) SkillButton(retryLabel, onRetry, primary = true)
                if (onUnlock != null) SkillButton("Разблокировать папку", onUnlock)
                if (onDetails != null) SkillButton("Журнал и разбор", onDetails)
            }
        }
    }
}

@Composable
internal fun SkillUnlockDialog(
    failure: ExecutionResult.Failure?,
    busy: Boolean,
    canResume: Boolean,
    onResume: () -> Unit,
    onRestore: () -> Unit,
    onRelease: () -> Unit,
    onClose: () -> Unit,
) {
    SkillDialog("Разблокировать папку", onClose) {
        SkillText(
            "Перед разблокировкой убедитесь, что прежний агент больше не меняет файлы проекта. " +
                "После восстановления можно продолжить с первого незавершённого повтора.",
            size = BodySize,
        )
        failure?.message?.let {
            SkillText("Изменения, которые мешают восстановлению:", size = CaptionSize, color = Tokens.HeaderMuted)
            SkillCode(it)
        }
        if (canResume) {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                SkillText("Продолжить оценку", bold = true, size = BodySize)
                SkillText(
                    "Оценить текущие файлы, затем вернуть папку к baseline. Правки агента сохранятся в результате.",
                    size = CaptionSize,
                    color = Tokens.HeaderMuted,
                )
                SkillButton("Продолжить оценку", onResume, primary = true, enabled = !busy)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText("Восстановить исходное состояние", bold = true, size = BodySize)
            SkillText(
                "Файлы вернутся к baseline, изменения после него будут удалены. Действие нельзя отменить.",
                size = CaptionSize,
                color = Colors.Warning,
            )
            SkillButton("Восстановить исходное состояние", onRestore, primary = true, enabled = !busy)
        }
        Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText("Оставить текущие файлы", bold = true, size = BodySize)
            SkillText(
                "Блокировка снимается без отката, текущее состояние станет новым baseline для следующих запусков.",
                size = CaptionSize,
                color = Tokens.HeaderMuted,
            )
            SkillButton("Оставить файлы и разблокировать", onRelease, enabled = !busy)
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
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Layout.ContentInset),
        ) {
            SkillFailurePanel(failure, onRetry = retry?.let { action -> { onAction(action) } })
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
