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
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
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
) {
    val running = state.busy != null
    val path = state.projects.firstOrNull { it.id == input.project }?.path.orEmpty()
    val available = input.engine in state.engines && input.assessmentProfile.engine in state.engines
    val ready = path.isNotBlank() && !state.blocked && input.prompt.isNotBlank() && available
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = SkillTokens.PageMaxWidth + SkillTokens.PageInset * 2).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    SkillTokens.PageInset, SkillTokens.PageInset, SkillTokens.PageInset, SkillTokens.PageBottomInset,
                ),
            verticalArrangement = Arrangement.spacedBy(Layout.PaneGap),
        ) {
            QueueWorkspace(input, path, state, onRequests)
            if (input.engine !in state.engines) {
                SkillText("Выберите доступный движок исполнения в настройках агента.")
            }
            if (input.assessmentProfile.engine !in state.engines) {
                SkillText("Выберите доступный движок оценки в настройках агента.")
            }
            if (input.selected.isEmpty()) SkillText("Будет проверено только исходное окружение.",
                Modifier.padding(horizontal = Layout.ContentInset), color = SkillTokens.FieldMuted)
            for (variant in listOf(null) + input.selected) QueueVariant(state, input, variant, onRequests)
        }
        FooterClearance()
        QueueFooter(running, ready, onAction, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun QueueWorkspace(input: Experiment, path: String, state: SkillState, onRequests: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
    ) {
        if (path.isBlank()) {
            SkillText("Для запуска откройте папку проекта.")
        } else {
            SkillText(path, size = QueueLabelSize, color = SkillTokens.QueueStatusInk)
            SkillText(queueMeta(input), size = QueueLabelSize, color = SkillTokens.QueueStatusInk)
            val snapshot = state.run?.takeIf { it.inputs == input && !state.authoringCriteria }
            SharedCriteria(snapshot, state.authoringCriteria)
            if (state.authoringCriteria && state.requests.isNotEmpty()) SkillButton("Открыть запрос", onRequests)
            if (state.run != null && state.busy == null) {
                SkillText("Новый запуск заменит результаты предыдущего.", bold = true, size = QueueLabelSize)
            }
        }
    }
}

private fun queueMeta(input: Experiment): String {
    val access = when {
        input.writeInProject && input.assessmentWrites -> "Запись в проекте"
        input.writeInProject -> "Исполнитель пишет, оценщик читает"
        input.assessmentWrites -> "Оценщик пишет, исполнитель читает"
        else -> "Только чтение"
    }
    val temporaryChanges = input.writeInProject || input.assessmentWrites ||
        input.selected.any { it.files.isNotEmpty() }
    return buildList {
        add(access)
        add("всего исполнений: ${input.total}")
        add("повторов: ${input.repeats}")
        if (temporaryChanges) add("временные правки откатятся после оценки")
    }.joinToString(" · ")
}

@Composable
private fun SharedCriteria(snapshot: ExecutionSnapshot?, preparing: Boolean) {
    val points = snapshot?.criteria.orEmpty()
    var expanded by remember(snapshot?.id) { mutableStateOf(false) }
    val label = when {
        preparing -> "Один набор для всех вариантов и повторов"
        points.isEmpty() -> "Перед исполнением агент составит общие критерии по задаче и ожиданиям."
        else -> null
    }
    if (label != null) {
        SkillText(label, size = QueueLabelSize, color = SkillTokens.QueueStatusInk)
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            RuleDisclosure("Общие критерии · ${points.size}", expanded, { expanded = !expanded })
            if (expanded) {
                points.forEachIndexed { index, point -> SkillText("${index + 1}. $point", size = QueueLabelSize) }
                SkillText("1 — выполнено · 0,5 — частично · 0 — не выполнено", size = QueueLabelSize,
                    color = SkillTokens.FieldMuted)
            }
        }
    }
}

@Composable
private fun QueueFooter(
    running: Boolean,
    ready: Boolean,
    onAction: (SkillAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = SkillTokens.FooterHeight)
            .padding(horizontal = Layout.DesktopWorkContentInset, vertical = Layout.ContentInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!running) {
            SkillFloatingButton("←  Назад", { onAction(SkillAction.Navigate(Step.Hypotheses)) },
                Modifier.width(SkillTokens.QueueBackWidth), primary = false)
        }
        Spacer(Modifier.weight(1f))
        SkillFloatingButton(
            if (running) "Остановить" else "Запустить",
            { onAction(if (running) SkillAction.Stop else SkillAction.Start) },
            Modifier.width(SkillTokens.QueueRunWidth),
            enabled = running || ready,
            primary = !running,
        )
    }
}

@Composable
private fun QueueVariant(state: SkillState, input: Experiment, variant: Hypothesis?, onRequests: () -> Unit) {
    val id = variant?.id ?: "baseline"
    val name = variant?.name ?: "Исходное окружение"
    val snapshot = state.run?.takeIf { it.inputs == input && !state.authoringCriteria }
    val results = snapshot?.results.orEmpty().filter { it.environment == id && it.restored }
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueTitleHeight)
                .padding(horizontal = Layout.ContentInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText(name, Modifier.weight(1f), bold = true, size = QueueLabelSize)
            if (snapshot != null) SkillText("${results.size}/${input.repeats}", size = QueueLabelSize)
        }
        repeat(input.repeats) { index ->
            val number = index + 1
            val result = results.firstOrNull { it.number == number }
            QueueRepeat(state, id, name, number, result, onRequests)
        }
    }
}

@Composable
private fun QueueRepeat(
    state: SkillState,
    environment: String,
    name: String,
    number: Int,
    result: ExecutionResult?,
    onRequests: () -> Unit,
) {
    var showLog by remember(state.run?.id, environment, number) { mutableStateOf(false) }
    val completed = result != null
    var expanded by remember(environment, number) { mutableStateOf(false) }
    val active = !completed && state.activeEnvironment == environment && state.activeRepeat == number
    val status = queueStatus(state, completed, active)
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueRowHeight)
                .background(if (active) surface else SkillTokens.Canvas, shape)
                .padding(end = Layout.ContentInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RepeatDisclosure(number, completed, expanded, status, { expanded = !expanded }, Modifier.weight(1f))
            Box(Modifier.width(SkillTokens.QueueLogSlot), contentAlignment = Alignment.CenterEnd) {
                if (active || completed) SkillIcon(HbIconGlyph.Message, "Работа агента") { showLog = true }
            }
        }
        if (active && state.requests.isNotEmpty()) SkillButton("Открыть запрос", onRequests)
        if (showLog) {
            QueueLog("$name · Повтор $number", environment, number, state, {
                showLog = false
                onRequests()
            }, { showLog = false })
        }
        if (expanded) QueuePhases(state.phase, completed, active)
        Spacer(Modifier.fillMaxWidth().height(Layout.Stroke).background(line))
    }
}

@Composable
private fun RepeatDisclosure(
    number: Int,
    completed: Boolean,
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
        if (completed) HbIcon(HbIconGlyph.Check, tint = SkillTokens.Ink, size = Layout.DesktopWorkIconColumn)
        else SkillText("▷", size = PlaySize, color = SkillTokens.MatrixMarker)
        SkillText("Повтор $number", Modifier.weight(1f), size = QueueLabelSize)
        if (status != null) SkillText(status, size = QueueLabelSize, color = SkillTokens.QueueStatusInk)
        HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) ExpandedAngle else 0f),
            tint = SkillTokens.QueueStatusInk, size = Layout.PaneGap)
    }
}

private fun queueStatus(state: SkillState, completed: Boolean, active: Boolean): String? = when {
    completed -> "Завершено"
    active && state.requests.isNotEmpty() -> "Ожидает ответа"
    active -> state.phase?.label.orEmpty()
    state.busy != null -> "В очереди"
    else -> null
}

@Composable
private fun QueuePhases(current: SkillState.Phase?, completed: Boolean, active: Boolean) {
    Column(Modifier.padding(start = SkillTokens.QueueStepInset, bottom = Layout.Space)) {
        SkillState.Phase.entries.forEach { phase ->
            val prior = phase.ordinal < (current?.ordinal ?: -1)
            val mark = when {
                completed || active && prior -> "✓"
                active && phase == current -> "●"
                else -> "○"
            }
            SkillText("$mark   ${phase.label}", Modifier.padding(Layout.Space), size = QueueLabelSize)
        }
    }
}
