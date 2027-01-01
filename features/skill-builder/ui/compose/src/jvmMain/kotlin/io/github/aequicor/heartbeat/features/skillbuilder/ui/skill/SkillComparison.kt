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
import io.github.aequicor.heartbeat.designsystem.components.HbFocusIndication
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.components.HbTooltip
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbTypography
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionVersion
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import ru.aequicor.uikit.components.AuroraText
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

@Composable
internal fun SkillComparison(
    state: SkillState,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    var seriesId by remember(state.run?.id) { mutableStateOf<String?>(null) }
    val history = state.history
    val snapshot = history.firstOrNull { it.id == seriesId } ?: state.run
    val latest = snapshot?.id == state.run?.id
    val viewing = if (latest) state else state.copy(run = snapshot, earlierRuns = listOf(), blocked = true)
    val finished = state.busy == null && !state.blocked
    val summary = remember(snapshot, finished, latest) {
        if (latest) state.recommendation else viewing.copy(blocked = state.blocked).recommendation
    }
    ComparisonSeries(state, viewing, summary, dispatchers, onAction) { seriesId = it }
}

@Composable
private fun SeriesHeader(state: SkillState, snapshot: ExecutionSnapshot?, onSeries: (String) -> Unit) {
    SeriesChoice(state.history, snapshot, onSeries)
    val path = state.retainedWorktree
    if (path != null && path == snapshot?.worktree?.path) {
        SkillText("Сохранена папка worktree · $path", size = 13)
    }
}

@Composable
private fun ComparisonSeries(
    state: SkillState,
    viewing: SkillState,
    summary: SkillState.SeriesRecommendation?,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
    onSeries: (String) -> Unit,
) {
    val snapshot = viewing.run
    val requested = snapshot?.results?.firstOrNull { it.id == state.requestedResult }
    val focused = requested ?: snapshot?.results?.firstOrNull { it.id == state.comparedResult }
    // A report opened from a repeat is an explicit choice, independent of the recommended version.
    val explicit = requested?.let { snapshot.versionOf(it)?.key }
    var selected by remember(snapshot?.id, state.requestedResult) { mutableStateOf(explicit) }
    val column = remember(snapshot, selected, focused, summary) {
        snapshot?.initialColumn(selected, summary?.leader, focused)
    }
    var pickedRepeat by remember(snapshot?.id, state.requestedResult) { mutableIntStateOf(0) }
    val repeat = pickedRepeat.takeIf { it > 0 } ?: initialRepeat(column, focused)
    var preview by remember(snapshot?.id, column?.key, repeat) { mutableStateOf(false) }
    val result = column?.results?.getOrNull(repeat - 1)
    val hypothesis = result?.variant ?: column?.hypothesis
    val current = viewing.reportMatchesInputs
    val eligible = snapshot?.id == state.run?.id && canApplySkillResult(state, snapshot, result, hypothesis)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val scroll = key(snapshot?.id) { rememberLazyListState() }
        val changes = key(result?.id) { rememberImplementationDiff(result?.artifacts) }
        val files = rememberArticleFiles(snapshot, result, hypothesis, changes)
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
                SeriesHeader(state, snapshot, onSeries)
                ComparisonSummary(viewing, summary, column, current, { selected = it.key; pickedRepeat = 0 }, onAction)
                if (result?.restored == true && hypothesis != null &&
                    state.current?.hypotheses?.any { it.id == hypothesis.id } == true
                ) {
                    DisableSelection { RefinementActions(state, result, hypothesis, onAction) }
                }
                ComparisonContent(snapshot, current, column, repeat, result, { version, number ->
                    selected = version.key
                    pickedRepeat = number
                }, onAction)
            }
            if (result != null && snapshot != null) {
                stickyHeader { ArticleTitle("Отчёт") }
                item(key = "report-${result.id}") { RepeatArticle(snapshot, column, result, changes) }
                articleChanges(result, files, changes, scroll)
            }
        }
        ComparisonBack(Modifier.align(Alignment.BottomStart)) { onAction(SkillAction.Navigate(SkillState.Step.Queue)) }
        ComparisonFooter(snapshot, column, result, eligible, onAction, { preview = true },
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
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Layout.Space),
            verticalArrangement = Arrangement.spacedBy(Layout.Space),
        ) {
            val locked = state.blocked && state.busy == null
            if (draft) SkillButton("Открыть черновик", {
                onAction(SkillAction.RefineResult(result.id, automatic = false))
            }, enabled = !locked)
            val hint = if (draft) "Сначала сохраните или удалите черновик."
            else "Агент предложит одну правку по выбранному отчёту. Исполнение не запустится."
            HbTooltip(hint) {
                SkillButton("✦  Доработать с агентом", {
                    onAction(SkillAction.RefineResult(result.id, automatic = true))
                }, enabled = !locked && !draft)
            }
        }
    }
}

@Composable
private fun ComparisonContent(
    snapshot: ExecutionSnapshot?,
    current: Boolean,
    column: ExecutionVersion?,
    repeat: Int,
    result: ExecutionResult?,
    onVersionChange: (ExecutionVersion, Int) -> Unit,
    onAction: (SkillAction) -> Unit,
) {
    val authoringInk = SkillTokens.current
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
            SkillMatrix(snapshot, column, repeat, onVersionChange)
            val reference = snapshot.previousVersion(column)
            val comparison = when {
                reference != null -> "Изменения относительно версии ${reference.number}"
                !snapshot.inputs.skipBaseline -> "Изменения относительно исходного окружения"
                else -> null
            }
            if (comparison != null) {
                SkillText("$comparison · ↑ рост · ↓ снижение", size = 12, color = authoringInk.ComparisonNoteInk)
            }
            var scaleOpen by remember(snapshot.id) { mutableStateOf(false) }
            RuleDisclosure("Как рассчитана оценка", scaleOpen) { scaleOpen = !scaleOpen }
            if (scaleOpen) AssessmentLegend()
        }
        if (result == null) SkillText("Результат этого повтора ещё не сохранён.")
        if (result?.screenshotAvailable == true) {
            SkillButton("Открыть сохранённый снимок", { onAction(SkillAction.ViewImage(result.id)) })
        }
    }
}

@Composable
private fun ChangedInputsNotice() {
    val authoringInk = SkillTokens.current
    SkillText(
        "После запуска настройки изменились. Чтобы проверить их, запустите задачу заново.",
        size = 13, color = authoringInk.ComparisonNoteInk,
    )
}

@Composable
private fun ComparisonFooter(
    snapshot: ExecutionSnapshot?, column: ExecutionVersion?, result: ExecutionResult?, eligible: Boolean,
    onAction: (SkillAction) -> Unit, onPreview: () -> Unit, modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        if (snapshot?.inputs?.selected?.isEmpty() == true) {
            SkillFloatingButton("Выбрать гипотезы", {
                onAction(SkillAction.Navigate(SkillState.Step.Hypotheses))
            }, primary = true)
        } else if (column?.hypothesis != null && snapshot != null) {
            val applied = result?.id in snapshot.appliedResults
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
    SkillApplyPreview(hypothesis, result, enabled, onDismiss, {
        onConfirm(snapshot.id to result.id)
    })
}

@Composable
internal fun SkillChoice(
    label: String,
    options: List<Pair<String, String>>,
    value: String,
    plain: Boolean = false,
    onSelect: (String) -> Unit,
) {
    val authoringInk = SkillTokens.current
    var expanded by remember { mutableStateOf(false) }
    HbMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        actions = options.distinctBy { it.first }.map { (id, title) ->
            HbMenuAction(title, { expanded = false; onSelect(id) }, selected = id == value)
        },
    ) { modifier ->
        if (plain) Row(modifier.headerButton(true) { expanded = !expanded }.padding(Layout.Space),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Layout.SmallGap)) {
            SkillText(label, size = 13)
            HbIcon(HbIconGlyph.ChevronDown, tint = authoringInk.HeaderInk, size = Layout.MenuGlyph)
        } else ReportChoiceButton(label, { expanded = !expanded }, modifier)
    }
}

@Composable
private fun ReportChoiceButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = SkillTokens.current
    val interaction = remember { MutableInteractionSource() }
    val focus = interaction.collectIsFocusedAsState().value && HbFocusIndication.keyboardNavigation
    val hover by interaction.collectIsHoveredAsState()
    val pill = workspaceShapes.rounded(SkillTokens.FloatingActionRadius)
    Row(
        modifier.skillFocus().widthIn(min = SkillTokens.ComparisonChoiceWidth)
            .heightIn(min = SkillTokens.ComparisonChoiceHeight).clip(pill)
            .background(if (hover) authoringInk.ControlSurface else authoringInk.Canvas)
            .border(Layout.Stroke, if (focus) authoringInk.MatrixMarker else authoringInk.ComparisonChoiceOutline, pill)
            .clickable(interaction, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = Layout.ControlGap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Layout.ControlGap, Alignment.CenterHorizontally),
    ) {
        AuroraText(
            label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = HbTypography.Label.copy(
                color = authoringInk.MatrixInk, fontSize = SkillTokens.DetailSize, fontWeight = FontWeight.Medium,
            ),
        )
        HbIcon(HbIconGlyph.ChevronDown, tint = authoringInk.QueueStatusInk, size = Layout.PaneGap)
    }
}

@Composable
private fun ComparisonBack(modifier: Modifier = Modifier, onBack: () -> Unit) {
    SkillFloatingButton(
        "←  Назад", onBack,
        modifier.padding(start = Layout.DesktopWorkContentInset, bottom = Layout.ContentInset)
            .width(SkillTokens.QueueBackWidth),
        primary = false,
    )
}
