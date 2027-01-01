package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbCheckbox
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbMenuEntry
import io.github.aequicor.heartbeat.designsystem.components.HbMenuMotion
import io.github.aequicor.heartbeat.designsystem.components.HbMenuSeparator
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ConflictPolicy
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction.Review.Decision
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.continuation
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.reassessment
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

internal fun Experiment.hasBreakpoint(environment: String, number: Int, period: Int = repeats): Boolean =
    (number - 1) % period + 1 in breakpoints[environment].orEmpty()

@Composable
internal fun Breakpoint(
    input: Experiment,
    environment: String,
    name: String,
    number: Int,
    repeats: Int,
    onAction: (SkillAction) -> Unit,
) {
    val workspaceInk = Colors.current
    val authoringInk = Tokens.current
    val position = (number - 1) % repeats + 1
    val active = input.hasBreakpoint(environment, number, repeats)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val label = if (active) "Снять брейкпоинт" else "Поставить брейкпоинт"
    HbTooltip("$label · $name · Повтор $number") {
        Box(
            Modifier.skillFocus().size(Tokens.QueueMarkerTarget)
                .then(if (focused) Modifier.border(Layout.Stroke, workspaceInk.Muted, shape) else Modifier)
                .semantics {
                    contentDescription = "Брейкпоинт · $name · Повтор $number"
                    stateDescription = if (active) "Установлен" else "Снят"
                }
                .clickable(source, null, role = Role.Button, onClickLabel = label) {
                    onAction(SkillAction.Breakpoint(input.id, environment, position, !active))
                },
            contentAlignment = Alignment.Center,
        ) {
            if (active || hovered) {
                val size = if (hovered) Tokens.QueueMarkerHover else Tokens.QueueMarkerHalo
                Box(Modifier.size(size).background(authoringInk.BreakpointSurface, CircleShape))
            }
            val dot = if (active) Modifier.background(authoringInk.BreakpointDot, CircleShape)
                else Modifier.border(Layout.Stroke, authoringInk.FieldMuted, CircleShape)
            Box(Modifier.size(Tokens.QueueMarker).then(dot))
        }
    }
}

@Composable
internal fun ReviewConfirmation(
    decision: Decision,
    paths: Set<String>,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val keep = decision == Decision.Keep
    val title = if (keep) "Завершить серию?" else "Восстановить проект?"
    SkillDialog(title, onDismiss) {
        if (keep) {
            SkillText("Текущие файлы останутся в проекте. Остальные повторы не запустятся.")
        } else {
            SkillText("Будут отменены изменения прогона и все перечисленные ручные правки.")
            paths.forEach { SkillText(it, size = 13) }
            SkillText("Для доработки выбрано файлов — $selectedCount. Оценщик увидит исходный результат.")
        }
        SkillButton("Отмена", onDismiss)
        SkillButton(if (keep) "Оставить и завершить" else "Восстановить и продолжить", onConfirm, primary = true)
    }
}

@Composable
internal fun RevisionActions(
    state: SkillState,
    id: String,
    onAction: (SkillAction) -> Unit,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
) {
    val input = state.current ?: return
    val draft = input.drafts[id]
    var discard by remember { mutableStateOf(false) }
    if (draft == null) {
        QueueButton("Доработать гипотезу", onEdit, modifier, icon = HbIconGlyph.Pencil)
    } else {
        QueueButton("Отменить черновик для доработки", { discard = true }, modifier)
        if (discard) {
            SkillDialog("Удалить открытый черновик?", { discard = false }) {
                SkillText("После удаления можно будет доработать проверяемую версию. Сохранённые версии останутся.")
                SkillButton("Отмена", { discard = false })
                SkillButton("Удалить черновик", {
                    discard = false
                    onAction(SkillAction.Draft(input.id, draft, discard = true))
                })
            }
        }
    }
}

@Composable
internal fun ReviewFiles(changes: Map<String, String>, files: Set<String>, onChange: (Set<String>) -> Unit) {
    if (changes.isEmpty()) return
    SkillText("Обнаружены ручные изменения. Отметьте файлы для передачи агенту доработки.", size = 13)
    changes.forEach { (path, patch) ->
        HbCheckbox(path, path in files, { onChange(if (it) files + path else files - path) })
        SkillText(patch, size = 12)
    }
}

@Composable
internal fun QueuePolicy(policy: ConflictPolicy) {
    val authoringInk = Tokens.current
    val text = when (policy) {
        ConflictPolicy.Stop -> "При изменениях в папке серия приостановится и предложит выбор."
        ConflictPolicy.ContinueAndRestore -> "После серии папка вернётся к исходному состоянию."
        ConflictPolicy.ContinueAndKeep -> "Изменения останутся и станут новым исходным состоянием."
    }
    SkillText(text, size = 13, color = authoringInk.FieldMuted)
}

@Composable
internal fun RepeatMenu(
    state: SkillState,
    plan: Experiment,
    environment: String,
    number: Int,
    result: ExecutionResult?,
    waiting: Boolean,
    onAction: (SkillAction) -> Unit,
    onDecision: (Decision) -> Unit,
) {
    val authoringInk = Tokens.current
    var expanded by remember { mutableStateOf(false) }
    val input = state.current ?: plan
    val ids = plan.executionVariants.map { it?.id ?: "baseline" }
    val positions = 1..plan.repeats
    fun all(id: String) = positions.all { it in input.breakpoints[id].orEmpty() }
    val armed = all(environment)
    val any = ids.any { id -> positions.any { it in input.breakpoints[id].orEmpty() } }
    val actions = buildList {
        if (result != null) addAll(outcomeActions(state, result, onAction))
        if (waiting && state.busy == null) {
            if (state.reviewConflict == null) {
                add(HbMenuAction("Пропустить оценку", { onDecision(Decision.Skip) }))
                add(HbMenuAction("Проверить изменения в IDE", {
                    onDecision(Decision.Inspect)
                }, glyph = HbIconGlyph.Eye))
            }
            add(HbMenuAction("Оставить изменения и завершить", { onDecision(Decision.Keep) }))
            add(HbMenuSeparator)
        }
        val label = if (armed) "Снять со всех повторов" else "Поставить на все повторы"
        add(HbMenuAction(label, { onAction(SkillAction.Breakpoint(input.id, environment, enabled = !armed)) }))
        add(HbMenuAction("Поставить на всю серию", {
            onAction(SkillAction.Breakpoint(input.id, enabled = true))
        }, enabled = !ids.all(::all), glyph = HbIconGlyph.Plus))
        add(HbMenuAction("Снять со всей серии", {
            onAction(SkillAction.Breakpoint(input.id, enabled = false))
        }, enabled = any, glyph = HbIconGlyph.Minus))
    }
    val label = "Действия повтора $number"
    HbMenu(
        expanded, { expanded = false }, actions,
        title = if (waiting || result?.restored == true) label else "Брейкпоинты",
        popupWidth = Tokens.QueueMenuWidth, alignEnd = true, motion = HbMenuMotion(replaceTrigger = false),
    ) { anchor ->
        HbTooltip(label) {
            Box(
                anchor.skillFocus().size(Tokens.IconTarget).semantics { contentDescription = label }
                    .headerButton(true) { expanded = !expanded },
                contentAlignment = Alignment.Center,
            ) {
                HbIcon(HbIconGlyph.More, tint = authoringInk.QueueSubtle, size = Tokens.HeaderIcon)
            }
        }
    }
}

private fun outcomeActions(
    state: SkillState,
    result: ExecutionResult,
    onAction: (SkillAction) -> Unit,
): List<HbMenuEntry> = buildList {
    if (result.restored && state.busy == null && state.editingResult == null) {
        if (state.canCompleteAssessment(result)) {
            add(HbMenuAction("Дооценить", { onAction(SkillAction.CompleteAssessment(result.id)) },
                glyph = HbIconGlyph.Retry))
        }
        if (state.run?.results?.lastOrNull()?.id == result.id) {
            listOfNotNull(state.continuation, state.reassessment).forEach { item ->
                add(HbMenuAction(item.label, { onAction(item.action) }))
            }
        }
        if (isNotEmpty()) add(HbMenuSeparator)
    }
}
