package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review.Decision
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun QueueRepeat(
    state: SkillState,
    plan: Experiment,
    environment: String,
    variant: Hypothesis?,
    number: Int,
    result: ExecutionResult?,
    onRequests: () -> Unit,
    onAction: (SkillAction) -> Unit,
    onNewSeries: (() -> Unit)?,
) {
    val active = state.isActiveRepeat(environment, number, result)
    val review = state.isManualReview(result) && !active
    val name = variant?.name ?: "Исходное окружение"
    val changes = state.manualChanges.takeIf { review }.orEmpty()
    val decision = remember(result?.id, changes) { ReviewSelection(changes) }
    val send: (Decision) -> Unit = { decision.request(checkNotNull(result).id, it, onAction) }
    var showLog by remember(state.run?.id, environment, number) { mutableStateOf(false) }
    var opened by remember(state.run?.id, number, review) { mutableStateOf(review) }
    val expanded = active || opened
    Column(Modifier.repeatCard(active || review)) {
        RepeatHeader(state, plan, environment, variant, number, result, active, expanded,
            { if (!active) opened = !opened }, { showLog = true }, onAction, send)
        when {
            active -> ActiveRepeat(state, variant, number, plan, environment, onRequests)
            result != null && review -> {
                QueueDivider()
                RepeatReview(state, result, variant, changes, decision.files, { decision.files = it }, onAction, send)
            }
            result?.restored == true -> {
                QueueDivider()
                RepeatOutcome(state, result, onAction, onNewSeries)
            }
        }
        if (expanded) {
            QueueDivider()
            QueuePhases(state, result, active, review)
        }
    }
    ConfirmReviewSelection(decision, onAction)
    if (showLog) {
        QueueLog(
            "$name · ${state.repeatLabel(environment, number)}", environment, number, state, onAction,
            { showLog = false; onRequests() }, { showLog = false },
        )
    }
}

private fun SkillState.isManualReview(result: ExecutionResult?): Boolean =
    result != null && (result.id == waiting?.id || result.id == editingResult?.id)

private fun SkillState.isActiveRepeat(environment: String, number: Int, result: ExecutionResult?): Boolean =
    busy != null && !seriesStarting && activeEnvironment == environment && activeRepeat == number &&
        result?.restored != true

@Composable
@ReadOnlyComposable
private fun Modifier.repeatCard(highlighted: Boolean): Modifier {
    val shape = WorkspaceShapes.rounded(Tokens.QueueCardRadius)
    return fillMaxWidth().then(if (highlighted) Modifier.shadow(Tokens.QueueCardElevation, shape) else Modifier)
        .clip(shape).background(Tokens.current.Canvas)
        .border(Layout.Stroke, if (highlighted) Tokens.current.QueueEdge else Tokens.current.Outline, shape)
}

@Composable
private fun ActiveRepeat(
    state: SkillState,
    variant: Hypothesis?,
    number: Int,
    plan: Experiment,
    environment: String,
    onRequests: () -> Unit,
) {
    val authoringInk = Tokens.current
    Column {
        if (state.requests.isNotEmpty()) {
            QueueButton("Открыть запрос", onRequests, Modifier.padding(Layout.Space))
            return@Column
        }
        val phase = state.phase
        if (phase != SkillState.Phase.Execute && phase != SkillState.Phase.Evaluate) return@Column
        val assessing = phase == SkillState.Phase.Evaluate
        val armed = (state.current ?: plan).hasBreakpoint(environment, number, plan.repeats)
        val version = variant?.let { "Версия ${it.version} · " }.orEmpty()
        val copy = if (assessing) {
            "Оценщик проверяет сохранённый результат в отдельной копии проекта."
        } else {
            val next = if (armed) "Очередь остановится перед оценкой." else "Оценка начнётся автоматически."
            "${version}Повтор $number. $next"
        }
        QueueDivider()
        Column(
            Modifier.fillMaxWidth().background(authoringInk.QueueSurface)
                .padding(horizontal = Tokens.QueueCardPadding, vertical = Tokens.QueueReviewInset),
            verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
        ) {
            SkillText(if (assessing) "Оценка результатов" else "Исполнитель работает", bold = true)
            SkillText(copy, size = 13, color = authoringInk.QueueSecondary)
        }
    }
}

@Composable
private fun QueueDivider() {
    val authoringInk = Tokens.current
    Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(authoringInk.Outline))
}

@Composable
private fun RepeatHeader(
    state: SkillState,
    plan: Experiment,
    environment: String,
    variant: Hypothesis?,
    number: Int,
    result: ExecutionResult?,
    active: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onLog: () -> Unit,
    onAction: (SkillAction) -> Unit,
    onDecision: (Decision) -> Unit,
) {
    val authoringInk = Tokens.current
    val waiting = !active && result != null && result.id == state.waiting?.id
    val input = state.current ?: plan
    val armed = input.hasBreakpoint(environment, number, plan.repeats)
    val assessed = !active && result?.restored == true && result.review == null &&
        result.displayFailure == null && result.assessmentGap() == null
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val small = maxWidth < Tokens.QueueCompact * scale
        val showTime = maxWidth >= Tokens.QueueStacked * scale
        val inset = if (small) Layout.FrameStroke else Tokens.NavigationActionGap
        Row(
            Modifier.fillMaxWidth().heightIn(min = Tokens.QueueRowMin)
                .padding(horizontal = inset, vertical = Layout.SmallGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.FrameStroke),
        ) {
            Breakpoint(input, environment, variant?.name ?: "Исходное окружение", number, plan.repeats, onAction)
            RepeatDisclosure(
                number, variant?.version, statusLabel(state, result, active, armed), waiting, assessed, expanded,
                onExpand, Modifier.weight(1f))
            val elapsed = result?.elapsedMillis
            if (elapsed != null && showTime) {
                QueueTimer()
                SkillText(elapsed.durationText(), Modifier.padding(horizontal = Layout.ControlGap),
                    size = 12, color = authoringInk.QueueSecondary)
            }
            if (active || result != null) SkillIcon(HbIconGlyph.Message, "Работа агента", onLog)
            RepeatMenu(state, plan, environment, number, result, waiting, onAction, onDecision)
        }
    }
}

@Composable
private fun RepeatDisclosure(
    number: Int,
    version: Int?,
    status: String,
    waiting: Boolean,
    assessed: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val shape = workspaceShapes.rounded(Tokens.QueueButtonRadius)
    FlowRow(
        modifier.skillFocus().clip(shape)
            .then(if (hovered) Modifier.background(authoringInk.ControlSurface) else Modifier)
            .then(if (focused) Modifier.border(Layout.FrameStroke, authoringInk.HeaderGeneration, shape) else Modifier)
            .semantics { stateDescription = if (expanded) "Этапы раскрыты" else "Этапы свёрнуты" }
            .clickable(source, null, role = Role.Button, onClick = onToggle)
            .heightIn(min = Tokens.HeaderControlHeight).padding(Tokens.CompactGap),
        horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderRowGap),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Tokens.HeaderGap),
        ) {
            SkillText("Повтор $number", bold = true, color = authoringInk.QueueText)
            if (version != null) {
                SkillText("·", size = 13, color = authoringInk.QueueInactive)
                SkillText("Версия $version", size = 13, color = authoringInk.QueueSecondary)
            }
            HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else Tokens.QueueChevronClosed),
                tint = authoringInk.QueueSecondary, size = Tokens.QueuePrimaryIcon)
        }
        if (waiting) {
            Row(
                Modifier.background(authoringInk.BreakpointSurface, workspaceShapes.rounded(Tokens.QueuePillRadius))
                    .padding(horizontal = Layout.Space, vertical = Tokens.QueuePillPadding),
                horizontalArrangement = Arrangement.spacedBy(Tokens.CompactGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QueuePause(authoringInk.BreakpointInk, Tokens.HeaderRowGap)
                SkillText(status, size = 12, color = authoringInk.BreakpointInk, bold = true)
            }
        } else if (assessed) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            ) {
                HbIcon(HbIconGlyph.Check, tint = authoringInk.QueueSuccess, size = Tokens.QueueClockSize)
                SkillText(status, size = 12, color = authoringInk.QueueSuccess)
            }
        } else {
            SkillText(status, size = 12, color = authoringInk.QueueSecondary)
        }
    }
}

private fun statusLabel(state: SkillState, result: ExecutionResult?, active: Boolean, armed: Boolean): String {
    val failure = result?.displayFailure
    return when {
        active && state.requests.isNotEmpty() -> "Ожидает ответа"
        active -> state.phase.activeLabel()
        result?.review == ExecutionResult.Review.Waiting -> "На брейкпоинте"
        failure != null -> failure.queueStatus()
        result == null -> if (armed) "Брейкпоинт установлен" else "В очереди"
        !result.restored -> "Прервано"
        result.review == ExecutionResult.Review.Kept -> "Сохранено"
        result.review != null -> "Без оценки"
        else -> result.assessmentGap() ?: "Оценено"
    }
}

private fun SkillState.Phase?.activeLabel(): String = when (this) {
    SkillState.Phase.Evaluate -> "Оценка"
    else -> this?.label ?: "Подготовка"
}

private fun ExecutionResult.Failure.queueStatus(): String = when (kind) {
    ExecutionResult.Failure.Kind.Cancelled -> "Остановлено · ${stage.label}"
    ExecutionResult.Failure.Kind.Interrupted -> "Прервано"
    ExecutionResult.Failure.Kind.Error -> "Ошибка · ${stage.label}"
}
