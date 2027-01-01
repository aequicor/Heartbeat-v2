package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import io.github.aequicor.heartbeat.designsystem.components.HbIcon
import io.github.aequicor.heartbeat.designsystem.components.HbMenu
import io.github.aequicor.heartbeat.designsystem.components.HbMenuAction
import io.github.aequicor.heartbeat.designsystem.foundation.HbIconGlyph
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Experiment
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillAction
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState
import io.github.aequicor.heartbeat.features.skillbuilder.presentation.skill.SkillState.Step
import io.github.aequicor.heartbeat.features.skillbuilder.ui.skill.SkillUi.ink
import kotlin.uuid.Uuid
import ru.aequicor.uikit.workspace.AuthoringLayout as SkillTokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout
import ru.aequicor.uikit.workspace.WorkspaceShapes

private const val VerticalMenuAngle = 90f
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
    val cards = input.hypotheses
    val ids = cards.map { it.id }.toSet()
    var opened by remember(input.id) { mutableStateOf(ids.take(1).toSet()) }
    val selected = cards.count { it.selected }
    val allOpen = opened.containsAll(ids)
    FloatingSkillLayer(footer = { HypothesisActions(state, input, onAction, onEdit) }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(
            start = Layout.ContentInset, end = Layout.ContentInset, top = Layout.Space,
            bottom = LocalSkillFooterHeight.current + Layout.ContentInset,
        )) {
            if (cards.isEmpty()) item { SkillText("Гипотез пока нет. Можно проверить исходное окружение.") }
            else item {
                SelectionActions(input, selected, allOpen, onAction) {
                    opened = if (allOpen) setOf() else ids
                }
            }
            cards.forEach { h ->
                val expanded = h.id in opened
                val save = { next: Hypothesis -> onAction(SkillAction.Edit(input.withCardEdit(h, next))) }
                stickyHeader(key = "heading-${h.id}") {
                    HypothesisHeading(h, input, state, expanded, save, onAction, onEdit, { onDelete(h) }) {
                        opened = if (expanded) opened - h.id else opened + h.id
                    }
                }
                if (expanded) item(key = "body-${h.id}-${h.version}") {
                    HypothesisCard(h, input, state, onAction, save)
                }
            }
            input.drafts.values.filterNot { it.id in ids }.forEach { draft ->
                item(key = "draft-${draft.id}") {
                    Row(horizontalArrangement = Arrangement.spacedBy(Layout.Space)) {
                        if (state.chats[draft.id]?.running == true) WorkingRobot()
                        val pending = if (draft.id in input.proposals) " · предложение агента" else ""
                        SkillButton("Черновик · ${draft.name.ifBlank { "Новая гипотеза" }}$pending", { onEdit(draft) },
                            Modifier.weight(1f))
                        SkillButton("Удалить черновик", {
                            onAction(SkillAction.Draft(input.id, draft, discard = true))
                        })
                    }
                }
            }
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
    state: SkillState,
    onAction: (SkillAction) -> Unit,
    onSave: (Hypothesis) -> Unit,
) {
    val reference = state.run?.inputs?.hypotheses?.firstOrNull { it.id == h.id && state.reviewingDrafts }
    val before = state.before + reference?.files.orEmpty()
    val changes = remember(h, before, input.prompt, reference) {
        HypothesisChanges(h, before, reference?.prompt ?: input.prompt,
            reference?.description ?: h.description, reference?.name ?: h.name)
    }
    Column(Modifier.fillMaxWidth().padding(Layout.ContentInset),
        verticalArrangement = Arrangement.spacedBy(Layout.Space)) {
        HypothesisDescription(h.description)
        ThroughHypothesisSetting(h, input.throughRepeatLimit, onSave)
        DiffPreview {
            changes.name?.let { PromptChanges(changes.originalName, it, "Название", unified = true) }
            changes.description?.let { PromptChanges(changes.originalDescription, it, "Описание", unified = true) }
            changes.prompt?.let { PromptChanges(changes.originalPrompt, it, unified = true) }
            changes.files.forEach { (file, text) ->
                PromptChanges(before[file], text, file, file in before, unified = true)
            }
            reference?.files?.keys?.minus(h.files.keys)?.forEach {
                SkillText("Правка файла $it исключена из гипотезы.")
            }
        }
        VersionTools(input, h, state, onAction)
    }
}

@Composable
private fun HypothesisHeading(
    h: Hypothesis,
    input: Experiment,
    state: SkillState,
    expanded: Boolean,
    onSave: (Hypothesis) -> Unit,
    onAction: (SkillAction) -> Unit,
    onEdit: (Hypothesis) -> Unit,
    onDelete: () -> Unit,
    onToggle: () -> Unit,
) {
    val authoringInk = SkillTokens.current
    var menu by remember { mutableStateOf(false) }
    val fill = if (h.selected) authoringInk.SelectionSurface else authoringInk.Canvas
    Row(Modifier.fillMaxWidth().background(fill)
        .clickable(remember { MutableInteractionSource() }, null, onClick = onToggle).padding(Layout.ChromeInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.Space),
        verticalAlignment = Alignment.CenterVertically) {
        HypothesisSelection(h, onSave)
        HbIcon(HbIconGlyph.ChevronDown, Modifier.rotate(if (expanded) 0f else SkillTokens.QueueChevronClosed),
            ink, SkillTokens.HeaderIcon)
        SkillText(h.name, Modifier.weight(1f), true, HypothesisTitleSize)
        VersionActions(input, h, state, onAction)
        DraftEditButton(h.id in input.drafts, h.id in input.proposals, state.chats[h.id]) { onEdit(h) }
        HbMenu(expanded = menu, onDismissRequest = { menu = false }, actions = listOf(
            HbMenuAction("Клонировать", {
                menu = false
                onEdit(h.copy(id = Uuid.random().toString(), name = "${h.name} · Копия",
                    generatedByAgent = false, version = 1, parentVersion = null,
                    draft = null, conversation = listOf()))
            }),
            HbMenuAction("Удалить", { menu = false; onDelete() }),
        )) { modifier ->
            Box(modifier.semantics { contentDescription = "Действия" }
                .headerButton(true) { menu = true }.size(SkillTokens.IconTarget), contentAlignment = Alignment.Center) {
                HbIcon(HbIconGlyph.More, Modifier.rotate(VerticalMenuAngle), ink, Layout.PaneGap)
            }
        }
    }
}

@Composable
private fun HypothesisSelection(h: Hypothesis, onSave: (Hypothesis) -> Unit) {
    val workspaceShapes = WorkspaceShapes.current
    val authoringInk = SkillTokens.current
    Box(
        Modifier.size(SkillTokens.SelectionTarget)
            .clip(workspaceShapes.rounded(SkillTokens.ChoiceRadius)).border(Layout.Stroke, ink)
            .background(if (h.selected) ink else authoringInk.Canvas)
            .semantics { contentDescription = "Включить в запуск: ${h.name}" }
            .toggleable(value = h.selected, role = Role.Checkbox) { onSave(h.copy(selected = it)) },
        contentAlignment = Alignment.Center,
    ) {
        if (h.selected) HbIcon(HbIconGlyph.Check, tint = authoringInk.OnAction, size = SkillTokens.HeaderIcon)
    }
}

@Composable
private fun HypothesisActions(
    state: SkillState,
    input: Experiment,
    onAction: (SkillAction) -> Unit,
    onEdit: (Hypothesis) -> Unit,
) {
    val nextRun = state.reviewingDrafts
    val create = !nextRun && input.rubric.criteria.isEmpty()
    val ready = state.busy == null && !state.blocked && !state.assistant.running && input.prompt.isNotBlank()
    val label = when {
        nextRun -> "К исполнению"
        create -> "Составить критерии"
        else -> "К критериям"
    }
    WizardActions(
        addLabel = "Добавить вручную".takeUnless { nextRun },
        generateLabel = "Создать с агентом".takeUnless { nextRun },
        nextLabel = label,
        canProceed = !create || ready,
        canGenerate = ready,
        onBack = { onAction(SkillAction.Navigate(Step.Inputs)) },
        onAdd = { onEdit(input.newHypothesis()) },
        onGenerate = { onAction(SkillAction.Generate()) },
        onNext = {
            if (create) onAction(SkillAction.GenerateCriteria())
            else onAction(SkillAction.Navigate(if (nextRun) Step.Queue else Step.Criteria))
        },
    )
}

@Composable
private fun SelectionActions(
    input: Experiment,
    selected: Int,
    allOpen: Boolean,
    onAction: (SkillAction) -> Unit,
    onToggle: () -> Unit,
) {
    val cards = input.hypotheses
    Row(Modifier.fillMaxWidth().padding(Layout.ChromeInset),
        horizontalArrangement = Arrangement.spacedBy(Layout.ChromeInset),
        verticalAlignment = Alignment.CenterVertically) {
        val all = selected == cards.size
        val label = if (all) "Снять выбор" else "Выбрать все"
        val mark = when {
            all -> ToggleableState.On
            selected == 0 -> ToggleableState.Off
            else -> ToggleableState.Indeterminate
        }
        Box(Modifier.size(SkillTokens.SelectionTarget).border(Layout.Stroke, ink)
            .semantics { contentDescription = label }
            .triStateToggleable(mark, role = Role.Checkbox) {
                onAction(SkillAction.Edit(input.copy(hypotheses = cards.map { it.copy(selected = !all) })))
            }, contentAlignment = Alignment.Center) {
            if (selected > 0) HbIcon(if (all) HbIconGlyph.Check else HbIconGlyph.Minus,
                tint = ink, size = SkillTokens.HeaderIcon)
        }
        SkillText("$selected из ${cards.size}", bold = true)
        SkillButton(if (allOpen) "Свернуть все" else "Развернуть все", onToggle)
    }
}
