@file:Suppress("TooManyFunctions") // Small presentational helpers of the same criteria step belong together.

package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Criterion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionDraft
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.CriterionLevels
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.surface
import kotlin.math.abs
import kotlin.math.roundToInt
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceColors as Colors
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val NewCriterion = "new"
private const val TitleSize = 16
private const val BodySize = 13
private const val SmallSize = 11
private const val WeightHigh = 2.0
private const val WeightVeryHigh = 4.0
private const val WeightScaleSteps = 16
private const val WeightEpsilon = 1e-9
private val WeightPresets = listOf(Criterion.DefaultWeight, WeightHigh, WeightVeryHigh)
private val Muted @Composable @ReadOnlyComposable get() = Tokens.current.FieldMuted

@Suppress("CyclomaticComplexMethod", "LongMethod") // Screen orchestration: state, list, editor and dialogs.
@Composable
internal fun SkillCriteria(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    onRequests: () -> Unit = {},
) {
    val busy = state.busy != null
    var editingId by remember(input.id) { mutableStateOf<String?>(null) }
    var draft by remember(input.id) { mutableStateOf<CriterionDraft?>(null) }
    var editorError by remember(input.id, editingId) { mutableStateOf<String?>(null) }
    var generating by remember(input.id) { mutableStateOf(false) }
    var deleting by remember(input.id) { mutableStateOf<Criterion?>(null) }
    var weighting by remember(input.id) { mutableStateOf<String?>(null) }
    var weightDraft by remember(input.id) { mutableDoubleStateOf(Criterion.DefaultWeight) }
    val criteria = input.rubric.criteria
    val canEdit = editingId == null
    val canGenerate = !busy && canEdit && !state.blocked && input.prompt.isNotBlank()
    val generatingCriteria = state.busy != null && state.runningStage == SkillState.Stage.Criteria

    fun startEdit(criterion: Criterion?) {
        editingId = criterion?.id ?: NewCriterion
        draft = criterion?.let {
            CriterionDraft(it.title, it.description, it.levels, it.weight, it.gate)
        } ?: CriterionDraft(title = "", levels = List(Criterion.DefaultLevels) { "" })
        editorError = null
        weighting = null
    }

    fun closeEdit() {
        editingId = null
        draft = null
        editorError = null
    }

    fun save() {
        val value = draft ?: return
        val title = value.title.trim()
        when {
            title.isEmpty() -> editorError = "Введите название критерия."
            criteria.any { it.id != editingId && it.title.equals(title, ignoreCase = true) } ->
                editorError = "Такой критерий уже есть."
            else -> {
                val normalized = value.copy(title = title, description = value.description.trim())
                if (editingId == NewCriterion) onAction(SkillAction.Rubric.Add(normalized))
                else onAction(SkillAction.Rubric.Update(editingId.orEmpty(), normalized))
                closeEdit()
            }
        }
    }

    if (generatingCriteria) {
        CurrentProgress(state, onRequests) { onAction(SkillAction.Stop) }
        return
    }

    FloatingSkillPage(footer = {
        if (canEdit && weighting == null) {
            WizardActions(
                addLabel = "Добавить критерий",
                generateLabel = "Составить заново".takeIf { criteria.isNotEmpty() },
                nextLabel = if (criteria.isEmpty()) "Составить критерии" else "К исполнению",
                canProceed = criteria.isNotEmpty() || canGenerate,
                canGenerate = canGenerate,
                onBack = { onAction(SkillAction.Navigate(Step.Hypotheses)) },
                onAdd = { startEdit(null) },
                onGenerate = { generating = true },
                onNext = {
                    if (criteria.isEmpty()) onAction(SkillAction.GenerateCriteria())
                    else onAction(SkillAction.Navigate(Step.Queue))
                },
            )
        }
    }) {
        if (criteria.isEmpty() && editingId == null) {
            SkillText("Критериев пока нет", bold = true, size = TitleSize)
        }
        if (input.taskChecks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                SkillText("Что проверит мастер", bold = true, size = 14)
                input.taskChecks.forEach { SkillText(it.label, size = 13) }
            }
        }
        criteria.forEach { criterion ->
            key(criterion.id) {
                if (editingId == criterion.id) {
                    draft?.let { value ->
                        CriterionEditor(value, editorError, { draft = it }, ::closeEdit, ::save)
                    }
                } else {
                    CriterionCard(
                        criterion = criterion,
                        editable = canEdit,
                        weightOpen = weighting == criterion.id,
                        weight = weightDraft,
                        onWeightOpen = { weighting = criterion.id; weightDraft = criterion.weight },
                        onWeightChange = { weightDraft = it },
                        onWeightCancel = { weighting = null },
                        onWeightApply = {
                            onAction(SkillAction.Rubric.SetWeight(criterion.id, weightDraft))
                            weighting = null
                        },
                        onEdit = { startEdit(criterion) },
                        onDelete = { deleting = criterion },
                    )
                }
            }
        }
        if (editingId == NewCriterion) {
            draft?.let { value ->
                CriterionEditor(value, editorError, { draft = it }, ::closeEdit, ::save)
            }
        }
    }

    if (generating) {
        SkillDialog("Составить критерии заново?", { generating = false }) {
            SkillText("Агент заменит все критерии, включая добавленные вручную.", size = BodySize, color = Muted)
            SkillButton("Заменить критерии", {
                onAction(SkillAction.GenerateCriteria(append = false))
                generating = false
            }, primary = true)
            SkillButton("Отмена", { generating = false })
        }
    }
    val target = deleting
    if (target != null) {
        SkillDialog("Удалить критерий?", { deleting = null }) {
            SkillText(
                "Критерий «${target.title}» будет удалён.",
                size = BodySize,
                color = Muted,
            )
            SkillButton("Удалить", {
                onAction(SkillAction.Rubric.Remove(target.id))
                deleting = null
            }, primary = true)
            SkillButton("Отмена", { deleting = null })
        }
    }
}

@Composable
private fun CriterionCard(
    criterion: Criterion,
    editable: Boolean,
    weightOpen: Boolean,
    weight: Double,
    onWeightOpen: () -> Unit,
    onWeightChange: (Double) -> Unit,
    onWeightCancel: () -> Unit,
    onWeightApply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val authoringInk = Tokens.current
    Column(
        Modifier.fillMaxWidth().border(Layout.Stroke, line, shape).clip(shape)
            .padding(Layout.MessageGap),
        verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText(criterion.title, Modifier.weight(1f), bold = true, size = TitleSize)
            if (criterion.gate != null) GateBadge()
            SkillButton(weightLabel(criterion.weight), onWeightOpen, enabled = editable)
            if (editable) {
                SkillIcon(HbIconGlyph.Pencil, "Изменить критерий", onEdit)
                SkillIcon(HbIconGlyph.Close, "Удалить критерий", onDelete)
            }
        }
        if (criterion.description.isNotBlank()) SkillText(criterion.description, size = BodySize, color = Muted)
        if (weightOpen) {
            Column(
                Modifier.fillMaxWidth().background(authoringInk.Canvas, shape)
                    .border(Layout.Stroke, line, shape).padding(Layout.ChromeInset),
                verticalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            ) {
                WeightControl(weight, editable, onWeightChange)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    SkillButton("Отмена", onWeightCancel)
                    SkillButton("Готово", onWeightApply, primary = true, enabled = editable)
                }
            }
        }
        LevelCells(criterion.levels, criterion.gate)
    }
}

@Composable
private fun GateBadge() {
    val authoringInk = Tokens.current
    Row(
        Modifier.heightIn(min = Tokens.ActionHeight)
            .background(surface, shape).border(Layout.Stroke, line, shape)
            .padding(horizontal = Layout.ContentInset, vertical = Layout.SmallGap),
        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HbIcon(HbIconGlyph.Check, tint = authoringInk.CriterionGate, size = Layout.Glyph)
        SkillText("Обязательный", size = SmallSize)
    }
}

@Composable
private fun LevelCells(levels: List<String>, gate: Int?) {
    val count = levels.size
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            count <= 2 -> count
            maxWidth < Tokens.CriterionCompactWidth -> 2
            else -> count
        }
        Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
            levels.indices.chunked(columns).forEach { indices ->
                Row(horizontalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
                    indices.forEach { index ->
                        LevelCell(index, count, levels[index], gate, Modifier.weight(1f))
                    }
                    repeat(columns - indices.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun LevelCell(
    index: Int,
    count: Int,
    description: String,
    gate: Int?,
    modifier: Modifier = Modifier,
) {
    val authoringInk = Tokens.current
    val level = index + 1
    val threshold = gate == level
    val color = if (threshold) {
        authoringInk.CriterionGate
    } else {
        lerp(authoringInk.CriterionScaleStart, authoringInk.CriterionScaleEnd, index.toFloat() / (count - 1)
            .coerceAtLeast(1))
    }
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth()
                .height(if (threshold) Tokens.CriterionGateBar else Tokens.CriterionBar)
                .background(color),
        )
        Spacer(Modifier.height(Layout.SmallGap))
        SkillText(numberText(CriterionLevels.value(count, level)), bold = threshold, size = TitleSize)
        SkillText(CriterionLevels.label(count, level), size = SmallSize, color = Muted)
        Spacer(Modifier.height(Layout.SmallGap))
        SkillText(description.ifBlank { "—" }, size = BodySize)
        if (threshold) {
            Spacer(Modifier.height(Layout.SmallGap))
            SkillText("↑ Минимум для допуска", size = SmallSize, color = authoringInk.CriterionGate)
        }
    }
}

@Composable
private fun CriterionEditor(
    value: CriterionDraft,
    error: String?,
    onChange: (CriterionDraft) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    val workspaceInk = Colors.current
    Column(
        Modifier.fillMaxWidth().background(surface, shape).border(Layout.Stroke, line, shape)
            .padding(Layout.MessageGap),
        verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
    ) {
        val titleFocus = remember { FocusRequester() }
        SideEffect(titleFocus) { titleFocus.requestFocus() }
        SkillField(
            value.title, "Название критерия", { onChange(value.copy(title = it)) },
            Modifier.focusRequester(titleFocus), height = 36,
        )
        SkillField(value.description, "Что проверяет критерий", { onChange(value.copy(description = it)) }, height = 80)
        WeightControl(value.weight, enabled = true) { onChange(value.copy(weight = it)) }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText("Уровни", size = SmallSize, color = Muted)
            LevelCount(value.levels.size) { count ->
                val resized = Criterion(title = value.title, levels = value.levels, gate = value.gate)
                    .withLevelCount(count)
                onChange(value.copy(levels = resized.levels, gate = resized.gate))
            }
        }
        LevelFields(value) { index, text ->
            onChange(value.copy(levels = value.levels.toMutableList().also { it[index] = text }))
        }
        GateControl(value, onChange)
        if (error != null) SkillText(error, size = BodySize, color = workspaceInk.Error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            Spacer(Modifier.weight(1f))
            SkillButton("Отмена", onCancel)
            SkillButton("Сохранить", onSave, primary = true)
        }
    }
}

@Composable
private fun LevelFields(value: CriterionDraft, onChange: (Int, String) -> Unit) {
    val count = value.levels.size
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < Tokens.CriterionCompactWidth) 2 else count
        Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
            for (indices in (0 until count).chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
                    indices.forEach { index ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SkillText(
                                    numberText(CriterionLevels.value(count, index + 1)),
                                    bold = true,
                                    size = BodySize,
                                )
                                SkillText(CriterionLevels.label(count, index + 1), size = SmallSize, color = Muted)
                            }
                            SkillField(
                                value.levels[index],
                                "Что означает уровень",
                                { onChange(index, it) },
                                height = 80,
                            )
                        }
                    }
                    repeat(columns - indices.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun LevelCount(value: Int, onChange: (Int) -> Unit) {
    val authoringInk = Tokens.current
    Row(horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        for (count in Criterion.MinLevels..Criterion.MaxLevels) {
            val selected = count == value
            Box(
                Modifier.clip(shape)
                    .background(if (selected) authoringInk.MatrixMarker else authoringInk.Canvas, shape)
                    .border(Layout.Stroke, if (selected) authoringInk.MatrixMarker else line, shape)
                    .semantics {
                        this.selected = selected
                        contentDescription = "Уровней: $count"
                    }
                    .clickable(role = Role.RadioButton) { onChange(count) }
                    .padding(horizontal = Layout.ContentInset, vertical = Layout.SmallGap),
            ) {
                SkillText(
                    count.toString(),
                    size = BodySize,
                    color = if (selected) authoringInk.OnAction else authoringInk.MatrixInk,
                )
            }
        }
    }
}

@Composable
private fun GateControl(value: CriterionDraft, onChange: (CriterionDraft) -> Unit) {
    val authoringInk = Tokens.current
    var menu by remember(value.levels.size, value.gate) { mutableStateOf(false) }
    val gate = value.gate
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToggleSwitch(gate != null) {
                onChange(value.copy(gate = if (it) value.levels.size else null))
                menu = false
            }
            SkillText("Обязательный критерий", size = BodySize)
            Spacer(Modifier.weight(1f))
            if (gate != null) {
                SkillButton(gateLabel(gate, value.levels.size), { menu = !menu })
            }
        }
        if (gate != null && menu) {
            Column(
                Modifier.fillMaxWidth().background(authoringInk.Canvas, shape)
                    .border(Layout.Stroke, line, shape).padding(Layout.SmallGap),
            ) {
                for (level in 2..value.levels.size) {
                    val selected = level == gate
                    Row(
                        Modifier.fillMaxWidth()
                            .semantics { this.selected = selected }
                            .clickable(role = Role.RadioButton) {
                                onChange(value.copy(gate = level))
                                menu = false
                            }.padding(Layout.SmallGap),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
                    ) {
                        SkillText(
                            gateLabel(level, value.levels.size),
                            Modifier.weight(1f),
                            bold = selected,
                            size = BodySize,
                        )
                        if (selected) HbIcon(HbIconGlyph.Check, tint = authoringInk.CriterionGate, size = Layout.Glyph)
                    }
                }
            }
        }
        if (gate != null) {
            SkillText(
                "Исполнение не будет допущено, если оценка по этому критерию ниже выбранного уровня.",
                size = SmallSize,
                color = Muted,
            )
        }
    }
}

@Composable
private fun ToggleSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val authoringInk = Tokens.current
    Box(
        Modifier.size(Tokens.CriterionToggleWidth, Tokens.CriterionToggleHeight).clip(CircleShape)
            .background(if (on) authoringInk.MatrixMarker else line, CircleShape)
            .semantics {
                contentDescription = "Обязательный критерий"
                stateDescription = if (on) "Включено" else "Выключено"
            }
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(Tokens.CriterionToggleInset),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(Tokens.CriterionToggleKnob).background(authoringInk.Canvas, CircleShape))
    }
}

@Composable
private fun WeightControl(weight: Double, enabled: Boolean, onChange: (Double) -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = Tokens.current
    Column(verticalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkillText("Важность", size = SmallSize, color = Muted)
            SkillText(weightLabel(weight), bold = true, size = BodySize)
            Spacer(Modifier.weight(1f))
            SkillButton("−", { onChange((weight - Criterion.WeightStep).coerceAtLeast(Criterion.MinWeight)) },
                enabled = enabled && weight > Criterion.MinWeight)
            SkillButton("+", { onChange((weight + Criterion.WeightStep).coerceAtMost(Criterion.MaxWeight)) },
                enabled = enabled && weight < Criterion.MaxWeight)
            for (preset in WeightPresets) {
                SkillButton(weightText(preset), { onChange(preset) }, primary = weight == preset, enabled = enabled)
            }
        }
        Row(
            Modifier.fillMaxWidth().height(Tokens.CriterionWeightBar),
            horizontalArrangement = Arrangement.spacedBy(Tokens.CriterionWeightGap),
        ) {
            repeat(WeightScaleSteps) { index ->
                val value = (index + 1) * Criterion.WeightStep
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(workspaceShapes.rounded(Tokens.CriterionWeightRadius))
                        .background(if (value <= weight + WeightEpsilon) authoringInk.Ink else line)
                        .clickable(enabled = enabled) { onChange(value) },
                )
            }
        }
    }
}

private fun weightLabel(value: Double): String = when {
    abs(value - Criterion.DefaultWeight) < WeightEpsilon -> "Обычная"
    abs(value - WeightHigh) < WeightEpsilon -> "Высокая"
    abs(value - WeightVeryHigh) < WeightEpsilon -> "Очень высокая"
    else -> weightText(value)
}

private fun weightText(value: Double): String = "×${numberText(value)}"

private fun gateLabel(level: Int, count: Int): String =
    "${numberText(CriterionLevels.value(count, level))} · ${CriterionLevels.label(count, level)}"

private fun numberText(value: Double): String {
    val rounded = (value * 100).roundToInt() / 100.0
    if (rounded % 1.0 == 0.0) return rounded.toInt().toString()
    return rounded.toString().trimEnd('0').trimEnd('.').replace('.', ',')
}
