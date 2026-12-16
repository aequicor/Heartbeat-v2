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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState

@Composable
internal fun SkillComparison(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    val snapshot = state.run
    val focused = snapshot?.results?.firstOrNull { it.id == state.comparedResult }
    val finished = state.busy == null && !state.blocked
    val summary = remember(snapshot, finished) { state.recommendation }
    // Track the user's choice separately. Automatic focus may change when the final result arrives.
    var selected by remember(snapshot?.id) { mutableStateOf<Pair<String, Int?>?>(null) }
    val column = remember(snapshot, selected, focused, summary) {
        snapshot?.initialColumn(selected, summary?.leader, focused)
    }
    var pickedRepeat by remember(snapshot?.id, column?.key) { mutableIntStateOf(0) }
    val repeat = pickedRepeat.takeIf { it > 0 } ?: column.initialRepeat(focused)
    var preview by remember(snapshot?.id, column?.key, repeat) { mutableStateOf(false) }
    val result = column?.results?.getOrNull(repeat - 1)
    val hypothesis = result?.variant ?: column?.hypothesis
    val current = snapshot != null && snapshot.inputs.sameInputs(state.current)
    val eligible = canApplySkillResult(state, snapshot, result, hypothesis)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val scroll = key(snapshot?.id) { rememberLazyListState() }
        val changes = key(result?.id) { rememberImplementationDiff(result?.artifacts) }
        DiffList(
            modifier = Modifier.widthIn(max = SkillTokens.ComparisonDialogWidth).fillMaxSize()
                .padding(bottom = SkillTokens.FooterHeight),
            state = scroll,
            contentPadding = PaddingValues(
                start = Layout.DesktopWorkContentInset, end = Layout.DesktopWorkContentInset,
                top = SkillTokens.PageInset, bottom = SkillTokens.PageInset,
            ),
        ) {
            item {
                ComparisonSummary(state, summary, column, current, { selected = it.key }, onAction)
                if (result?.restored == true && hypothesis != null && state.busy == null &&
                    state.current?.hypotheses?.any { it.id == hypothesis.id } == true
                ) {
                    DisableSelection { RefinementActions(state, result, hypothesis, onAction) }
                }
                ComparisonContent(
                    snapshot, current, column, repeat, result,
                    { selected = it.key },
                    {
                        selected = column?.key
                        pickedRepeat = it
                    },
                    onAction,
                )
            }
            if (result != null) implementationDiff(result, changes)
        }
        if (state.busy == null) SkillFloatingButton("←  Назад", {
            onAction(SkillAction.Navigate(SkillState.Step.Queue))
        }, Modifier.align(Alignment.BottomStart)
            .padding(start = Layout.DesktopWorkContentInset, bottom = Layout.ContentInset)
            .width(SkillTokens.QueueBackWidth), primary = false)
        if (state.busy == null) ComparisonFooter(snapshot, column, eligible, onAction, { preview = true },
            Modifier.align(Alignment.BottomEnd).padding(
                end = Layout.DesktopWorkContentInset, bottom = Layout.ContentInset,
            ))
    }
    ComparisonImage(state, result, dispatchers, onAction)
    ComparisonPreview(snapshot, hypothesis, result, preview, eligible, { preview = false }) {
        preview = false
        onAction(SkillAction.Apply(it.first, it.second))
    }
}

@Composable
private fun RefinementActions(
    state: SkillState,
    result: ExecutionResult,
    hypothesis: Hypothesis,
    onAction: (SkillAction) -> Unit,
) {
    val draft = state.current?.drafts?.containsKey(hypothesis.id) == true
    Column(Modifier.padding(bottom = Layout.PaneGap), verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillText("Выбрано · ${hypothesis.name} · исполнение №${result.number}", size = 13)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            SkillButton(if (draft) "Открыть черновик" else "Доработать гипотезу", {
                onAction(SkillAction.RefineResult(result.id, automatic = false))
            }, enabled = !state.blocked)
            val hint = if (draft) "Сначала сохраните или удалите черновик."
            else "Агент предложит одну правку по выбранному отчёту. Исполнение не запустится."
            HbTooltip(hint) {
                SkillButton("✦  Доработать с агентом", {
                    onAction(SkillAction.RefineResult(result.id, automatic = true))
                }, enabled = !state.blocked && !draft)
            }
        }
    }
}

private fun ExecutionSnapshot.initialColumn(
    choice: Pair<String, Int?>?,
    leader: ExecutionVersion?,
    focused: ExecutionResult?,
): ExecutionVersion? {
    val first = inputs.selected.firstOrNull()?.id ?: "baseline"
    return versions.firstOrNull { it.key == choice }
        ?: leader
        ?: focused?.let(::versionOf)
        ?: versions.lastOrNull { it.environment == first }
        ?: versions.firstOrNull()
}

private fun ExecutionVersion?.initialRepeat(focused: ExecutionResult?): Int {
    val selected = this?.results?.indexOfFirst { it.id == focused?.id } ?: -1
    val last = this?.takeIf { it.number != null }?.results?.size ?: 1
    return if (selected >= 0) selected + 1 else last.coerceAtLeast(1)
}

private fun canApplySkillResult(
    state: SkillState,
    snapshot: ExecutionSnapshot?,
    result: ExecutionResult?,
    hypothesis: Hypothesis?,
): Boolean {
    if (snapshot == null || result == null || hypothesis?.files.isNullOrEmpty()) return false
    val current = state.run == snapshot && snapshot.inputs.sameInputs(state.current)
    val verification = when (result.verification) {
        ExecutionResult.Verification.CompileFailed, ExecutionResult.Verification.Unavailable -> false
        else -> true
    }
    val available = !state.blocked && state.busy == null && verification
    return current && available && snapshot.reviewedVariant(result) == hypothesis
}

@Composable
private fun ComparisonContent(
    snapshot: ExecutionSnapshot?,
    current: Boolean,
    column: ExecutionVersion?,
    repeat: Int,
    result: ExecutionResult?,
    onVersionChange: (ExecutionVersion) -> Unit,
    onRepeatChange: (Int) -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    if (snapshot == null || column == null) {
        Column(verticalArrangement = Arrangement.spacedBy(Layout.PaneGap)) {
            SkillText("Сравнение пока недоступно", bold = true, size = 16)
            SkillText("Запустите проверку, чтобы сравнить результаты задачи.")
            DisableSelection {
                SkillButton("К исполнению", { onAction(SkillAction.Navigate(SkillState.Step.Queue)) })
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Layout.DesktopWorkContentInset)) {
        if (!current) ChangedInputsNotice()
        if (snapshot.completed < snapshot.planned) {
            SkillText("Предварительные данные · завершено ${snapshot.completed} из ${snapshot.planned}")
        }
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillMatrix(snapshot, column, onVersionChange)
            val reference = snapshot.previousVersion(column)
            val comparison = when {
                reference != null -> "Изменения относительно версии ${reference.number}"
                !snapshot.inputs.skipBaseline -> "Изменения относительно исходного окружения"
                else -> null
            }
            if (comparison != null) {
                SkillText("$comparison · ↑ рост · ↓ снижение", size = 12, color = SkillTokens.ComparisonNoteInk)
            } else {
                SkillText("Нет исходной оценки для сравнения.", size = 12, color = SkillTokens.ComparisonNoteInk)
            }
            var scaleOpen by remember(snapshot.id) { mutableStateOf(false) }
            RuleDisclosure("Как рассчитана оценка", scaleOpen) { scaleOpen = !scaleOpen }
            if (scaleOpen) AssessmentLegend()
        }
        DisableSelection { ComparisonOverview(column, repeat, onRepeatChange) }
        if (result?.variant != null) ThroughComparison(snapshot, result)
        if (column.hypothesis == null) {
            val message = if (snapshot.inputs.selected.isEmpty()) {
                "Проверено исходное окружение. Выберите гипотезы для сравнения."
            } else {
                "Выбрано исходное окружение. Выберите столбец гипотезы, " +
                    "чтобы просмотреть и применить её настройки."
            }
            SkillText(message)
        }
        if (result == null) SkillText("Результат этого повтора ещё не сохранён.")
        else SkillExecutionReport(result, snapshot.criteria, rubric = snapshot.rubric, comparison = true) {
            SkillButton("Открыть сохранённый снимок", { onAction(SkillAction.ViewImage(result.id)) })
        }
    }
}

@Composable
private fun ChangedInputsNotice() {
    SkillText(
        "После запуска настройки изменились. Чтобы проверить их, запустите задачу заново.",
        size = 13, color = SkillTokens.ComparisonNoteInk,
    )
}

@Composable
private fun ComparisonOverview(
    column: ExecutionVersion,
    repeat: Int,
    onRepeatChange: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueRowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap),
    ) {
        SkillText("Обзор · ${column.title}", Modifier.weight(1f, fill = false), bold = true, size = 13)
        if (column.number == null || column.planned > 1) {
            val options = (1..column.planned).map { it.toString() to "Повтор $it" }
            SkillChoice("Повтор $repeat", options, repeat.toString()) { onRepeatChange(it.toInt()) }
        }
    }
}

@Composable
private fun ComparisonFooter(
    snapshot: ExecutionSnapshot?, column: ExecutionVersion?, eligible: Boolean,
    onAction: (SkillAction) -> Unit, onPreview: () -> Unit, modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        if (snapshot?.inputs?.selected?.isEmpty() == true) {
            SkillFloatingButton("Выбрать гипотезы", {
                onAction(SkillAction.Navigate(SkillState.Step.Hypotheses))
            }, primary = true)
        } else if (column?.hypothesis != null && snapshot != null) {
            val applied = column.results.any { it.id in snapshot.appliedResults }
            SkillFloatingButton(
                if (applied) "Применено" else "Применить",
                onPreview,
                Modifier.width(SkillTokens.ComparisonApplyWidth),
                enabled = eligible,
            )
        }
    }
}

@Composable
private fun ComparisonPreview(
    snapshot: ExecutionSnapshot?, hypothesis: Hypothesis?, result: ExecutionResult?,
    visible: Boolean, enabled: Boolean, onDismiss: () -> Unit, onConfirm: (Pair<String, String>) -> Unit,
) {
    if (!visible) return
    if (snapshot == null || hypothesis == null || result == null) return
    SkillApplyPreview(hypothesis, result, enabled, onDismiss) {
        onConfirm(snapshot.id to result.id)
    }
}

@Composable
internal fun SkillChoice(
    label: String,
    options: List<Pair<String, String>>,
    value: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    HbMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        actions = options.distinctBy { it.first }.map { (id, title) ->
            HbMenuAction(title, { expanded = false; onSelect(id) }, selected = id == value)
        },
    ) { modifier ->
        ReportChoiceButton(label, { expanded = !expanded }, modifier)
    }
}

@Composable
private fun ReportChoiceButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focus by interaction.collectIsFocusedAsState()
    val hover by interaction.collectIsHoveredAsState()
    val pill = RoundedCornerShape(SkillTokens.FloatingActionRadius)
    Row(
        modifier.skillFocus().widthIn(min = SkillTokens.ComparisonChoiceWidth)
            .heightIn(min = SkillTokens.ComparisonChoiceHeight).clip(pill)
            .background(if (hover) SkillTokens.ControlSurface else SkillTokens.Canvas)
            .border(Layout.Stroke, if (focus) SkillTokens.MatrixMarker else SkillTokens.ComparisonChoiceOutline, pill)
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = Layout.ControlGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap, Alignment.CenterHorizontally),
    ) {
        BasicText(
            label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = HbTypography.Label.copy(
                color = SkillTokens.MatrixInk, fontSize = SkillTokens.DetailSize, fontWeight = FontWeight.Medium,
            ),
        )
        HbIcon(HbIconGlyph.ChevronDown, tint = SkillTokens.QueueStatusInk, size = Layout.PaneGap)
    }
}
