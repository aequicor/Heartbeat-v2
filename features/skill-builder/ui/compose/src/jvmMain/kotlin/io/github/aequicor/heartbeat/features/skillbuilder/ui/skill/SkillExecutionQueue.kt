package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.canResumeRun
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.reassessment
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

private const val QueueInsetFraction = 0.04f

@Composable
internal fun ExecutionQueue(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit,
    onLog: () -> Unit = {},
) {
    val running = state.busy != null && state.failure == null
    val manual = state.waiting != null || state.editingResult != null
    val reason = startBlockReason(state, input)
    var confirm by remember(input.id, state.run?.id) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val plan = state.queuePlan ?: input
        val last = state.lastVisibleResult(plan)
        val finished = state.seriesFinished(last, running)
        val newSeries: (() -> Unit)? = if (finished && reason == null) ({ confirm = true }) else null
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val inset = queueInset(maxWidth, scale)
        Column(
            Modifier.widthIn(max = SkillTokens.QueueMaxWidth).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(inset, inset.coerceAtMost(SkillTokens.QueueMainTop), inset, SkillTokens.PageBottomInset),
            verticalArrangement = Arrangement.spacedBy(SkillTokens.QueueGroupGap),
        ) {
            QueueSeriesActions(state, finished, onAction)
            QueuePreparation(state, input, onLog)
            for (variant in plan.executionVariants) {
                key(plan.id, variant?.id) {
                    QueueVariant(state, plan, variant, onRequests, onAction, newSeries)
                }
            }
            if (input.project != ":unbound:" && last == null) {
                QueuePolicy(input.conflictPolicy)
            }
        }
        if (finished && !manual) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(Layout.ContentInset),
                horizontalArrangement = Arrangement.SpaceBetween) {
                SkillFloatingButton("Назад", { onAction(SkillAction.Navigate(Step.Criteria)) }, primary = false)
                SkillFloatingButton("К сравнению", { onAction(SkillAction.Navigate(Step.Comparison)) })
            }
        } else if (showQueueFooter(running, manual, newSeries)) {
            QueueFooter(running, reason == null, reason, onAction, {
                if (state.run != null) confirm = true else onAction(SkillAction.Start)
            }, Modifier.align(Alignment.BottomCenter))
        }
    }
    if (confirm) ConfirmNewRun({ confirm = false }) { onAction(SkillAction.Start) }
}

private fun showQueueFooter(running: Boolean, manual: Boolean, newSeries: (() -> Unit)?): Boolean =
    running || !manual && newSeries == null

private fun SkillState.lastVisibleResult(plan: Experiment): ExecutionResult? =
    run?.takeIf { !seriesStarting && it.inputs.sameInputs(plan) }?.results?.lastOrNull()

internal fun queueInset(width: Dp, scale: Float): Dp =
    if (width < SkillTokens.QueueCompact * scale) SkillTokens.QueueCompactInset
    else (width * QueueInsetFraction).coerceIn(SkillTokens.PageInset, SkillTokens.QueueMaxInset)

@Composable
private fun QueueSeriesActions(state: SkillState, finished: Boolean, onAction: (SkillAction) -> Unit) {
    // Completed runs expose these actions in the last repeat's menu.
    val actions = if (finished || state.editingResult != null) listOf() else {
        listOfNotNull(state.continuation, state.reassessment)
    }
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
    onNewSeries: (() -> Unit)?,
) {
    val authoringInk = SkillTokens.current
    val id = variant?.id ?: "baseline"
    val name = variant?.name ?: "Исходное окружение"
    // While a new series starts, it has no snapshot yet: an earlier series must not pose as its results.
    val snapshot = state.run?.takeIf {
        !state.seriesStarting && (it.inputs.sameInputs(input) || state.busy != null)
    }
    val results = snapshot?.results.orEmpty().filter { it.environment == id }
    val planned = if (snapshot == null) input.repeats else checkNotNull(state.visibleRepeats(id))
    val position = input.hypotheses.indexOfFirst { it.id == id } + 1
    val note = variant?.throughRepeatLimit?.let { limit ->
        val remaining = limit - (snapshot?.spentRounds?.get(id) ?: 0)
        state.throughProgress(id, input, results, remaining)
    }
    Column(verticalArrangement = Arrangement.spacedBy(SkillTokens.HeaderRowGap)) {
        var expanded by remember(id) { mutableStateOf(true) }
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else SkillTokens.QueueChevronClosed),
                authoringInk.QueueSecondary, SkillTokens.QueuePrimaryIcon)
            QueueHeading(name, position, note, snapshot?.let { results.count { row -> row.restored } }, planned)
        }
        if (expanded) repeat(planned) { index ->
            val number = index + 1
            val row = results.firstOrNull { it.number == number }
            val active = state.activeInQueue(id, number)
            val version = row?.variant ?: state.activeVariant?.takeIf { active } ?: variant
            val last = row != null && row.id == snapshot?.results?.lastOrNull()?.id
            QueueRepeat(state, input, id, version, number, row, onRequests, onAction, onNewSeries.takeIf { last })
        }
    }
}

@Composable
private fun QueueHeading(
    name: String,
    position: Int,
    note: String?,
    completed: Int?,
    planned: Int,
) {
    val authoringInk = SkillTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Layout.ControlGap)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(SkillTokens.NavigationActionGap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap),
            ) {
                HbIcon(HbIconGlyph.Branch, tint = authoringInk.QueueSecondary, size = SkillTokens.QueuePrimaryIcon)
                SkillText(if (position > 0) "Гипотеза $position" else "Контрольный прогон",
                    size = 12, color = authoringInk.QueueSecondary)
            }
            if (note != null) SkillText("·   Сквозная   ·   $note", size = 12, color = authoringInk.QueueSubtle)
            if (completed != null && planned > 1) {
                SkillText("·   $completed/$planned", size = 12, color = authoringInk.QueueSecondary)
            }
        }
        BoxWithConstraints {
            val compact = maxWidth < SkillTokens.QueueStacked * LocalDensity.current.fontScale
            SkillText(name, bold = true, size = if (compact) 15 else 18, color = authoringInk.QueueText)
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
        else -> "Лимит доработок $limit"
    }
}

/** An assessed last repeat does not finish the series while the remaining queue can still be continued. */
private fun SkillState.seriesFinished(last: ExecutionResult?, running: Boolean): Boolean =
    last?.restored == true && editingResult == null && !running && !canResumeRun

private fun SkillState.activeInQueue(id: String, number: Int): Boolean =
    activeEnvironment == id && activeRepeat == number && busy != null
