package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraColors as Colors
import io.github.aequicor.heartbeat.designsystem.theme.HbAuroraLayout as Layout
import io.github.aequicor.heartbeat.designsystem.theme.HbSkillBuilder as SkillTokens
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.line
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.shape
import kotlin.uuid.Uuid

private const val HypothesisTitleSize = 16

@Composable
internal fun Hypotheses(
    state: SkillState,
    input: Experiment,
    dispatchers: SkillDispatchers,
    onAction: (SkillAction) -> Unit,
) {
    var editor by remember { mutableStateOf(state.reviewEditor) }
    var deleting by remember { mutableStateOf<Hypothesis?>(null) }
    val automatic = state.automaticEdit?.takeIf { state.busy != null && state.step == Step.Hypotheses }
    if (automatic == null) {
        val dispatch by rememberUpdatedState(onAction)
        val paths = (input.hypotheses + input.drafts.values).flatMap { it.files.keys }.toSet()
        val index = editor != null && state.projectFiles == null
        SideEffect(paths, index) { if (paths.isNotEmpty() || index) dispatch(SkillAction.IndexFiles) }
        HypothesesPage(state, input, onAction, { editor = it }, { deleting = it })
    }
    val deletingHypothesis = deleting.takeIf { automatic == null }
    if (deletingHypothesis != null) {
        HypothesisDeleteDialog(deletingHypothesis, { deleting = null }) {
            onAction(SkillAction.Edit(input.copy(
                hypotheses = input.hypotheses - deletingHypothesis,
                drafts = input.drafts - deletingHypothesis.id,
            )))
            deleting = null
        }
    }
    val editing = automatic?.parent ?: editor
    if (editing != null) {
        val original = automatic?.parent ?: (input.drafts[editing.id] ?: editing).asDraftIn(input)
        val before = if (automatic == null) state.before else state.before + state.run?.results
            ?.lastOrNull { it.variant == automatic.parent }?.artifacts?.configurationBefore.orEmpty()
        HypothesisEditor(
            original, input, dispatchers, before,
            automatic = automatic, state = state, onAction = onAction,
            onDiscard = {
                onAction(SkillAction.Draft(input.id, original, discard = true))
                editor = input.hypotheses.firstOrNull { it.id == original.id }
            },
            onClose = { editor = null },
        ) { value, refine ->
            if (refine) onAction(SkillAction.SendDraft(input.id, value))
            else {
                onAction(SkillAction.Commit(input.id, value))
                editor = null
            }
        }
    }
}

@Composable
private fun HypothesesPage(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: (Hypothesis) -> Unit,
) {
    var confirm by remember(input.id, state.run?.id) { mutableStateOf(false) }
    val nextRun = state.reviewingDrafts
    val hasHypotheses = input.hypotheses.isNotEmpty()
    val needsCriteria = input.rubric.criteria.isEmpty()
    val reason = if (hasHypotheses) startBlockReason(state, input, prepareCriteria = true) else null
    val criteria = { onAction(SkillAction.Navigate(Step.Criteria)) }
    fun proceed() {
        when {
            !hasHypotheses -> criteria()
            state.run != null -> confirm = true
            else -> onAction(SkillAction.RunExperiment)
        }
    }
    val onProceed: () -> Unit = if (nextRun) {
        { onAction(SkillAction.Navigate(Step.Queue)) }
    } else {
        ::proceed
    }
    SkillPage(
        onBack = { onAction(SkillAction.Navigate(Step.Inputs)) },
        label = input.proceedLabel(nextRun),
        enabled = nextRun || reason == null,
        onProceed = onProceed,
    ) {
        HypothesisActions(
            input, nextRun, needsCriteria, reason,
            canGenerate = !nextRun && !state.blocked && input.prompt.isNotBlank(),
            onNew = { onEdit(input.newHypothesis()) },
            onGenerate = { onAction(SkillAction.GenerateCriteria()) },
            onCriteria = criteria,
        )
        HypothesisList(input, state, onAction, onEdit, onDelete)
    }
    if (confirm) ConfirmNewRun({ confirm = false }) { onAction(SkillAction.RunExperiment) }
}

@Composable
private fun HypothesisList(
    input: Experiment,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: (Hypothesis) -> Unit,
) {
    if (input.hypotheses.isEmpty() && input.drafts.isEmpty()) {
        SkillText("Гипотез пока нет. Можно проверить исходное окружение.")
    }
    input.hypotheses.forEachIndexed { index, h ->
        key(h.id, h.version) {
            val previous = state.run?.inputs?.hypotheses?.firstOrNull { it.id == h.id }
            HypothesisCard(h, input, state.before, previous, state.reviewingDrafts, index == 0, state.chats[h.id],
                state, onAction, { onAction(SkillAction.Edit(input.withCardEdit(h, it))) }, onEdit, { onDelete(h) })
        }
    }
    val confirmed = input.hypotheses.map { it.id }.toSet()
    input.drafts.values.filterNot { it.id in confirmed }.forEach { draft ->
        Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
            if (state.chats[draft.id]?.running == true) WorkingRobot()
            val pending = if (draft.id in input.proposals) " · предложение агента" else ""
            SkillButton("Черновик · ${draft.name.ifBlank { "Новая гипотеза" }}$pending", { onEdit(draft) },
                Modifier.weight(1f))
            SkillButton("Удалить черновик", { onAction(SkillAction.Draft(input.id, draft, discard = true)) })
        }
    }
}

private fun Experiment.withCardEdit(previous: Hypothesis, next: Hypothesis): Experiment {
    val draft = drafts[next.id]
    // Committing an older text draft must not revert a limit changed on the card.
    val updatedDrafts = if (draft != null && previous.throughRepeatLimit != next.throughRepeatLimit) {
        drafts + (next.id to draft.copy(throughRepeatLimit = next.throughRepeatLimit))
    } else drafts
    return copy(hypotheses = hypotheses.map { if (it.id == next.id) next else it }, drafts = updatedDrafts)
}

@Composable
private fun HypothesisDeleteDialog(value: Hypothesis, onClose: () -> Unit, onDelete: () -> Unit) {
    SkillDialog("Удалить гипотезу «${value.name}»?", onClose) {
        SkillButton("Удалить", onDelete, primary = true)
        SkillButton("Отмена", onClose)
    }
}

@Composable
private fun HypothesisCard(
    h: Hypothesis,
    input: Experiment,
    before: Map<String, String?>,
    previous: Hypothesis?,
    nextRun: Boolean,
    initiallyExpanded: Boolean,
    chat: SkillState.DraftChat?,
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onSave: (Hypothesis) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: () -> Unit,
) {
    val reference = previous?.takeIf { nextRun }
    val baselineBefore = if (reference != null) before + reference.files else before
    val baselinePrompt = reference?.prompt ?: input.prompt
    val baselineDescription = reference?.description ?: h.description
    val baselineName = reference?.name ?: h.name
    val changes = remember(
        h.name, h.description, h.prompt, h.files, baselineBefore, baselinePrompt, baselineDescription, baselineName,
    ) {
        HypothesisChanges(h, baselineBefore, baselinePrompt, baselineDescription, baselineName)
    }
    val removed = reference?.files?.keys?.minus(h.files.keys).orEmpty()
    val changeCount = changes.count + removed.size
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().border(Layout.Stroke, line, shape).clip(shape)) {
        Column(Modifier.padding(Layout.MessageGap), verticalArrangement = Arrangement.spacedBy(Layout.ChromeInset)) {
            HypothesisHeading(h, changeCount, expanded, h.id in input.drafts, h.id in input.proposals, chat,
                onSave, { onEdit(h) }, { expanded = !expanded }, { menu = !menu })
            if (menu) HypothesisMenu(h, onEdit, onDelete) { menu = false }
            Column(
                Modifier.padding(start = SkillTokens.HypothesisTextIndent),
                verticalArrangement = Arrangement.spacedBy(Layout.ControlGap),
            ) {
                VersionActions(input, h, state, onAction)
                HypothesisDescription(h.description)
                HypothesisBadges(h, changes)
                ThroughHypothesisSetting(h, input.throughRepeatLimit, onSave)
            }
        }
        if (expanded && changeCount > 0) {
            DiffPreview {
                changes.name?.let { PromptChanges(changes.originalName, it, "Название") }
                changes.description?.let { PromptChanges(changes.originalDescription, it, "Описание") }
                changes.prompt?.let { PromptChanges(changes.originalPrompt, it) }
                changes.files.forEach { (file, text) ->
                    PromptChanges(baselineBefore[file], text, file, file in baselineBefore)
                }
                removed.forEach { SkillText("Правка файла $it исключена из гипотезы.") }
            }
        }
    }
}

@Composable
private fun HypothesisHeading(
    h: Hypothesis,
    changeCount: Int,
    expanded: Boolean,
    hasDraft: Boolean,
    hasProposal: Boolean,
    chat: SkillState.DraftChat?,
    onSave: (Hypothesis) -> Unit,
    onEdit: () -> Unit,
    onExpand: () -> Unit,
    onMenu: () -> Unit,
) {
    val changes = if (expanded) "Скрыть изменения · $changeCount" else "Изменения · $changeCount"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < SkillTokens.CriterionCompactWidth * LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
            ) {
                HypothesisSelection(h, onSave)
                SkillText(h.name, Modifier.weight(1f), true, HypothesisTitleSize)
                DraftEditButton(hasDraft, hasProposal, chat, onEdit)
                if (!compact && changeCount > 0) SkillButton(changes, onExpand)
                SkillIcon(HbIconGlyph.More, "Действия", onMenu)
            }
            if (compact && changeCount > 0) SkillButton(changes, onExpand)
        }
    }
}

@Composable
private fun HypothesisSelection(h: Hypothesis, onSave: (Hypothesis) -> Unit) {
    Box(
        Modifier.size(SkillTokens.SelectionTarget)
            .clip(RoundedCornerShape(SkillTokens.ChoiceRadius)).border(Layout.Stroke, ink)
            .background(if (h.selected) ink else SkillTokens.Canvas)
            .semantics { contentDescription = "Включить в запуск: ${h.name}" }
            .toggleable(value = h.selected, role = Role.Checkbox) { onSave(h.copy(selected = it)) },
        contentAlignment = Alignment.Center,
    ) {
        if (h.selected) HbIcon(HbIconGlyph.Check, tint = SkillTokens.OnAction, size = SkillTokens.HeaderIcon)
    }
}

@Composable
private fun HypothesisMenu(
    h: Hypothesis,
    onEdit: (Hypothesis) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
        SkillButton("Редактировать", { onEdit(h); onClose() })
        SkillButton("Клонировать", {
            onEdit(h.copy(id = Uuid.random().toString(), name = "${h.name} · Копия",
                generatedByAgent = false, version = 1, parentVersion = null))
            onClose()
        })
        SkillButton("Удалить", { onDelete(); onClose() })
    }
}

@Composable
private fun HypothesisActions(
    input: Experiment,
    nextRun: Boolean,
    needsCriteria: Boolean,
    reason: String?,
    canGenerate: Boolean,
    onNew: () -> Unit,
    onGenerate: () -> Unit,
    onCriteria: () -> Unit,
) {
    val hasHypotheses = input.hypotheses.isNotEmpty()
    if (nextRun) {
        SkillText("Гипотезы для следующего запуска", bold = true, size = HypothesisTitleSize)
        SkillText("Текущая серия продолжится с прежними версиями гипотез. Можно обсудить изменения с агентом.")
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalArrangement = Arrangement.spacedBy(Layout.Space),
    ) {
        SkillButton("＋  Новая гипотеза", { onNew() }, enabled = !nextRun)
        if (hasHypotheses && needsCriteria) {
            SkillButton(
                "Составить критерии", { onGenerate() },
                enabled = canGenerate,
            )
        } else if (hasHypotheses) {
            SkillButton("К критериям  →", onCriteria)
        }
    }
    val showCriteriaHint = hasHypotheses && needsCriteria && reason == null
    if (!nextRun && showCriteriaHint) {
        SkillText("При запуске мастер сначала составит критерии для проверки.", size = 13)
    }
    if (!nextRun && reason != null) SkillText(reason, size = 13, color = Colors.Warning)
    if (input.selected.isEmpty() && !input.skipBaseline) SkillText("Только исходное окружение")
}

private fun Experiment.proceedLabel(nextRun: Boolean): String = when {
    nextRun -> "К исполнению  →"
    hypotheses.isEmpty() -> "К критериям  →"
    hasThroughHypotheses -> "Запустить цикл"
    else -> "Запустить эксперимент"
}
