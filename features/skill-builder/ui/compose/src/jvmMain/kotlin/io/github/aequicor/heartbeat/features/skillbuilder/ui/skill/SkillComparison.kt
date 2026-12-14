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
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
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
    var environment by remember(snapshot?.id) {
        mutableStateOf(
            snapshot?.inputs?.selected?.firstOrNull()?.id
                ?: if (snapshot?.inputs?.skipBaseline == false) "baseline" else "",
        )
    }
    var repeat by remember(snapshot?.id, environment) { mutableIntStateOf(1) }
    var preview by remember(snapshot?.id, environment, repeat) { mutableStateOf(false) }
    val result = snapshot?.results?.firstOrNull { it.environment == environment && it.number == repeat }
    val hypothesis = snapshot?.inputs?.hypotheses?.firstOrNull { it.id == environment }
    val current = snapshot != null && snapshot.inputs == state.current
    val eligible = canApplySkillResult(state, snapshot, result, hypothesis)
    Box(Modifier.fillMaxSize()) {
        val scroll = key(snapshot?.id) { rememberLazyListState() }
        val changes = key(result?.id) { rememberImplementationDiff(result?.artifacts) }
        DiffList(
            modifier = Modifier.fillMaxSize(),
            state = scroll,
            contentPadding = PaddingValues(
                start = Layout.DesktopWorkContentInset, end = Layout.DesktopWorkContentInset,
                top = SkillTokens.PageInset, bottom = SkillTokens.ComparisonBottomInset,
            ),
        ) {
            item {
                ComparisonContent(
                    snapshot, current, environment, repeat, result,
                    { environment = it }, { repeat = it }, onAction,
                )
            }
            if (result != null) implementationDiff(result, changes)
        }
        SkillFloatingButton("←  Назад", {
            onAction(SkillAction.Navigate(SkillState.Step.Queue))
        }, Modifier.align(Alignment.BottomStart)
            .padding(start = Layout.DesktopWorkContentInset, bottom = Layout.ContentInset)
            .width(SkillTokens.QueueBackWidth), primary = false)
        ComparisonFooter(snapshot, hypothesis, eligible, onAction, { preview = true },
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

private fun canApplySkillResult(
    state: SkillState,
    snapshot: ExecutionSnapshot?,
    result: ExecutionResult?,
    hypothesis: Hypothesis?,
): Boolean {
    if (snapshot == null || result == null || hypothesis == null) return false
    val current = state.run == snapshot && snapshot.inputs == state.current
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
    environment: String,
    repeat: Int,
    result: ExecutionResult?,
    onEnvironmentChange: (String) -> Unit,
    onRepeatChange: (Int) -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    if (snapshot == null) {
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
        if (snapshot.completed < snapshot.inputs.total) {
            SkillText("Предварительные данные · завершено ${snapshot.completed} из ${snapshot.inputs.total}")
        }
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            SkillMatrix(snapshot, environment, onEnvironmentChange)
            AssessmentLegend()
        }
        val hypothesis = snapshot.inputs.hypotheses.firstOrNull { it.id == environment }
        DisableSelection { ComparisonOverview(hypothesis, snapshot.inputs.repeats, repeat, onRepeatChange) }
        if (environment == "baseline" && snapshot.inputs.skipBaseline.not()) {
            val message = if (snapshot.inputs.selected.isEmpty()) {
                "Проверено исходное окружение. Выберите гипотезы для сравнения."
            } else {
                "Выбрано исходное окружение. Выберите столбец гипотезы, " +
                    "чтобы просмотреть и применить её настройки."
            }
            SkillText(message)
        }
        if (result == null) SkillText("Результат этого повтора ещё не сохранён.")
        else SkillExecutionReport(result, snapshot.criteria, rubric = snapshot.rubric) {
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
    hypothesis: Hypothesis?,
    repeats: Int,
    repeat: Int,
    onRepeatChange: (Int) -> Unit,
) {
    val title = hypothesis?.name ?: "Исходное окружение"
    Row(
        Modifier.fillMaxWidth().heightIn(min = SkillTokens.QueueRowHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap),
    ) {
        SkillText("Обзор · $title", Modifier.weight(1f, fill = false), bold = true, size = 13)
        SkillChoice("Повтор $repeat", (1..repeats).map { it.toString() to "Повтор $it" }, repeat.toString()) {
            onRepeatChange(it.toInt())
        }
    }
}

@Composable
private fun ComparisonFooter(
    snapshot: ExecutionSnapshot?, hypothesis: Hypothesis?, eligible: Boolean,
    onAction: (SkillAction) -> Unit, onPreview: () -> Unit, modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        if (snapshot?.inputs?.selected?.isEmpty() == true) {
            SkillFloatingButton("Выбрать гипотезы", {
                onAction(SkillAction.Navigate(SkillState.Step.Hypotheses))
            }, primary = true)
        } else if (hypothesis != null) {
            val applied = snapshot?.applied?.contains(hypothesis.id) == true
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
    SkillApplyPreview(snapshot, hypothesis, result, enabled, onDismiss) {
        onConfirm(snapshot.id to result.id)
    }
}

@Composable
private fun SkillChoice(label: String, options: List<Pair<String, String>>, value: String, onSelect: (String) -> Unit) {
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
