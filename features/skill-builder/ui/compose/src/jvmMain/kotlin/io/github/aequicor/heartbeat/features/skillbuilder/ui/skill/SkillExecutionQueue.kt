package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.reassessment
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface

private const val QueueLabelSize = 13
private const val PlaySize = 17
private const val ExpandedAngle = 180f

@Composable
internal fun ExecutionQueue(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onLog: () -> Unit = {},
) {
    val running = state.busy != null && state.failure == null
    val reason = startBlockReason(state, input)
    var confirm by remember(input.id, state.run?.id) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = SkillTokens.PageMaxWidth + SkillTokens.PageInset * 2).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    SkillTokens.PageInset, SkillTokens.PageInset, SkillTokens.PageInset, SkillTokens.PageBottomInset,
                ),
            verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
        ) {
            val actions = listOfNotNull(state.continuation, state.reassessment)
            if (actions.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Layout.Space),
                    verticalArrangement = Arrangement.spacedBy(Layout.Space),
                ) {
                    actions.forEachIndexed { index, item ->
                        SkillButton(item.label, { onAction(item.action) }, primary = index == 0)
                    }
                }
            }
            if (state.savedForNextRun) {
                SkillText("Новые версии сохранены для следующего запуска. Здесь показана исходная серия.", size = 13)
            }
            QueuePreparation(state, input, onLog)
            val series = state.run?.inputs?.takeIf { state.seriesRunning || state.savedForNextRun } ?: input
            for (variant in series.executionVariants) QueueVariant(state, series, variant, onRequests, onAction)
            if (input.project != ":unbound:") {
                val policyNote = when (input.conflictPolicy) {
                    ConflictPolicy.Stop ->
                        "При изменениях в папке серия приостановится и предложит выбор."
                    ConflictPolicy.ContinueAndRestore ->
                        "После серии папка вернётся к исходному состоянию."
                    ConflictPolicy.ContinueAndKeep ->
                        "Изменения останутся и станут новым исходным состоянием."
                }
                SkillText(
                    policyNote,
                    size = QueueLabelSize,
                    color = SkillTokens.FieldMuted,
                )
            }
        }
        QueueFooter(running, reason == null, reason, onAction, {
            if (state.run != null) confirm = true else onAction(SkillAction.Start)
        }, Modifier.align(Alignment.BottomCenter))
    }
    if (confirm) ConfirmNewRun({ confirm = false }) { onAction(SkillAction.Start) }
}

@Composable
private fun QueueFooter(
    running: Boolean,
    ready: Boolean,
    reason: String?,
    onAction: (SkillAction) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = SkillTokens.FooterHeight)
            .padding(horizontal = Layout.DesktopWorkContentInset, vertical = Layout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkillFloatingButton(
            "←  Назад",
            { onAction(SkillAction.Navigate(Step.Criteria)) },
            Modifier.width(SkillTokens.QueueBackWidth),
            primary = false,
        )
        Spacer(Modifier.weight(1f))
        val action = if (running) "Остановить" else "Запустить"
        val button: @Composable () -> Unit = {
            SkillFloatingButton(
                action,
                { if (running) onAction(SkillAction.Stop) else onStart() },
                Modifier.width(SkillTokens.QueueRunWidth),
                enabled = running || ready,
                primary = !running,
            )
        }
        if (!running && reason != null) HbTooltip(reason) { button() } else button()
    }
}

@Composable
private fun QueueVariant(
    state: SkillState,
    input: Experiment,
    variant: Hypothesis?,
    onRequests: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    val id = variant?.id ?: "baseline"
    val name = variant?.name ?: "Исходное окружение"
    // While a new series starts, it has no snapshot yet: an earlier series must not pose as its results.
    val snapshot = state.run?.takeIf {
        !state.seriesStarting && (it.inputs.sameInputs(input) || state.busy != null)
    }
    val results = snapshot?.results.orEmpty().filter { it.environment == id }
    val activeNumber = state.activeRepeat.takeIf { state.busy != null && state.activeEnvironment == id }
    val failures = results.count { it.displayFailure != null && it.number != activeNumber }
    val planned = snapshot?.plannedRepeats(id) ?: input.repeats
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueTitleHeight)
                .padding(horizontal = Layout.ContentInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText(name, Modifier.weight(1f), bold = true, size = QueueLabelSize)
            if (snapshot != null) {
                val completed = results.count { it.restored }
                val suffix = if (failures > 0) " · ошибок $failures" else ""
                SkillText("$completed/$planned$suffix", size = QueueLabelSize)
            }
        }
        variant?.throughRepeatLimit?.let { limit ->
            val note = state.throughProgress(id, input, results, limit)
            SkillText(note, Modifier.padding(horizontal = Layout.ContentInset),
                size = QueueLabelSize, color = SkillTokens.QueueStatusInk)
        }
        repeat(planned) { index ->
            val number = index + 1
            val result = results.firstOrNull { it.number == number }
            val version = state.variantForRepeat(id, number, result)
            QueueRepeat(state, id, version?.name ?: name, number, result, onRequests, onAction)
        }
    }
}

private fun SkillState.throughProgress(
    id: String,
    input: Experiment,
    results: List<ExecutionResult>,
    limit: Int,
): String {
    val completed = results.count { it.restored } / input.repeats
    val active = if (activeEnvironment == id) (activeRepeat - 1) / input.repeats else 0
    return when {
        run?.takeIf { !seriesStarting && (it.inputs.sameInputs(input) || busy != null) }?.isStable(id) ==
            true -> "Стабильный результат без регрессий"
        completed > limit -> "Достигнут лимит сквозных повторов"
        active > 0 -> "Сквозной повтор $active из $limit"
        completed > 1 -> "Завершено сквозных повторов · ${completed - 1} из $limit"
        else -> "Лимит сквозных повторов · $limit"
    }
}

@Composable
@Suppress("CyclomaticComplexMethod") // One row composes live, saved, failed and interrupted states.
private fun QueueRepeat(
    state: SkillState,
    environment: String,
    name: String,
    number: Int,
    result: ExecutionResult?,
    onRequests: () -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    var showLog by remember(state.run?.id, environment, number) { mutableStateOf(false) }
    val completed = result?.restored == true
    val active = !completed && state.busy != null && !state.seriesStarting &&
        state.activeEnvironment == environment && state.activeRepeat == number
    val failure = result?.displayFailure?.takeUnless { active }
    val interrupted = result != null && !completed && !active
    var manualExpanded by remember(environment, number) { mutableStateOf(false) }
    val expanded = active || manualExpanded
    val status = queueStatus(state, result, active)
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueRowHeight)
                .background(if (active) surface else SkillTokens.Canvas, shape)
                .padding(end = Layout.ContentInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RepeatDisclosure(
                state.repeatLabel(environment, number), completed, interrupted, failure, expanded, status,
                { if (!active) manualExpanded = !manualExpanded }, Modifier.weight(1f),
            )
            Box(Modifier.width(SkillTokens.QueueLogSlot), contentAlignment = Alignment.CenterEnd) {
                if (active || completed || interrupted) {
                    SkillIcon(HbIconGlyph.Message, "Работа агента") { showLog = true }
                }
            }
        }
        if (active && state.requests.isNotEmpty()) SkillButton("Открыть запрос", onRequests)
        if (showLog) {
            QueueLog(
                "$name · ${state.repeatLabel(environment, number)}", environment, number, state, onAction,
                {
                    showLog = false
                    onRequests()
                },
                { showLog = false },
            )
        }
        if (expanded) QueuePhases(state.phase, result, active) { showLog = true }
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(line))
    }
}

@Composable
private fun RepeatDisclosure(
    label: String,
    completed: Boolean,
    interrupted: Boolean,
    failure: ExecutionResult.Failure?,
    expanded: Boolean,
    status: String?,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    Row(
        modifier.heightIn(min = SkillTokens.QueueRowHeight).skillFocus().clip(shape)
            .then(if (hovered) Modifier.background(surface) else Modifier)
            .then(if (focused) Modifier.border(Layout.FrameStroke, SkillTokens.MatrixMarker, shape) else Modifier)
            .semantics { stateDescription = if (expanded) "Этапы раскрыты" else "Этапы свёрнуты" }
            .clickable(source, LocalIndication.current, role = Role.Button, onClick = onToggle)
            .padding(start = Layout.ContentInset, end = Layout.ControlGap),
        horizontalArrangement = Arrangement.spacedBy(SkillTokens.NavigationActionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            completed -> HbIcon(HbIconGlyph.Check, tint = SkillTokens.Ink, size = Layout.DesktopWorkIconColumn)
            failure != null -> HbIcon(
                if (failure.kind != ExecutionResult.Failure.Kind.Error) {
                    HbIconGlyph.Stop
                } else {
                    HbIconGlyph.ShieldAlert
                },
                tint = if (failure.kind != ExecutionResult.Failure.Kind.Error) Colors.Warning else Colors.Error,
                size = Layout.DesktopWorkIconColumn,
            )
            interrupted -> HbIcon(HbIconGlyph.Stop, tint = Colors.Warning, size = Layout.DesktopWorkIconColumn)
            else -> SkillText("▷", size = PlaySize, color = SkillTokens.MatrixMarker)
        }
        SkillText(label, Modifier.weight(1f), size = QueueLabelSize)
        if (status != null) SkillText(status, size = QueueLabelSize, color = SkillTokens.QueueStatusInk)
        HbIcon(
            HbIconGlyph.ChevronDown,
            Modifier.rotate(if (expanded) ExpandedAngle else 0f),
            tint = SkillTokens.QueueStatusInk,
            size = Layout.PaneGap,
        )
    }
}

private fun queueStatus(state: SkillState, result: ExecutionResult?, active: Boolean): String? {
    val failure = result?.displayFailure
    return when {
        active && state.requests.isNotEmpty() -> "Ожидает ответа"
        active -> state.phase?.label ?: "Подготовка"
        failure != null -> failure.queueLabel()
        result?.restored == true -> result.completedLabel()
        result != null -> "Прервано"
        state.busy != null -> "В очереди"
        else -> null
    }
}

private fun ExecutionResult.Failure.queueLabel(): String = when (kind) {
    ExecutionResult.Failure.Kind.Cancelled -> "Остановлено · ${stage.label}"
    ExecutionResult.Failure.Kind.Interrupted -> "Прервано"
    ExecutionResult.Failure.Kind.Error -> "Ошибка · ${stage.label}"
}

private fun ExecutionResult.completedLabel(): String {
    if (variant == null) return assessmentGap() ?: "Завершено"
    val score = quality?.let { "${it.skillPoints()}%" } ?: assessmentGap() ?: "Нет оценки"
    return if (regressions.isEmpty()) score else "$score · регрессий ${regressions.size}"
}

@Composable
private fun QueuePhases(
    current: SkillState.Phase?,
    result: ExecutionResult?,
    active: Boolean,
    onDetails: () -> Unit,
) {
    val completed = result?.restored == true
    val failure = result?.displayFailure?.takeUnless { active }
    val gap = result?.takeIf { completed }?.assessmentGap()
    Column(Modifier.padding(start = SkillTokens.QueueStepInset, bottom = Layout.Space)) {
        SkillState.Phase.entries.forEach { phase ->
            if (phase == SkillState.Phase.Evaluate && gap != null) {
                SkillText("—   ${phase.label} · $gap", Modifier.padding(Layout.Space), size = QueueLabelSize)
                return@forEach
            }
            val prior = phase.ordinal < (current?.ordinal ?: -1)
            val mark = when {
                completed || active && prior -> "✓"
                active && phase == current -> "●"
                else -> "○"
            }
            SkillText("$mark   ${phase.label}", Modifier.padding(Layout.Space), size = QueueLabelSize)
        }
        if (failure != null) {
            val ink = if (failure.kind == ExecutionResult.Failure.Kind.Error) Colors.Error else Colors.Warning
            SkillText(
                failure.queueLabel(),
                Modifier.padding(Layout.Space),
                bold = true,
                size = QueueLabelSize,
                color = ink,
            )
            SkillText(failure.message, Modifier.padding(horizontal = Layout.Space), size = QueueLabelSize)
            SkillButton("Журнал и разбор", onDetails)
        }
    }
}

private fun SkillState.variantForRepeat(id: String, number: Int, result: ExecutionResult?): Hypothesis? {
    val current = activeEnvironment == id && activeRepeat == number
    return if (current && busy != null) activeVariant ?: result?.variant
    else result?.variant ?: activeVariant?.takeIf { current }
}
